/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.livebar

import android.content.Context
import android.content.res.Configuration
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.os.SystemClock
import android.view.Display
import android.view.Surface
import androidx.compose.runtime.snapshotFlow
import com.android.app.displaylib.PerDisplayRepository
import com.android.systemui.CoreStartable
import com.android.systemui.activity.data.repository.ActivityManagerRepository
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.display.dagger.SystemUIDisplaySubcomponent
import com.android.systemui.haptics.slider.compose.ui.SliderHapticsViewModel
import com.android.systemui.keyguard.domain.interactor.KeyguardInteractor
import com.android.systemui.log.LogBuffer
import com.android.systemui.log.core.Logger
import com.android.systemui.power.domain.interactor.PowerInteractor
import com.android.systemui.shade.ShadeViewController
import com.android.systemui.shade.domain.interactor.ShadeInteractor
import com.android.systemui.statusbar.chips.StatusBarChipsLog
import com.android.systemui.statusbar.notification.domain.interactor.HeadsUpNotificationInteractor
import com.android.systemui.statusbar.policy.ConfigurationController
import com.android.systemui.shared.settings.data.repository.SecureSettingsRepository
import dagger.Lazy
import java.io.PrintWriter
import javax.inject.Inject
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import org.lineageos.enhanced.livebar.ChargingCard
import org.lineageos.enhanced.livebar.LiveBarCard
import org.lineageos.enhanced.livebar.LiveBarOptions
import org.lineageos.enhanced.livebar.LiveCard
import org.lineageos.enhanced.livebar.LiveIslandOptions
import org.lineageos.enhanced.livebar.LiveIslandState
import org.lineageos.enhanced.livebar.MusicCard

/**
 * Decides what the island around the camera shows and when. It is only for the unlocked phone: the
 * lock screen has the Live Bar.
 */
