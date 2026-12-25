/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.livebar

import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.snapshotFlow
import com.android.app.animation.Interpolators
import com.android.systemui.CoreStartable
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.keyguard.domain.interactor.KeyguardClockInteractor
import com.android.systemui.keyguard.domain.interactor.KeyguardInteractor
import com.android.systemui.keyguard.domain.interactor.KeyguardTransitionInteractor
import com.android.systemui.keyguard.shared.model.ClockSize
import com.android.systemui.keyguard.shared.model.KeyguardState
import com.android.systemui.keyguard.shared.model.StatusBarState
import com.android.systemui.media.controls.domain.pipeline.MediaDataManager
import com.android.systemui.media.controls.ui.controller.KeyguardMediaController
import com.android.systemui.plugins.ActivityStarter
import com.android.systemui.power.domain.interactor.PowerInteractor
import com.android.systemui.res.R as SysUIR
import com.android.systemui.scene.shared.flag.SceneContainerFlag
import com.android.systemui.shade.domain.interactor.ShadeInteractor
import com.android.systemui.shade.domain.interactor.ShadeModeInteractor
import com.android.systemui.shared.settings.data.repository.SecureSettingsRepository
import com.android.systemui.statusbar.notification.collection.NotifCollection
import com.android.systemui.statusbar.notification.domain.interactor.ActiveNotificationsInteractor
import com.android.systemui.user.domain.interactor.SelectedUserInteractor
import dagger.Lazy
import java.io.PrintWriter
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.lineageos.enhanced.livebar.AodAlert
import org.lineageos.enhanced.livebar.AodLiveBarActions
import org.lineageos.enhanced.livebar.LiveBarCard
import org.lineageos.enhanced.livebar.LiveBarOptions
import org.lineageos.enhanced.livebar.LiveBarState
import org.lineageos.enhanced.livebar.MusicCard
import org.lineageos.enhanced.livebar.NotificationsCard
import org.lineageos.enhanced.livebar.R

/**
 * Decides what is in the Live Bar and what the rest of the lock screen does meanwhile. Everything
 * here runs on the main thread; the cards are put together in the background.
 *
 * The list of notifications stays as Android made it. While the bar stands in for it, the list is
 * only not visible.
 */
