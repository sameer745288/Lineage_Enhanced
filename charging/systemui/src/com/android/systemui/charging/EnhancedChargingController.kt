/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.charging

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.WindowManager
import com.android.systemui.CoreStartable
import com.android.systemui.bouncer.domain.interactor.AlternateBouncerInteractor
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Background
import com.android.systemui.dagger.qualifiers.Main
import com.android.systemui.keyguard.WakefulnessLifecycle
import com.android.systemui.plugins.statusbar.StatusBarStateController
import com.android.systemui.settings.UserTracker
import com.android.systemui.shade.domain.interactor.ShadeInteractor
import com.android.systemui.statusbar.StatusBarState
import com.android.systemui.statusbar.phone.DozeParameters
import com.android.systemui.statusbar.policy.BatteryController
import com.android.systemui.statusbar.policy.ConfigurationController
import com.android.systemui.statusbar.policy.KeyguardStateController
import com.android.systemui.util.concurrency.DelayableExecutor
import java.io.PrintWriter
import java.util.concurrent.Executor
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import org.lineageos.enhanced.charging.ChargingOptions
import org.lineageos.enhanced.charging.ChargingTimeline
import org.lineageos.enhanced.charging.R
import org.lineageos.enhanced.charging.SamArtwork
import org.lineageos.enhanced.charging.SamChargingView

/**
 * Shows SAM once when a charger is connected while the lock screen is visible. Everything here
 * runs on the main thread, only the artwork is decoded in the background.
 *
 * A session starts with the charger and ends with [dismiss]. Listeners, window and artwork exist
 * only during a session.
 */