@SysUISingleton
class LiveIslandController
@Inject
constructor(
    @Application private val context: Context,
    @Application private val scope: CoroutineScope,
    settings: SecureSettingsRepository,
    private val liveBar: EnhancedLiveBarController,
    private val music: LiveBarMusic,
    private val notifications: LiveBarNotifications,
    private val battery: LiveBarBattery,
    private val controls: LiveBarControls,
    keyguardInteractor: KeyguardInteractor,
    powerInteractor: PowerInteractor,
    private val shadeInteractor: ShadeInteractor,
    private val headsUpInteractor: HeadsUpNotificationInteractor,
    private val displays: Lazy<PerDisplayRepository<SystemUIDisplaySubcomponent>>,
    private val activityManager: ActivityManagerRepository,
    private val configurationController: ConfigurationController,
    private val shadeViewController: Lazy<ShadeViewController>,
    private val sliderHaptics: SliderHapticsViewModel.Factory,
    @StatusBarChipsLog private val logBuffer: LogBuffer,
) : CoreStartable {

    val state = LiveIslandState()

    private val isOpen = snapshotFlow { state.isOpen }

    /** The camera in the pixels of the screen, while it is in the middle of the upper edge. */
    private val camera = MutableStateFlow<RectF?>(null)

    private val options: StateFlow<LiveIslandOptions?> =
        combine(LiveIslandOptions.KEYS.map { settings.intSetting(it, 1) }) { values ->
                LiveIslandOptions.of(values.map { it != 0 })
            }
            .stateIn(scope, SharingStarted.Eagerly, null)

    /** The options while the island is in use, otherwise null. */
    private val active: Flow<LiveIslandOptions?> =
        combine(options, camera) { options, camera ->
                options?.takeIf { liveBar.isAvailable && it.enabled && camera != null }
            }
            .distinctUntilChanged()

    /** Null while the phone is locked or asleep. */
    private val content: StateFlow<List<LiveBarCard>?> =
        combine(active, keyguardInteractor.isKeyguardShowing, powerInteractor.isAwake) {
                options,
                isLocked,
                isAwake ->
                options?.takeIf { !isLocked && isAwake }
            }
            .distinctUntilChanged()
            .flatMapLatest { options -> if (options == null) flowOf(null) else cardsFor(options) }
            .stateIn(scope, SharingStarted.Eagerly, null)

    private fun cardsFor(options: LiveIslandOptions): Flow<List<LiveBarCard>> =
        combine(
                if (options.music) playingMusic() else flowOf(null),
                if (options.live) {
                    notifications.unlockedLive.onStart { emit(emptyList()) }
                } else {
                    flowOf(emptyList())
                },
                if (options.charging) newCharger() else flowOf(null),
                controls.cards(options.forControls()),
            ) { music, live, charger, controls ->
                (live + controls + listOfNotNull(music)).sortedBy { it.order } to charger
            }
            // The charger comes first, because it leaves by itself.
            .map { (cards, charger) -> listOfNotNull(charger) + cards }

    private fun LiveIslandOptions.forControls() =
        LiveBarOptions(
            enabled = true,
            music = false,
            live = false,
            notifications = false,
            charging = false,
            torch = torch,
            // These would be there for hours.
            alarm = false,
            modes = false,
            hotspot = hotspot,
            recording = recording,
            aod = false,
            appIcons = false,
        )

    /** Music that was paused stays for a moment, or as long as its card is open. */
    private fun playingMusic(): Flow<MusicCard?> {
        var isShown = false
        return music.card
            .transformLatest { card ->
                if (card?.playing == true) isShown = true
                emit(card.takeIf { isShown })
                if (card?.playing != true && isShown) {
                    delay(PAUSED_MS)
                    waitUntilClosed()
                    isShown = false
                    emit(null)
                }
            }
            .onStart { emit(null) }
    }

    private fun newCharger(): Flow<ChargingCard?> =
        battery.card
            .transformLatest { card ->
                val left =
                    if (card == null || card.connectedAt == 0L) 0L
                    else card.connectedAt + CHARGER_MS - SystemClock.elapsedRealtime()
                if (left > 0) {
                    emit(card)
                    delay(left)
                    waitUntilClosed()
                }
                emit(null)
            }
            .onStart { emit(null) }

    private suspend fun waitUntilClosed() {
        isOpen.first { !it }
    }

    /** What the user swiped away, until it ends. */
    private val hidden = MutableStateFlow<Set<String>>(emptySet())

    /** The apps on the screen, which show themselves what they do. */
    private val visibleApps: Flow<Set<Int>> =
        content
            .map { cards -> cards.orEmpty().mapNotNullTo(mutableSetOf()) { it.uid } }
            .distinctUntilChanged()
            .flatMapLatest { uids ->
                if (uids.isEmpty()) {
                    flowOf(emptySet())
                } else {
                    val logger = Logger(logBuffer, TAG)
                    combine(
                        uids.map { uid ->
                            activityManager.createIsAppVisibleFlow(uid, logger, TAG).map { isVisible ->
                                uid.takeIf { isVisible }
                            }
                        }
                    ) {
                        it.filterNotNull().toSet()
                    }
                }
            }

    private val LiveBarCard.uid: Int?
        get() =
            when (this) {
                is LiveCard -> uid
                is MusicCard -> uid
                else -> null
            }

    /** Whether the status bar is in view and nothing lies over it. */
    private val hasPlace: Flow<Boolean> =
        combine(
                isStatusBarShown(),
                shadeInteractor.isAnyExpansionGreaterThanZero,
                headsUpInteractor.hasPinnedRows.onStart { emit(false) },
                isOpen,
            ) { isStatusBarShown, isShadeOpen, hasHeadsUp, isOpen ->
                // An open card stays above a notification that comes in.
                isStatusBarShown && !isShadeOpen && (!hasHeadsUp || isOpen)
            }
            .distinctUntilChanged()

    private fun isStatusBarShown(): Flow<Boolean> {
        val mode =
            displays.get()[Display.DEFAULT_DISPLAY]?.statusBarModeRepo ?: return flowOf(true)
        return combine(
            mode.isInFullscreenMode,
            mode.isTransientShown,
            mode.ongoingProcessRequiresStatusBarVisible,
        ) { isFullscreen, isTransient, isRequired ->
            !isFullscreen || isTransient || isRequired
        }
    }

    override fun start() {
        if (!liveBar.isAvailable) return
        findCamera()
        configurationController.addCallback(
            object : ConfigurationController.ConfigurationListener {
                override fun onConfigChanged(newConfig: Configuration?) = findCamera()
            }
        )
        scope.launch {
            active.collect {
                EnhancedLiveIsland.replaced.value =
                    EnhancedLiveIsland.Replaced(
                        live = it?.live == true,
                        recording = it?.recording == true,
                    )
            }
        }
        scope.launch {
            isOpen.distinctUntilChanged().collect { EnhancedLiveIsland.showIcons(!it) }
        }
        scope.launch {
            // Kept while the phone is locked.
            content.collect { cards ->
                if (cards == null) return@collect
                val running = cards.map { it.key }.toSet()
                hidden.value = hidden.value intersect running
                state.keep(running)
            }
        }
        scope.launch {
            val cards: Flow<List<LiveBarCard>> =
                combine(content, hidden, visibleApps, hasPlace) { cards, hidden, apps, hasPlace ->
                    if (!hasPlace) emptyList()
                    else cards.orEmpty().filter { it.key !in hidden && (it.uid == null || it.uid !in apps) }
                }
            var view: LiveIslandWindow? = null
            cards.distinctUntilChanged().collect {
                if (view == null && it.isNotEmpty()) view = createWindow()
                view?.show(it)
                // Such as when the screen turns off or the shade opens.
                if (it.isEmpty()) state.close()
            }
        }
    }

    private fun createWindow() =
        LiveIslandWindow.create(
            context,
            state,
            camera,
            sliderHaptics,
            onHide = { hidden.value += it.key },
            onPull = { shadeViewController.get().handleExternalTouch(it) },
        )

    /** Only a hole in the middle of the upper edge, and only while that edge is up. */
    private fun findCamera() {
        val display =
            context.getSystemService(DisplayManager::class.java)!!.getDisplay(Display.DEFAULT_DISPLAY)
        val path = display?.takeIf { it.rotation == Surface.ROTATION_0 }?.cutout?.cutoutPath
        if (path == null) {
            camera.value = null
            return
        }
        val hole = RectF().also { path.computeBounds(it, true) }
        val density = context.resources.displayMetrics.density
        val isInMiddle = abs(hole.centerX() - display.mode.physicalWidth / 2f) < MAX_OFF_CENTER_DP * density
        val isHole = !hole.isEmpty && hole.width() < MAX_HOLE_DP * density && hole.top > 0
        camera.value = hole.takeIf { isInMiddle && isHole }
    }

    override fun dump(pw: PrintWriter, args: Array<out String>) {
        pw.println("options=${options.value} camera=${camera.value}")
        pw.println("replaced=${EnhancedLiveIsland.replaced.value}")
        pw.println("open=${state.isOpen} away=${state.isAway} hidden=${hidden.value.size}")
    }

    private companion object {
        const val TAG = "LiveIsland"
        const val PAUSED_MS = 8000L
        const val CHARGER_MS = 5000L
        const val MAX_OFF_CENTER_DP = 12f
        const val MAX_HOLE_DP = 48f
    }
}
