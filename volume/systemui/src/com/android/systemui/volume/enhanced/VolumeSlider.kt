/*
 * SPDX-FileCopyrightText: 2024 The Android Open Source Project
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.volume.enhanced

import android.media.AudioManager
import android.view.MotionEvent
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.compose.modifiers.sliderPercentage
import com.android.systemui.brightness.ui.compose.BrightnessSliderDimensions
import com.android.systemui.common.shared.colors.SystemUISliderColors
import com.android.systemui.compose.modifiers.sysuiResTag
import com.android.systemui.haptics.slider.SeekableSliderTrackerConfig
import com.android.systemui.haptics.slider.SliderHapticFeedbackConfig
import com.android.systemui.lifecycle.rememberViewModel
import com.android.systemui.qs.ui.compose.borderOnFocus
import com.android.systemui.res.R
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** The brightness slider of Android, with its colors, sizes, motion and haptics, for the volume. */
@OptIn(
    ExperimentalComposeUiApi::class,
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
)
@Composable
internal fun VolumeSlider(
    controller: EnhancedVolumeController,
    isShown: () -> Boolean,
) {
    val volume by controller.volume.collectAsStateWithLifecycle()
    val stream = volume ?: return
    val isCall = stream.audioStream.value == AudioManager.STREAM_VOICE_CALL
    if (stream.maxVolume <= stream.minVolume) return
    val range = stream.minVolume.toFloat()..stream.maxVolume.toFloat()
    val level = stream.volume

    // Follows the finger exactly, although there are only a few steps.
    var dragged by remember(stream.audioStream) { mutableStateOf<Float?>(null) }
    var isDragging by remember(stream.audioStream) { mutableStateOf(false) }
    LaunchedEffect(isDragging, level) {
        if (!isDragging && dragged != null) {
            // Until Android reports the new volume.
            delay(SETTLE_MS)
            dragged = null
        }
    }
    val value = dragged ?: level.toFloat()
    val animatedValue by animateFloatAsState(value, label = "volume")

    ReportInView(controller, isShown) { onPlaced ->
        val interactionSource = remember { MutableInteractionSource() }
        val haptics =
            rememberViewModel("EnhancedVolumeSlider", range) {
                controller.hapticsFactory.create(
                    interactionSource,
                    range,
                    Orientation.Horizontal,
                    SliderHapticFeedbackConfig(maxVelocityToScale = 1f),
                    SeekableSliderTrackerConfig(),
                )
            }
        val colors = SystemUISliderColors.Defaults
        val size = BrightnessSliderDimensions.Default
        val description =
            stringResource(if (isCall) R.string.stream_voice_call else R.string.stream_music)
        Slider(
            value = animatedValue,
            valueRange = range,
            colors = colors,
            interactionSource = interactionSource,
            onValueChange = {
                val before = (dragged ?: level.toFloat()).roundToInt()
                isDragging = true
                haptics.onValueChange(it)
                dragged = it
                if (it.roundToInt() != before) {
                    controller.setLevel(stream.audioStream, it.roundToInt())
                }
            },
            onValueChangeFinished = {
                haptics.onValueChangeEnded()
                dragged = dragged?.roundToInt()?.toFloat()
                isDragging = false
            },
            thumb = {
                SliderDefaults.Thumb(
                    interactionSource = interactionSource,
                    thumbSize = DpSize(size.thumbWidth, size.thumbHeight),
                    colors = colors,
                )
            },
            track = { state ->
                SliderDefaults.Track(
                    sliderState = state,
                    modifier =
                        Modifier.height(size.trackHeight)
                            .volumeIcon(
                                state,
                                when {
                                    isCall -> R.drawable.ic_call
                                    value.roundToInt() <= stream.minVolume ->
                                        R.drawable.ic_music_note_off
                                    else -> R.drawable.ic_music_note
                                },
                            ),
                    trackCornerSize = TrackCorner,
                    trackInsideCornerSize = 2.dp,
                    drawStopIndicator = null,
                    thumbTrackGapSize = ThumbGap,
                    colors = colors,
                )
            },
            modifier =
                onPlaced
                    .padding(vertical = size.verticalPadding)
                    .fillMaxWidth()
                    .sysuiResTag("volume_slider")
                    .borderOnFocus(
                        color = MaterialTheme.colorScheme.secondary,
                        cornerSize = CornerSize(TrackCorner),
                    )
                    .pointerInteropFilter {
                        if (
                            it.actionMasked == MotionEvent.ACTION_UP ||
                                it.actionMasked == MotionEvent.ACTION_CANCEL
                        ) {
                            controller.onTouchEnd()
                        }
                        false
                    }
                    .semantics(mergeDescendants = true) { contentDescription = description }
                    .sliderPercentage {
                        (value - range.start) / (range.endInclusive - range.start)
                    },
        )
    }
}

