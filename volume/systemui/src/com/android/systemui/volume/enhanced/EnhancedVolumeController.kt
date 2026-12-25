/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.volume.enhanced

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.android.settingslib.volume.domain.interactor.AudioModeInteractor
import com.android.settingslib.volume.domain.interactor.AudioVolumeInteractor
import com.android.settingslib.volume.shared.model.AudioStream
import com.android.settingslib.volume.shared.model.AudioStreamModel
import com.android.systemui.CoreStartable
import com.android.systemui.classifier.Classifier
import com.android.systemui.classifier.domain.interactor.FalsingInteractor
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Background
import com.android.systemui.haptics.slider.compose.ui.SliderHapticsViewModel
import com.android.systemui.plugins.VolumeDialogController
import com.android.systemui.shared.settings.data.repository.SecureSettingsRepository
import com.android.systemui.volume.Events
import com.android.systemui.volume.VolumeComponent
import com.android.systemui.volume.VolumeDialogControllerImpl
import dagger.Lazy
import java.io.PrintWriter
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.lineageos.enhanced.volume.R
import org.lineageos.enhanced.volume.VolumeSliderOptions

/**
 * The volume for the slider in Quick Settings, which replaces the dialog while in view. It is the
 * one of a call while there is one, otherwise the one of media.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@SysUISingleton
class EnhancedVolumeController
@Inject
constructor(
    @Application private val context: Context,
    @Application private val scope: CoroutineScope,
    @Background private val backgroundHandler: Handler,
    private val audio: AudioVolumeInteractor,
    audioMode: AudioModeInteractor,
    private val dialogController: VolumeDialogController,
    private val volumeComponent: Lazy<VolumeComponent>,
    private val falsing: FalsingInteractor,
    private val settings: SecureSettingsRepository,
    val hapticsFactory: SliderHapticsViewModel.Factory,
) : CoreStartable {

    private val stream: StateFlow<AudioStream> =
        audioMode.isOngoingCall
            .map { if (it) CALL else MEDIA }
            .stateIn(scope, SharingStarted.Eagerly, MEDIA)

    /** Null until it is read. The volume is the lowest one while muted. */
    val volume: StateFlow<AudioStreamModel?> =
        stream
            .flatMapLatest { audio.getAudioStream(it) }
            .stateIn(scope, SharingStarted.WhileSubscribed(), null)

    /** Null until they are read. */
    var options by mutableStateOf<VolumeSliderOptions?>(null)
        private set

    /** Only the latest one matters while a finger moves. */
    private val requests = Channel<Pair<AudioStream, Int>>(Channel.CONFLATED)

    /** Both forms of Quick Settings have a slider while one turns into the other. */
    private val slidersInView = mutableSetOf<Any>()

    @Volatile private var isInView = false
    @Volatile private var isDialogVisible = false
    /** What the volume keys changed last. */
    @Volatile private var activeStream = AudioManager.STREAM_MUSIC

    override fun start() {
        if (!context.resources.getBoolean(R.bool.config_enhancedVolumeSlider)) return
        // On the same thread as the requests for the dialog, so always ahead of them.
        dialogController.addCallback(ActiveStreamCallback(), backgroundHandler)
        scope.launch { for ((stream, level) in requests) audio.setVolume(stream, level) }
        // A call can begin or end while the slider is in view.
        scope.launch { stream.collect { if (isInView) takeKeys() } }
        scope.launch {
            val (show, position) =
                VolumeSliderOptions.DEFAULTS.map { (key, default) ->
                    settings.intSetting(key, default)
                }
            combine(show, position, ::VolumeSliderOptions).collect { options = it }
        }
        EnhancedVolume.controller = this
    }

    fun setLevel(stream: AudioStream, level: Int) {
        requests.trySend(stream to level)
    }

    fun onTouchEnd() {
        falsing.isFalseTouch(Classifier.BRIGHTNESS_SLIDER)
    }

    /** [slider] is only to tell them apart. */
    fun setInView(slider: Any, inView: Boolean) {
        if (inView) slidersInView += slider else slidersInView -= slider
        if (isInView == slidersInView.isNotEmpty()) return
        isInView = !isInView
        if (isInView && isDialogVisible && isOfPhone(activeStream)) {
            volumeComponent.get().dismissNow()
        }
        // Without music the volume keys do nothing until Android knows of a visible control.
        dialogController.notifyVisible(isInView || isDialogVisible)
        if (isInView) takeKeys()
    }

    /**
     * Lets the volume keys change what the slider shows. Otherwise they change the ringtone for a
     * while after a notification. Android takes this back once no volume control is visible.
     */
    private fun takeKeys() {
        dialogController.setActiveStream(stream.value.value, false)
    }

    /** Only the volume of a cast device still needs the dialog, because the slider has none. */
    fun replacesDialog(reason: Int): Boolean =
        isInView && reason == Events.SHOW_REASON_VOLUME_CHANGED && isOfPhone(activeStream)

    private fun isOfPhone(stream: Int) =
        stream < VolumeDialogControllerImpl.DYNAMIC_STREAM_BROADCAST

    fun onDialogVisible(isVisible: Boolean): Boolean {
        isDialogVisible = isVisible
        return isVisible || isInView
    }

    override fun dump(pw: PrintWriter, args: Array<out String>) {
        pw.println("inView=$isInView dialogVisible=$isDialogVisible activeStream=$activeStream")
        pw.println("options=$options")
        pw.println("stream=${stream.value} volume=${volume.value?.volume}")
    }

    private inner class ActiveStreamCallback : VolumeDialogController.Callbacks {
        override fun onStateChanged(state: VolumeDialogController.State) {
            activeStream = state.activeStream
            // Something else changed another volume, such as that of a sound that still plays.
            if (isInView && isOfPhone(activeStream) && activeStream != stream.value.value) {
                takeKeys()
            }
        }

        override fun onShowRequested(
            reason: Int,
            keyguardLocked: Boolean,
            lockTaskModeState: Int,
        ) = Unit

        override fun onDismissRequested(reason: Int) = Unit

        override fun onLayoutDirectionChanged(layoutDirection: Int) = Unit

        override fun onConfigurationChanged() = Unit

        override fun onShowVibrateHint() = Unit

        override fun onShowSilentHint() = Unit

        override fun onScreenOff() = Unit

        override fun onShowSafetyWarning(flags: Int) = Unit

        override fun onAccessibilityModeChanged(showA11yStream: Boolean?) = Unit

        override fun onCaptionComponentStateChanged(
            isComponentEnabled: Boolean?,
            fromTooltip: Boolean?,
        ) = Unit

        override fun onCaptionEnabledStateChanged(
            isEnabled: Boolean?,
            checkBeforeSwitch: Boolean?,
        ) = Unit

        override fun onShowCsdWarning(csdWarning: Int, durationMs: Int) = Unit

        override fun onVolumeChangedFromKey() = Unit
    }

    private companion object {
        val MEDIA = AudioStream(AudioManager.STREAM_MUSIC)
        val CALL = AudioStream(AudioManager.STREAM_VOICE_CALL)
    }
}