@SysUISingleton
class EnhancedLiveBarController
@Inject
constructor(
    @Application private val context: Context,
    @Application private val scope: CoroutineScope,
    settings: SecureSettingsRepository,
    private val music: LiveBarMusic,
    private val notifications: LiveBarNotifications,
    private val battery: LiveBarBattery,
    private val controls: LiveBarControls,
    private val tapSensor: AodTapSensor,
    private val alerts: AodAlerts,
    private val keyguardInteractor: KeyguardInteractor,
    private val transitionInteractor: KeyguardTransitionInteractor,
    private val shadeInteractor: ShadeInteractor,
    private val shadeModeInteractor: ShadeModeInteractor,
    private val powerInteractor: PowerInteractor,
    private val notificationsInteractor: ActiveNotificationsInteractor,
    private val selectedUserInteractor: SelectedUserInteractor,
    private val mediaDataManager: MediaDataManager,
    private val clockInteractor: Lazy<KeyguardClockInteractor>,
    private val keyguardMediaController: Lazy<KeyguardMediaController>,
    private val notifCollection: Lazy<NotifCollection>,
    private val activityStarter: Lazy<ActivityStarter>,
) : CoreStartable, EnhancedLiveBar.Host, AodLiveBarActions {

    /** Whether the build has the Live Bar. It is not made for the scene container lock screen. */
    val isAvailable =
        context.resources.getBoolean(R.bool.config_enhancedLiveBar) && !SceneContainerFlag.isEnabled

    val bar = LiveBarState()

    /** Null until they are read. */
    val options: StateFlow<LiveBarOptions?> =
        combine(LiveBarOptions.KEYS.map { settings.intSetting(it, 1) }) { values ->
                LiveBarOptions.of(values.map { it != 0 })
            }
            .stateIn(scope, SharingStarted.Eagerly, null)

    /** The options while the bar is in use, otherwise null. */
    val active: StateFlow<LiveBarOptions?> =
        combine(options, shadeModeInteractor.isFullWidthShade) { options, isFullWidth ->
                options?.takeIf { isAvailable && it.enabled && isFullWidth }
            }
            .stateIn(scope, SharingStarted.Eagerly, null)

    private data class Cards(
        val all: List<LiveBarCard>,
        val arrivals: Set<LiveBarNotifications.Arrival>,
    )

    /** What the user removed, until it ends or starts again. */
    private val removed = MutableStateFlow<Set<String>>(emptySet())

    private val content: Flow<Cards> =
        combine(active, keyguardInteractor.isKeyguardShowing) { options, isLocked ->
                options?.takeIf { isLocked }
            }
            .distinctUntilChanged()
            .flatMapLatest { options ->
                if (options == null) {
                    flow {
                        // Stays while the lock screen fades out.
                        delay(FADE_OUT_MS)
                        emit(Cards(emptyList(), emptySet()))
                    }
                } else {
                    combine(
                        if (options.music) music.card.onStart { emit(null) } else flowOf(null),
                        notifications.content(options.live),
                        if (options.charging) battery.card.onStart { emit(null) } else flowOf(null),
                        controls.cards(options),
                    ) { music, notifications, charging, controls ->
                        val others = notifications.others.takeIf { options.notifications }
                        val live = if (options.live) notifications.live else emptyList()
                        Cards(
                            (live + controls + listOfNotNull(music, others, charging))
                                .sortedBy { it.order },
                            if (options.notifications) notifications.arrivals else emptySet(),
                        )
                    }
                }
            }

    private val allCards =
        content.stateIn(scope, SharingStarted.Eagerly, Cards(emptyList(), emptySet()))

    val cards: StateFlow<List<LiveBarCard>> =
        combine(allCards, removed) { cards, removed -> cards.all.filter { it.key !in removed } }
            .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** The one card of the always-on display. */
    val aodCard: StateFlow<NotificationsCard?> =
        combine(cards, active) { cards, options ->
                if (options?.aod == true) cards.firstNotNullOfOrNull { it as? NotificationsCard }
                else null
            }
            .stateIn(scope, SharingStarted.Eagerly, null)

    private val isPulsing =
        keyguardInteractor.isPulsing.stateIn(scope, SharingStarted.Eagerly, false)

    private val ownsAod =
        active.map { it != null && it.notifications && it.aod }.distinctUntilChanged()

    /** What the pill of the always-on display opens for, as long as it lights up the display. */
    val aodAlerts: StateFlow<List<AodAlert>> =
        combine(alerts.cards, isPulsing) { cards, isPulsing ->
                if (isPulsing) cards else emptyList()
            }
            .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** Whether Android itself shows what lights up the display, below the clock. */
    private val isStockPulse: StateFlow<Boolean> =
        combine(isPulsing, ownsAod, alerts.needsStock) { isPulsing, ownsAod, needsStock ->
                isPulsing && (!ownsAod || needsStock)
            }
            .stateIn(scope, SharingStarted.Eagerly, false)

    /** Whether this pixel is on the pill of the always-on display. Set by the view. */
    var isOnAodPill: (Float, Float) -> Boolean = { _, _ -> false }

    private var opensAfterWaking = false
    private val notificationList = MutableStateFlow<View?>(null)

    override fun start() {
        if (!isAvailable) return
        EnhancedLiveBar.host = this
        music.start()
        scope.launch { showArrivals() }
        scope.launch { forgetRemoved() }
        scope.launch { followClockSize() }
        scope.launch { followNotificationList() }
        scope.launch { followAodTaps() }
        scope.launch { followAlerts() }
        scope.launch {
            active.map { it?.music == true }.distinctUntilChanged().collect {
                keyguardMediaController.get().refreshMediaPosition("EnhancedLiveBar")
            }
        }
        scope.launch {
            keyguardInteractor.isKeyguardShowing.collectLatest { isLocked ->
                if (!isLocked) {
                    delay(FADE_OUT_MS)
                    bar.reset()
                }
            }
        }
    }

    override fun needsSmallClock(stock: Boolean): Boolean {
        val options = active.value ?: return stock
        return bar.mode == LiveBarState.Mode.Expanded ||
            // A notification that lights up the always-on display is shown below the small clock.
            (isStockPulse.value && stock) ||
            (!options.notifications &&
                notificationsInteractor.areAnyNotificationsPresentValue) ||
            (!options.music && mediaDataManager.hasActiveMedia())
    }

    override fun replacesMediaPlayer() = active.value?.music == true

    override fun replacesAodIcons() = active.value?.let { it.notifications && it.aod } == true

    override fun animatesClock() = active.value != null

    override fun replacesNotificationShelf() = active.value?.notifications == true

    override fun replacesChargingText() = active.value?.charging == true

    /** The window of the lock screen, which also holds the list of notifications. */
    fun attach(root: ViewGroup) {
        notificationList.value = root.findViewById(SysUIR.id.shared_notification_container)
    }

    /** The bar appears on the lock screen or leaves it. */
    fun onLockScreenShown(isShown: Boolean) {
        if (!isShown) {
            bar.collapse()
        } else if (opensAfterWaking) {
            opensAfterWaking = false
            if (cards.value.any { it.key == NotificationsCard.KEY }) bar.open(NotificationsCard.KEY)
        }
    }

    fun onRemove(card: LiveBarCard) {
        if (card is NotificationsCard) {
            notifCollection.get().dismissAllNotifications(selectedUserInteractor.getSelectedUserId())
        } else {
            removed.value += card.key
        }
    }

    fun openSettings() {
        val intent =
            Intent()
                .setClassName(SETTINGS_PACKAGE, "$SETTINGS_PACKAGE.LiveBarSettingsActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        activityStarter.get().postStartActivityDismissingKeyguard(intent, 0)
    }

    /** A new notification brings its card to the front. */
    private suspend fun showArrivals() {
        var known: Set<LiveBarNotifications.Arrival>? = null
        allCards.collect { cards ->
            val before = known
            if (!keyguardInteractor.isKeyguardShowing.value) {
                known = null
                return@collect
            }
            // The first ones after locking were there before.
            if (cards.all.isNotEmpty() || before != null) known = cards.arrivals
            if (before != null && (cards.arrivals - before).isNotEmpty()) {
                bar.show(NotificationsCard.KEY)
            }
        }
    }

    private suspend fun forgetRemoved() {
        var played = emptySet<String>()
        allCards.collect { cards ->
            val playing =
                cards.all.mapNotNullTo(mutableSetOf()) { card ->
                    card.key.takeIf { (card as? MusicCard)?.playing == true }
                }
            val exist = cards.all.mapTo(mutableSetOf()) { it.key }
            removed.value = (removed.value intersect exist) - (playing - played)
            played = playing
        }
    }

    private suspend fun followClockSize() {
        combine(
                active,
                snapshotFlow { bar.mode },
                isStockPulse,
                notificationsInteractor.areAnyNotificationsPresent.onStart { emit(false) },
            ) { _, _, _, _ ->
            }
            .collect {
                // Beside the notifications of a wide screen, other rules apply.
                if (shadeModeInteractor.isFullWidthShade.value) updateClockSize()
            }
    }

    private fun updateClockSize() {
        val stock =
            notificationsInteractor.areAnyNotificationsPresentValue ||
                mediaDataManager.hasActiveMedia()
        clockInteractor
            .get()
            .setClockSize(if (needsSmallClock(stock)) ClockSize.SMALL else ClockSize.LARGE)
    }

    private enum class ListState {
        /** Not our business: unlocked, in the shade, or lighting up the always-on display. */
        Stock,
        Hidden,
        Open,
    }

    private suspend fun followNotificationList() {
        val isPlainLockScreen =
            combine(
                keyguardInteractor.statusBarState,
                keyguardInteractor.isKeyguardOccluded,
                isStockPulse,
                shadeInteractor.isAnyExpansionGreaterThanZero,
            ) { state, isOccluded, isStockPulse, isShadeOpening ->
                state == StatusBarState.KEYGUARD && !isOccluded && !isStockPulse && !isShadeOpening
            }
        var last = ListState.Stock
        combine(
                notificationList,
                active,
                isPlainLockScreen,
                snapshotFlow { bar.mode to bar.showsNotifications },
            ) { list, options, isPlain, (mode, isOpen) ->
                list to when {
                    options == null || !isPlain -> ListState.Stock
                    options.notifications -> if (isOpen) ListState.Open else ListState.Hidden
                    // Only makes room for an open card.
                    mode != LiveBarState.Mode.Pill -> ListState.Hidden
                    else -> ListState.Stock
                }
            }
            .distinctUntilChanged()
            .collectLatest { (list, state) ->
                if (list == null) return@collectLatest
                val before = last
                last = state
                list.animate().cancel()
                when (state) {
                    ListState.Stock -> list.showAsUsual()
                    ListState.Open -> {
                        if (list.visibility != View.VISIBLE) {
                            list.alpha = 0f
                            list.translationY = list.resources.displayMetrics.density * RISE_DP
                            list.visibility = View.VISIBLE
                        }
                        list.animate()
                            .alpha(1f)
                            .translationY(0f)
                            .setInterpolator(Interpolators.EMPHASIZED_DECELERATE)
                            .setDuration(OPEN_MS)
                    }
                    ListState.Hidden -> {
                        if (before == ListState.Open) {
                            list.animate()
                                .alpha(0f)
                                .translationY(list.resources.displayMetrics.density * RISE_DP)
                                .setInterpolator(Interpolators.EMPHASIZED_ACCELERATE)
                                .setDuration(CLOSE_MS)
                            delay(CLOSE_MS)
                        }
                        // Not only transparent, or it would still take touches.
                        list.visibility = View.INVISIBLE
                    }
                }
            }
    }

    private fun View.showAsUsual() {
        alpha = 1f
        translationY = 0f
        visibility = View.VISIBLE
    }

    override fun openNotifications() {
        opensAfterWaking = true
        powerInteractor.wakeUpIfDozing("ENHANCED_LIVE_BAR", PowerManager.WAKE_REASON_TAP)
    }

    override fun clearAlert(key: String) = alerts.clear(key)

    override fun putBackAlert(key: String) = alerts.putBack(key)

    override fun turnAlerts(steps: Int) = alerts.turn(steps)

    override fun holdAlert(isHeld: Boolean) = alerts.hold(isHeld)

    private suspend fun followAlerts() {
        combine(ownsAod, keyguardInteractor.isDozing) { ownsAod, isDozing -> ownsAod && isDozing }
            .distinctUntilChanged()
            .collectLatest { if (it) alerts.run(isPulsing) }
    }

    private suspend fun followAodTaps() {
        val isOnAod =
            transitionInteractor
                .transitionValue(KeyguardState.AOD)
                .onStart { emit(0f) }
                .map { it == 1f }
                .distinctUntilChanged()
                .onEach { if (it) opensAfterWaking = false }
        // While something lights up the display, the touchscreen itself works.
        combine(aodCard, isOnAod, isPulsing) { card, isOnAod, isPulsing ->
                card != null && isOnAod && !isPulsing
            }
            .distinctUntilChanged()
            .collectLatest { isShown ->
                if (!isShown) return@collectLatest
                tapSensor.taps.collect { place ->
                    if (place == null || isOnAodPill(place.first, place.second)) openNotifications()
                }
            }
    }

    override fun dump(pw: PrintWriter, args: Array<out String>) {
        pw.println("options=${options.value} active=${active.value != null}")
        // Only what kind of cards there are, not what is in them.
        pw.println("cards=${cards.value.map { it::class.simpleName }} removed=${removed.value.size}")
        pw.println("mode=${bar.mode} showsNotifications=${bar.showsNotifications}")
        pw.println("pulsing=${isPulsing.value} stock=${isStockPulse.value}")
        pw.println("alerts=${aodAlerts.value.size}")
        pw.println("list visibility=${notificationList.value?.visibility} alpha=${notificationList.value?.alpha}")
    }

    private companion object {
        const val SETTINGS_PACKAGE = "org.lineageos.enhanced.livebar.settings"
        const val RISE_DP = 40f
        const val OPEN_MS = 400L
        const val CLOSE_MS = 150L
        const val FADE_OUT_MS = 500L
    }
}