/** Tells [controller] whether at least half of [content] can be seen. */
@Composable
private fun ReportInView(
    controller: EnhancedVolumeController,
    isShown: () -> Boolean,
    content: @Composable (Modifier) -> Unit,
) {
    val slider = remember { Any() }
    val currentIsShown by rememberUpdatedState(isShown)
    var isOnScreen by remember { mutableStateOf(false) }
    var middle by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(controller) {
        snapshotFlow {
                isOnScreen && middle <= EnhancedVolume.notificationsTop && currentIsShown()
            }
            .collect { controller.setInView(slider, it) }
    }
    DisposableEffect(controller) { onDispose { controller.setInView(slider, false) } }
    content(
        Modifier.onGloballyPositioned {
            // Without what is scrolled away.
            isOnScreen = it.size.height > 0 && it.boundsInWindow().height * 2 >= it.size.height
            middle = it.positionInRoot().y + it.size.height / 2f
        }
    )
}

/** At the end of the track, or at the end of its filled part once that is in the way. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Modifier.volumeIcon(state: SliderState, @DrawableRes image: Int): Modifier {
    val painter = painterResource(image)
    val colors = SystemUISliderColors.Defaults
    var isOnFilledPart by remember { mutableStateOf(false) }
    val filledAlpha by iconAlpha(isOnFilledPart)
    val emptyAlpha by iconAlpha(!isOnFilledPart)
    val iconSize = BrightnessSliderDimensions.Default.iconSize
    return drawWithContent {
        drawContent()
        val icon = iconSize.toSize()
        val padding = IconPadding.toPx()
        val gap = ThumbGap.toPx()
        val filledEnd = size.width * state.coercedValueAsFraction - gap
        val fitsEmptyPart = icon.width < size.width - (filledEnd + gap * 2) - padding * 2
        isOnFilledPart = !fitsEmptyPart
        val end = if (fitsEmptyPart) size.width else filledEnd
        val color = if (fitsEmptyPart) colors.inactiveTickColor else colors.activeTickColor
        val alpha = if (fitsEmptyPart) emptyAlpha else filledAlpha
        val isRtl = layoutDirection == LayoutDirection.Rtl
        // The track is mirrored for these languages, a note is not.
        val left = if (isRtl) size.width - end + padding else end - padding - icon.width
        translate(left, (size.height - icon.height) / 2) {
            with(painter) { draw(icon, alpha = alpha, colorFilter = ColorFilter.tint(color)) }
        }
    }
}

@Composable
private fun iconAlpha(isShown: Boolean) =
    animateFloatAsState(
        if (isShown) 1f else 0f,
        if (isShown) tween(durationMillis = 100, delayMillis = 33) else tween(durationMillis = 50),
        label = "icon",
    )

private const val SETTLE_MS = 300L

// Private in BrightnessSlider.kt.
private val TrackCorner = 12.dp
private val IconPadding = 6.dp
private val ThumbGap = 6.dp