@SysUISingleton
class EnhancedChargingController
@Inject
constructor(
    @Application private val context: Context,
    @Application private val scope: CoroutineScope,
    @Main private val mainExecutor: DelayableExecutor,
    @Background private val backgroundExecutor: Executor,
    private val windowManager: WindowManager,
    private val batteryController: BatteryController,
    private val configurationController: ConfigurationController,
    private val keyguardStateController: KeyguardStateController,
    private val statusBarStateController: StatusBarStateController,
    private val wakefulnessLifecycle: WakefulnessLifecycle,
    private val dozeParameters: DozeParameters,
    private val alternateBouncerInteractor: AlternateBouncerInteractor,
    private val shadeInteractor: ShadeInteractor,
    private val userTracker: UserTracker,
) : CoreStartable, EnhancedCharging.Host {

    private enum class State {
        IDLE,
        /** The charger is turning the screen on. */
        WAITING_FOR_SCREEN,
        LOADING,
        SHOWING,
    }

    private var state = State.IDLE
    private var bootCompleted = false

    // Counts sessions, so that artwork for an old one is dropped.
    private var session = 0
    private var level = 0
    private var wasUnlocked = false
    private var options: ChargingOptions? = null
    private var fallback: Runnable? = null
    private var view: SamChargingView? = null
    private var cancelTimeout: Runnable? = null
    private var flowJob: Job? = null

    override fun start() {
        if (context.resources.getBoolean(R.bool.config_enhancedChargingAnimation)) {
            EnhancedCharging.host = this
        }
    }

    override fun onBootCompleted() {
        bootCompleted = true
    }

    override fun handlesWiredConnection(): Boolean =
        bootCompleted &&
            batteryController.isPluggedIn &&
            !batteryController.isPluggedInWireless &&
            !batteryController.isChargingSourceDock &&
            isLockScreenClear() &&
            // Always-on display stays on when charging starts and has its own indication.
            (isScreenAwake() || isWaking() || !dozeParameters.alwaysOn) &&
            readOptions().enabled

    override fun onWiredConnected(level: Int, fallback: Runnable): Boolean {
        dismiss()
        if (!handlesWiredConnection()) return false
        this.level = level
        this.fallback = fallback
        options = readOptions()
        wasUnlocked = keyguardStateController.isUnlocked
        state = State.WAITING_FOR_SCREEN
        startListening()
        if (isScreenAwake()) {
            load()
        } else {
            // Never turns the screen on. It only waits for the system to do that.
            cancelTimeout = mainExecutor.executeDelayed({ dismiss() }, SCREEN_TIMEOUT_MS)
        }
        return true
    }

    private fun load() {
        if (state != State.WAITING_FOR_SCREEN) return
        state = State.LOADING
        cancelTimeout?.run()
        cancelTimeout = null
        val current = session
        val animate = ValueAnimator.areAnimatorsEnabled()
        backgroundExecutor.execute {
            val artwork =
                try {
                    if (animate) SamArtwork.animated(context.resources)
                    else SamArtwork.still(context.resources)
                } catch (e: Exception) {
                    Log.e(TAG, "Cannot load the artwork", e)
                    null
                }
            mainExecutor.execute { if (current == session) show(artwork) }
        }
    }

    private fun show(artwork: Drawable?) {
        val options = options
        val stockEffect = fallback
        if (artwork == null || options == null) {
            dismiss()
            stockEffect?.run()
            return
        }
        val newView = SamChargingView(context)
        newView.setLevel(level)
        newView.setRingColor(options.ringColor(context))
        try {
            windowManager.addView(newView, layoutParams())
        } catch (e: RuntimeException) {
            Log.e(TAG, "Cannot add the window", e)
            dismiss()
            stockEffect?.run()
            return
        }
        view = newView
        state = State.SHOWING
        newView.play(artwork, ChargingTimeline.fadeStart(options.seconds)) { dismiss() }
    }

    /** Ends the session at once. Safe to call at any time. */
    private fun dismiss() {
        if (state == State.IDLE) return
        state = State.IDLE
        session++
        cancelTimeout?.run()
        cancelTimeout = null
        stopListening()
        view?.let {
            it.stop()
            windowManager.removeViewImmediate(it)
        }
        view = null
        fallback = null
        options = null
    }

    private fun onStateChanged() {
        when {
            state == State.IDLE -> {}
            !isLockScreenClear() -> dismiss()
            !wasUnlocked && keyguardStateController.isUnlocked -> dismiss()
            state == State.WAITING_FOR_SCREEN -> if (isScreenAwake()) load()
            !isScreenAwake() -> dismiss()
        }
    }

    /** The lock screen is in front, and the user is not on the way to unlock or to the shade. */
    private fun isLockScreenClear(): Boolean =
        keyguardStateController.isVisible &&
            statusBarStateController.state == StatusBarState.KEYGUARD &&
            !keyguardStateController.isPrimaryBouncerShowing &&
            !keyguardStateController.isKeyguardGoingAway &&
            keyguardStateController.dismissAmount < SWIPE_TOLERANCE &&
            !alternateBouncerInteractor.isVisibleState() &&
            !shadeInteractor.isQsExpanded.value

    private fun isScreenAwake(): Boolean =
        wakefulnessLifecycle.wakefulness == WakefulnessLifecycle.WAKEFULNESS_AWAKE &&
            !statusBarStateController.isDozing

    private fun isWaking(): Boolean =
        wakefulnessLifecycle.wakefulness == WakefulnessLifecycle.WAKEFULNESS_WAKING

    private fun readOptions() = ChargingOptions.read(context.contentResolver, userTracker.userId)

    private fun layoutParams(): WindowManager.LayoutParams {
        val bounds = windowManager.currentWindowMetrics.bounds
        val preferred =
            TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                SIZE_DP,
                context.resources.displayMetrics,
            )
        val size = minOf(preferred, minOf(bounds.width(), bounds.height()) * MAX_SCREEN_SHARE)
        return WindowManager.LayoutParams(
                size.toInt(),
                size.toInt(),
                WindowManager.LayoutParams.TYPE_KEYGUARD_DIALOG,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT,
            )
            .apply {
                gravity = Gravity.CENTER
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                fitInsetsTypes = 0
                title = "Enhanced Charging Animation"
                packageName = context.opPackageName
                setTrustedOverlay()
            }
    }

    private fun startListening() {
        keyguardStateController.addCallback(keyguardCallback)
        statusBarStateController.addCallback(statusBarStateListener)
        wakefulnessLifecycle.addObserver(wakefulnessObserver)
        configurationController.addCallback(configurationListener)
        userTracker.addCallback(userCallback, mainExecutor)
        flowJob =
            scope.launch {
                merge(alternateBouncerInteractor.isVisible, shadeInteractor.isQsExpanded).collect {
                    onStateChanged()
                }
            }
        // Last, because it reports the current state at once.
        batteryController.addCallback(batteryCallback)
    }

    private fun stopListening() {
        batteryController.removeCallback(batteryCallback)
        keyguardStateController.removeCallback(keyguardCallback)
        statusBarStateController.removeCallback(statusBarStateListener)
        wakefulnessLifecycle.removeObserver(wakefulnessObserver)
        configurationController.removeCallback(configurationListener)
        userTracker.removeCallback(userCallback)
        flowJob?.cancel()
        flowJob = null
    }

    private val batteryCallback =
        object : BatteryController.BatteryStateChangeCallback {
            override fun onBatteryLevelChanged(level: Int, pluggedIn: Boolean, charging: Boolean) {
                if (pluggedIn) {
                    this@EnhancedChargingController.level = level
                    view?.setLevel(level)
                } else {
                    dismiss()
                }
            }
        }

    private val keyguardCallback =
        object : KeyguardStateController.Callback {
            override fun onUnlockedChanged() = onStateChanged()

            override fun onKeyguardShowingChanged() = onStateChanged()

            override fun onPrimaryBouncerShowingChanged() = onStateChanged()

            override fun onKeyguardGoingAwayChanged() = onStateChanged()

            override fun onKeyguardDismissAmountChanged() = onStateChanged()
        }

    private val statusBarStateListener =
        object : StatusBarStateController.StateListener {
            override fun onStateChanged(newState: Int) =
                this@EnhancedChargingController.onStateChanged()

            override fun onDozingChanged(isDozing: Boolean) =
                this@EnhancedChargingController.onStateChanged()
        }

    private val wakefulnessObserver =
        object : WakefulnessLifecycle.Observer {
            override fun onFinishedWakingUp() = onStateChanged()

            override fun onStartedGoingToSleep() = dismiss()
        }

    private val configurationListener =
        object : ConfigurationController.ConfigurationListener {
            // Rotation and display size. Keeps playing in the new size.
            override fun onConfigChanged(newConfig: Configuration) {
                view?.let { windowManager.updateViewLayout(it, layoutParams()) }
            }
        }

    private val userCallback =
        object : UserTracker.Callback {
            override fun onUserChanging(newUser: Int, userContext: Context) = dismiss()
        }

    override fun dump(pw: PrintWriter, args: Array<out String>) {
        pw.println("available=${EnhancedCharging.host === this} state=$state sessions=$session")
    }

    private companion object {
        const val TAG = "EnhancedCharging"
        const val SIZE_DP = 280f
        const val MAX_SCREEN_SHARE = 0.8f
        const val SWIPE_TOLERANCE = 0.02f
        const val SCREEN_TIMEOUT_MS = 2000L
    }
}
