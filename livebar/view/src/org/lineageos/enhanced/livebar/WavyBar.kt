/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.livebar

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp

/**
 * The song position as in the media player of Android: the played part is a wave that moves while
 * [moving] and flattens otherwise. The sizes are those of SystemUI (qs_media_seekbar_progress_*).
 */
@Composable
internal fun WavyBar(fraction: () -> Float, moving: Boolean, color: Color, modifier: Modifier) {
    val height by
        animateFloatAsState(
            if (moving) 1f else 0f,
            if (moving) tween(800, delayMillis = 60, easing = WaveIn) else tween(550, easing = WaveOut),
            label = "wave",
        )
    // In wavelengths. Read only while drawing, so that a moving wave does not recompose anything.
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(moving) {
        if (!moving) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos {
                phase = (phase + (it - last) / 1e9f * WAVES_PER_SECOND) % 1f
                last = it
            }
        }
    }
    val path = remember { Path() }

    Spacer(
        modifier.drawBehind {
            val stroke = Stroke(2.dp.toPx(), cap = StrokeCap.Round)
            val wavelength = Wavelength.toPx()
            val amplitude = 1.5.dp.toPx() * height
            val progress = fraction().coerceIn(0f, 1f)
            val played = size.width * progress
            val fadeCenter = size.width * waveEnd(progress)
            val fade = wavelength * FADE_WAVES

            path.rewind()
            var x = -phase * wavelength - wavelength / 2
            var sign = 1f
            fun crest() = sign * amplitude * ((fadeCenter + fade / 2 - x) / fade).coerceIn(0f, 1f)
            var y = crest()
            path.moveTo(x, y)
            while (x < size.width) {
                val middle = x + wavelength / 4
                x += wavelength / 2
                sign = -sign
                val next = crest()
                path.cubicTo(middle, y, middle, next, x, next)
                y = next
            }

            val reach = 1.5.dp.toPx() + stroke.width
            translate(top = size.height / 2) {
                clipRect(0f, -reach, played, reach) { drawPath(path, color, style = stroke) }
                clipRect(played, -reach, size.width, reach) {
                    drawPath(path, color.copy(alpha = color.alpha * REST_ALPHA), style = stroke)
                }
                val handle = Size(4.dp.toPx(), 16.dp.toPx())
                val left = (played - handle.width / 2).coerceIn(0f, size.width - handle.width)
                drawRoundRect(
                    color,
                    Offset(left, -handle.height / 2),
                    handle,
                    CornerRadius(handle.width / 2),
                )
            }
        }
    )
}

/**
 * Where the wave has faded out, as a part of the width. Early in a song it reaches past the
 * position, so that there is a wave from the start.
 */
internal fun waveEnd(progress: Float) =
    if (progress > WAVE_MATCHES) progress
    else WAVE_AT_START + (WAVE_MATCHES - WAVE_AT_START) * (progress / WAVE_MATCHES)

private val Wavelength = 20.dp
/** 8dp per second. */
private const val WAVES_PER_SECOND = 8f / 20f
private const val FADE_WAVES = 1.5f
private const val WAVE_AT_START = 0.2f
private const val WAVE_MATCHES = 0.6f
private const val REST_ALPHA = 0.3f
private val WaveIn = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
private val WaveOut = CubicBezierEasing(0f, 0f, 0f, 1f)
