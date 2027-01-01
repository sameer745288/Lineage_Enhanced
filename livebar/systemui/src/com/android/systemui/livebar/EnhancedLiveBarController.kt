/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.livebar

import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.PowerManager
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.snapshotFlow
import androidx.constraintlayout.widget.ConstraintLayout
import com.android.app.animation.Interpolators
import com.android.systemui.CoreStartable
import com.android.systemui.common.shared.model.NotificationContainerBounds
import com.android.systemui.customization.clocks.R as ClocksR
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Background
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
import com.android.systemui.statusbar.policy.KeyguardStateController
import com.android.systemui.user.domain.interactor.SelectedUserInteractor
import com.android.systemui.window.domain.interactor.WindowRootViewBlurInteractor
import dagger.Lazy
import java.io.PrintWriter
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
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
 * The notifications stay as Android made them. [LiveBarList] only gives them another place, and
 * while the bar stands in for them, they are not visible.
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
    private val list: LiveBarList,
    private val livePull: LiveBarPull,
    private val icons: LiveBarIcons,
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
    private val keyguardStateController: Lazy<KeyguardStateController>,
    private val blurInteractor: WindowRootViewBlurInteractor,
    @Background private val backgroundDispatcher: CoroutineDispatcher,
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
                        notifications.content(options.live, options.appIcons),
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
    private var isOpenedByWaking = false
    private var isLockScreenShown = false
    private var clearing: Job? = null
    private val notificationList = MutableStateFlow<ViewGroup?>(null)

    override fun start() {
        if (!isAvailable) return
        EnhancedLiveBar.host = this
        music.start()
        scope.launch { showArrivals() }
        scope.launch { forgetRemoved() }
        scope.launch { followClockSize() }
        scope.launch { followNotificationList() }
        scope.launch { followAodTaps() }
        scope.launch { followWaking() }
        scope.launch { followShade() }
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

    override fun replacesAppIcons() = icons.showsSymbols

    // Nobody may write from a phone that is still locked.
    override fun repliesInPlace() =
        bar.showsNotifications && keyguardStateController.get().canDismissLockScreen()

    override val pull
        get() =
            livePull.takeIf {
                replacesNotificationShelf() &&
                    keyguardInteractor.statusBarState.value == StatusBarState.KEYGUARD
            }

    override fun placeNotifications(
        stock: Flow<NotificationContainerBounds>,
        height: () -> Int,
    ) = list.place(stock, height)

    override fun interceptsListTouch(list: ViewGroup, event: MotionEvent) =
        this.list.interceptsTouch(list, event)

    override fun onListTouch(list: ViewGroup, event: MotionEvent) = this.list.onTouch(list, event)

    override fun addPreview(lockScreen: ConstraintLayout, sensor: Rect, alpha: Float) {
        val context = lockScreen.context
        val resources = context.resources
        val density = resources.displayMetrics.density
        // The lock icon has the place of the sensor on other phones.
        val top =
            if (!sensor.isEmpty) sensor.top
            else {
                resources.displayMetrics.heightPixels -
                    resources.getDimensionPixelSize(ClocksR.dimen.lock_icon_margin_bottom) -
                    (LOCK_ICON_DP * density).roundToInt()
            }
        val barBottom = top - (EnhancedLiveBarSection.SENSOR_MARGIN_DP * density).roundToInt()
        val preview =
            LiveBarPreview(
                context,
                barBottom,
                active,
                blurInteractor.isBlurCurrentlySupported,
                backgroundDispatcher,
            )
        // The preview of the clock needs one for everything beside it.
        preview.id = R.id.enhanced_live_bar
        preview.alpha = alpha
        lockScreen.addView(
            preview,
            ConstraintLayout.LayoutParams(
                    ConstraintLayout.LayoutParams.MATCH_CONSTRAINT,
                    ConstraintLayout.LayoutParams.MATCH_CONSTRAINT,
                )
                .apply {
                    startToStart = ConstraintLayout.LayoutParams.PARENT_ID
                    endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
                    topToTop = ConstraintLayout.LayoutParams.PARENT_ID
                    bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID
                },
        )
    }

    /** The window of the lock screen, which also holds the list of notifications. */
    fun attach(root: ViewGroup) {
        notificationList.value = root.findViewById(SysUIR.id.shared_notification_container)
    }

    /** The bar appears on the lock screen or leaves it. */
    fun onLockScreenShown(isShown: Boolean) {
        isLockScreenShown = isShown
        if (isShown) openAfterWaking()
        // A shade that is pulled down only covers it, and may go up again.
        else if (!shadeInteractor.isAnyExpansionGreaterThanZero.value) bar.collapse()
    }

    private fun openAfterWaking() {
        if (!opensAfterWaking) return
        opensAfterWaking = false
        if (cards.value.none { it.key == NotificationsCard.KEY }) return
        isOpenedByWaking = true
        bar.open(NotificationsCard.KEY)
    }

    /**
     * Opens as soon as the phone wakes up. The list then grows out of the pill of the always-on
     * display while the clock moves and the wallpaper lights up, not after that. It goes back into it
     * when the phone goes to sleep.
     */
    private suspend fun followWaking() {
        transitionInteractor.startedKeyguardTransitionStep.collect { step ->
            when (step.to) {
                KeyguardState.LOCKSCREEN -> openAfterWaking()
                KeyguardState.AOD,
                KeyguardState.DOZING -> bar.collapse()
                else -> {}
            }
        }
    }

    /** What [onLockScreenShown] left open, if the lock screen did not come back. */
    private suspend fun followShade() {
        shadeInteractor.isAnyExpansionGreaterThanZero.collect { isPulled ->
            if (!isPulled && !isLockScreenShown) bar.collapse()
        }
    }

    fun onRemove(card: LiveBarCard) {
        if (card !is NotificationsCard) {
            removed.value += card.key
        } else if (clearing?.isActive != true) {
            clearing = scope.launch { clearNotifications() }
        }
    }

    /** First they swipe out, then the list goes back into the bar, which turns to the next card. */
    private suspend fun clearNotifications() {
        val user = selectedUserInteractor.getSelectedUserId()
        try {
            var isLast = true
            if (bar.showsNotifications) {
                isLast = list.swipeOut()
                bar.collapse()
                delay(CLOSE_MS)
            }
            if (isLast) {
                bar.putAway(NotificationsCard.KEY)
                delay(TURN_MS)
            }
        } finally {
            notifCollection.get().dismissAllNotifications(user)
            list.endClearing()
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

    private suspend fun followNotificationList() {
        val isPlainLockScreen =
            combine(
                keyguardInteractor.statusBarState,
                keyguardInteractor.isKeyguardOccluded,
                isStockPulse,
            ) { state, isOccluded, isStockPulse ->
                state == StatusBarState.KEYGUARD && !isOccluded && !isStockPulse
            }
        var last = LiveBarList.State.Stock
        combine(
                notificationList,
                active,
                isPlainLockScreen,
                // Not for quick settings alone, which a finger pulls out of the status bar.
                shadeInteractor.shadeExpansion.map { it > 0f }.distinctUntilChanged(),
                snapshotFlow { bar.mode to bar.showsNotifications },
            ) { list, options, isPlain, isPulled, (mode, isOpen) ->
                val closed = if (isPulled) LiveBarList.State.Pulled else LiveBarList.State.Hidden
                val state =
                    when {
                        // Unlocked, in the shade, or lighting up the always-on display.
                        options == null || !isPlain -> LiveBarList.State.Stock
                        options.notifications -> if (isOpen) LiveBarList.State.Open else closed
                        // Only makes room for an open card.
                        mode != LiveBarState.Mode.Pill -> closed
                        else -> LiveBarList.State.Stock
                    }
                val showsSymbols =
                    (state == LiveBarList.State.Hidden || state == LiveBarList.State.Open) &&
                        options?.notifications == true &&
                        !options.appIcons
                Triple(list, state, showsSymbols)
            }
            .distinctUntilChanged()
            .collectLatest { (view, state, showsSymbols) ->
                if (view == null) return@collectLatest
                val before = last
                last = state
                view.animate().cancel()
                list.show(view, state)
                icons.show(view, showsSymbols)
                // Out of the pill and back into it.
                view.pivotX = view.width / 2f
                view.pivotY = list.pillCenter
                when (state) {
                    LiveBarList.State.Stock -> {
                        view.showAsUsual()
                        if (keyguardInteractor.statusBarState.value == StatusBarState.SHADE_LOCKED) {
                            bar.collapse()
                        }
                    }
                    LiveBarList.State.Pulled -> view.showAsUsual()
                    LiveBarList.State.Open -> {
                        if (view.visibility != View.VISIBLE) {
                            view.alpha = 0f
                            view.scaleX = CLOSED_SCALE
                            view.scaleY = CLOSED_SCALE
                            view.visibility = View.VISIBLE
                        }
                        view.animate()
                            .alpha(1f)
                            .scaleX(1f)
                            .scaleY(1f)
                            .setInterpolator(
                                // As the pill changes its look on the way.
                                if (isOpenedByWaking) Interpolators.STANDARD
                                else Interpolators.EMPHASIZED_DECELERATE
                            )
                            .setDuration(if (isOpenedByWaking) WAKE_MS else OPEN_MS)
                        isOpenedByWaking = false
                    }
                    LiveBarList.State.Hidden -> {
                        if (before == LiveBarList.State.Open) {
                            view.animate()
                                .alpha(0f)
                                .scaleX(CLOSED_SCALE)
                                .scaleY(CLOSED_SCALE)
                                .setInterpolator(Interpolators.EMPHASIZED_ACCELERATE)
                                .setDuration(CLOSE_MS)
                            delay(CLOSE_MS)
                        }
                        // Not only transparent, or it would still take touches.
                        view.visibility = View.INVISIBLE
                    }
                }
            }
    }

    private fun View.showAsUsual() {
        alpha = 1f
        scaleX = 1f
        scaleY = 1f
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
        const val CLOSED_SCALE = 0.6f
        const val LOCK_ICON_DP = 72f

        const val OPEN_MS = 400L
        const val WAKE_MS = 500L
        const val CLOSE_MS = 200L

        /** Until the bar has turned to the next card. */
        const val TURN_MS = 400L
        const val FADE_OUT_MS = 500L
    }
}
