/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.livebar

import android.app.AlarmManager.AlarmClockInfo
import android.content.Context
import android.content.Intent
import android.icu.text.MessageFormat
import android.media.projection.StopReason
import android.provider.Settings
import android.text.format.DateFormat
import android.text.format.DateUtils
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Background
import com.android.systemui.dagger.qualifiers.Main
import com.android.systemui.flashlight.domain.interactor.FlashlightInteractor
import com.android.systemui.flashlight.shared.model.FlashlightModel
import com.android.systemui.plugins.ActivityStarter
import com.android.systemui.power.domain.interactor.PowerInteractor
import com.android.systemui.res.R as SysUIR
import com.android.systemui.screenrecord.data.model.ScreenRecordModel
import com.android.systemui.screenrecord.data.repository.ScreenRecordRepository
import com.android.systemui.settings.UserTracker
import com.android.systemui.statusbar.policy.CastController
import com.android.systemui.statusbar.policy.CastDevice
import com.android.systemui.statusbar.policy.HotspotController
import com.android.systemui.statusbar.policy.NextAlarmController
import com.android.systemui.statusbar.policy.domain.interactor.ZenModeInteractor
import dagger.Lazy
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import org.lineageos.enhanced.livebar.ControlCard
import org.lineageos.enhanced.livebar.ControlCard.Kind
import org.lineageos.enhanced.livebar.ControlLevel
import org.lineageos.enhanced.livebar.LiveBarOptions
import org.lineageos.enhanced.livebar.R

/**
 * What is on in the phone itself, a card each: both torches, the hotspot, a mode, a recording,
 * casting and the next alarm. Whatever Quick Settings can turn off on the lock screen, a card can
 * too. Everything else asks to unlock first.
 */
