/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.livebar

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.delay

/** The pill fills like a glass up to the battery level when a charger is connected. */
@Stable
internal class ChargeFill {
    var isPlaying by mutableStateOf(false)
        private set

    /** Of the battery level. */
    private val filled = Animatable(0f)
    private val shown = Animatable(0f)

    // In wavelengths. Read only while drawing, so that the wave does not recompose anything.
    private var phase by mutableFloatStateOf(0f)

    private val path = Path()

    /** The bolt swells once while the pill fills. */
    val boltScale
        get() = if (isPlaying) 1f + 0.18f * sin(PI.toFloat() * filled.value) else 1f

    /** Runs [before] with the empty pill, then fills it. Returns when nothing of it is left. */
    suspend fun play(before: suspend () -> Unit) {
        try {
            filled.snapTo(0f)
            shown.snapTo(1f)
            isPlaying = true
            before()
            filled.animateTo(1f, tween(FILL_MS, easing = Emphasized))
            delay(STAY_MS)
            shown.animateTo(0f, tween(FADE_MS))
        } finally {
            isPlaying = false
        }
    }

    @Composable
    fun Waves() {
        LaunchedEffect(isPlaying) {
            // Stands still with animations turned off.
            if (!isPlaying || coroutineContext[MotionDurationScale]?.scaleFactor == 0f) {
                return@LaunchedEffect
            }
            var last = withFrameNanos { it }
            while (true) {
                withFrameNanos {
                    phase = (phase + (it - last) / 1e9f * WAVES_PER_SECOND) % 1f
                    last = it
                }
            }
        }
    }

    /** Draws it behind the content of the pill, which has to clip it to its shape. */
    fun behind(level: Int, color: Color) =
        Modifier.drawBehind {
            if (!isPlaying) return@drawBehind
            val height = 4.dp.toPx()
            // Empty and full have no wave.
            val reach = size.width * (level / 100f).coerceIn(0f, 1f) + height
            val right = -height + (reach + height) * filled.value
            for ((offset, alpha) in Layers) {
                path.rewind()
                path.moveTo(0f, 0f)
                for (step in 0..STEPS) {
                    val part = step / STEPS.toFloat()
                    val wave = sin(2 * PI.toFloat() * (part * WAVES + phase + offset))
                    path.lineTo((right + height * wave).coerceAtLeast(0f), size.height * part)
                }
                path.lineTo(0f, size.height)
                path.close()
                drawPath(path, color, alpha = alpha * shown.value)
            }
        }

    private companion object {
        const val FILL_MS = 1400
        const val STAY_MS = 2200L
        const val FADE_MS = 500
        const val WAVES = 0.8f
        const val WAVES_PER_SECOND = 0.7f
        const val STEPS = 24
        /** Two waves, half a wavelength apart, and how strong they are. */
        val Layers = listOf(0.5f to 0.22f, 0f to 0.32f)
        val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    }
}