@SysUISingleton
class LiveBarControls
@Inject
constructor(
    @Application private val context: Context,
    @Background private val scope: CoroutineScope,
    @Background private val backgroundDispatcher: CoroutineDispatcher,
    @Main private val mainDispatcher: CoroutineDispatcher,
    private val flashlight: FlashlightInteractor,
    private val glyphs: LiveBarGlyphTorch,
    private val hotspotController: HotspotController,
    private val castController: CastController,
    private val nextAlarmController: NextAlarmController,
    private val zenModeInteractor: ZenModeInteractor,
    private val screenRecordRepository: ScreenRecordRepository,
    powerInteractor: PowerInteractor,
    private val userTracker: UserTracker,
    private val activityStarter: Lazy<ActivityStarter>,
    private val touches: LiveBarTouches,
) {
    fun cards(options: LiveBarOptions): Flow<List<ControlCard>> {
        val cards = buildList {
            if (options.torch) {
                add(torch)
                add(glyphTorch)
            }
            if (options.alarm) add(alarm)
            if (options.hotspot) add(hotspot)
            if (options.modes) add(mode)
            if (options.recording) {
                add(recording)
                add(casting)
            }
        }
        if (cards.isEmpty()) return flowOf(emptyList())
        return combine(cards.map { card -> card.onStart { emit(null) } }) { it.filterNotNull() }
            .distinctUntilChanged()
            .flowOn(backgroundDispatcher)
    }

    private val turnOffTorch = touches.guard { flashlight.setEnabled(false) }

    /** While a finger moves the brightness, also to 0 and back, the card stays. */
    private val isTorchHeld = MutableStateFlow(false)
    private var release: Job? = null

    private fun holdTorch(time: Long) {
        isTorchHeld.value = true
        release?.cancel()
        release =
            scope.launch {
                delay(time)
                isTorchHeld.value = false
            }
    }

    /**
     * Turns the torch off at 0. Off, it already has the level it would start with, so that setting
     * the same level does nothing: then it has to be turned on instead.
     */
    private fun switchTorch(level: Int): Boolean {
        val state = flashlight.state.value as? FlashlightModel.Available.Level
        val isStart = state != null && !state.enabled && state.level == level
        if (level == 0 || isStart) flashlight.setEnabled(level != 0)
        return level == 0 || isStart
    }

    private fun changeTorch(level: Int) {
        holdTorch(HOLD_MS)
        if (!switchTorch(level)) flashlight.setTemporaryLevel(level)
    }

    private fun keepTorch(level: Int) {
        holdTorch(RELEASE_MS)
        if (!switchTorch(level)) flashlight.setLevel(level)
    }

    private val torch: Flow<ControlCard?> =
        combine(flashlight.state, isTorchHeld) { state, isHeld ->
            if (state !is FlashlightModel.Available || !(state.enabled || isHeld)) return@combine null
            val level = state as? FlashlightModel.Available.Level
            // Off, it still has the level it would start with.
            val value = if (state.enabled) level?.level ?: 0 else 0
            ControlCard(
                Kind.Torch,
                icon = icon(SysUIR.drawable.vd_flashlight_on),
                title = context.getString(SysUIR.string.quick_settings_flashlight_label),
                text =
                    if (level == null) context.getString(SysUIR.string.switch_bar_on)
                    else context.getString(R.string.livebar_percent, value * 100 / level.max),
                level =
                    level?.let {
                        ControlLevel(
                            value,
                            it.max,
                            onChange = ::changeTorch,
                            onChanged = ::keepTorch,
                        )
                    },
                onStop = turnOffTorch,
            )
        }

    /** Goes off by itself after a while. Its brightness is the one of all Glyph lights. */
    private val glyphTorch: Flow<ControlCard?> =
        glyphs.state.map { state ->
            if (state == LiveBarGlyphTorch.State.Off) return@map null
            ControlCard(
                Kind.GlyphTorch,
                icon = icon(R.drawable.livebar_glyph_torch),
                title = context.getString(R.string.livebar_glyph_torch),
                text =
                    context.getString(
                        if (state == LiveBarGlyphTorch.State.On) SysUIR.string.switch_bar_on
                        else R.string.livebar_paused
                    ),
                onStop = touches.guard { glyphs.turnOff() },
                onOpen = opens(glyphs.settings()),
            )
        }

    private val hotspot: Flow<ControlCard?> =
        callbackFlow {
                val callback =
                    HotspotController.Callback { isOn, devices ->
                        trySend(if (isOn) devices else null)
                    }
                hotspotController.addCallback(callback)
                awaitClose { hotspotController.removeCallback(callback) }
            }
            .conflate()
            .flowOn(mainDispatcher)
            .distinctUntilChanged()
            .map { devices ->
                if (devices == null) return@map null
                ControlCard(
                    Kind.Hotspot,
                    icon = icon(SysUIR.drawable.ic_hotspot),
                    title = context.getString(SysUIR.string.quick_settings_hotspot_label),
                    text = devicesText(devices),
                    shortText = devices.takeIf { it > 0 }?.toString(),
                    onStop = touches.guard { hotspotController.setHotspotEnabled(false) },
                    onOpen = opens(Settings.ACTION_WIFI_TETHER_SETTING),
                )
            }

    private val mode: Flow<ControlCard?> =
        zenModeInteractor.activeModes.map { active ->
            val main = active.main ?: return@map null
            ControlCard(
                Kind.Mode,
                id = main.id,
                icon = main.icon.drawable,
                title = main.name,
                // Others that are on at the same time.
                text =
                    active.names.drop(1).joinToString().ifEmpty {
                        context.getString(SysUIR.string.zen_mode_on)
                    },
                onStop =
                    touches.guard {
                        zenModeInteractor.modes.value
                            .firstOrNull { it.id == main.id }
                            ?.let { zenModeInteractor.deactivateMode(it) }
                    },
                onOpen = opens(Settings.ACTION_ZEN_MODE_SETTINGS),
            )
        }

    /** Android ends the recordings of other apps when the phone locks, but not its own. */
    private val recording: Flow<ControlCard?> =
        screenRecordRepository.screenRecordState.map { state ->
            if (state !is ScreenRecordModel.Recording) return@map null
            ControlCard(
                Kind.Recording,
                icon = icon(SysUIR.drawable.ic_screenrecord),
                title = context.getString(SysUIR.string.quick_settings_screen_record_label),
                text = context.getString(SysUIR.string.screenrecord_ongoing_screen_only),
                onStop =
                    touches.guard {
                        scope.launch(backgroundDispatcher) {
                            screenRecordRepository.stopRecording(StopReason.STOP_QS_TILE)
                        }
                    },
            )
        }

    private val casting: Flow<ControlCard?> =
        callbackFlow {
                val callback =
                    CastController.Callback {
                        trySend(
                            castController.castDevices.firstOrNull {
                                it.isCasting && it.origin == CastDevice.CastOrigin.MediaRouter
                            }
                        )
                    }
                castController.addCallback(callback)
                awaitClose { castController.removeCallback(callback) }
            }
            .conflate()
            .flowOn(mainDispatcher)
            .distinctUntilChanged()
            .map { device ->
                if (device == null) return@map null
                ControlCard(
                    Kind.Casting,
                    icon = icon(SysUIR.drawable.ic_cast_connected),
                    title = context.getString(SysUIR.string.quick_settings_casting),
                    text =
                        device.name
                            ?: context.getString(
                                SysUIR.string.quick_settings_cast_device_default_name
                            ),
                    onStop =
                        touches.guard {
                            activityStarter.get().postQSRunnableDismissingKeyguard {
                                castController.stopCasting(device, StopReason.STOP_QS_TILE)
                            }
                        },
                )
            }

    private val nextAlarm: Flow<AlarmClockInfo?> =
        callbackFlow {
                val callback = NextAlarmController.NextAlarmChangeCallback { trySend(it) }
                nextAlarmController.addCallback(callback)
                awaitClose { nextAlarmController.removeCallback(callback) }
            }
            .conflate()
            .flowOn(mainDispatcher)

    private val alarm: Flow<ControlCard?> =
        // The delay stands still while the phone sleeps, so this looks again when it wakes up.
        combine(nextAlarm, powerInteractor.isAwake) { alarm, _ -> alarm }
            .transformLatest { alarm ->
                if (alarm == null) {
                    emit(null)
                    return@transformLatest
                }
                val wait = alarm.triggerTime - System.currentTimeMillis() - ALARM_AHEAD_MS
                if (wait > 0) {
                    emit(null)
                    delay(wait)
                }
                emit(alarm.toCard())
            }

    private fun AlarmClockInfo.toCard(): ControlCard {
        val is24Hour = DateFormat.is24HourFormat(context, userTracker.userId)
        val pattern =
            DateFormat.getBestDateTimePattern(Locale.getDefault(), if (is24Hour) "Hm" else "hma")
        val day =
            DateUtils.getRelativeTimeSpanString(
                triggerTime,
                System.currentTimeMillis(),
                DateUtils.DAY_IN_MILLIS,
            )
        val intent = showIntent
        return ControlCard(
            Kind.Alarm,
            id = triggerTime.toString(),
            icon = icon(SysUIR.drawable.ic_alarm),
            title = context.getString(R.string.livebar_next_alarm),
            text = day.toString(),
            time = DateFormat.format(pattern, triggerTime).toString(),
            onOpen =
                intent?.let {
                    touches.guard { activityStarter.get().postStartActivityDismissingKeyguard(it) }
                },
        )
    }

    private fun devicesText(devices: Int): String {
        if (devices == 0) return context.getString(SysUIR.string.switch_bar_on)
        val pattern =
            context.getString(SysUIR.string.quick_settings_hotspot_secondary_label_num_devices)
        return MessageFormat(pattern, Locale.getDefault()).format(mapOf("count" to devices))
    }

    private fun opens(action: String) = opens(Intent(action))

    private fun opens(intent: Intent) = touches.guard {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        activityStarter.get().postStartActivityDismissingKeyguard(intent, 0)
    }

    private fun icon(id: Int) = context.getDrawable(id)

    private companion object {
        const val ALARM_AHEAD_MS = 12 * DateUtils.HOUR_IN_MILLIS

        /** Without a sign of the finger, such as when the screen turns off meanwhile. */
        const val HOLD_MS = 5000L

        /** Until the torch followed, or to see it go off. */
        const val RELEASE_MS = 500L
    }
}
