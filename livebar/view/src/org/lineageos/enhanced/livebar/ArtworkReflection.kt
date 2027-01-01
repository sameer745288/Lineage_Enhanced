/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.livebar

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.ColorMatrix
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The colors of a cover behind its card, like its reflection in still water: upside down, soft and
 * only as bright as white text on it allows. It comes out of the black around the camera.
 */
@Composable
internal fun ArtworkReflection(artwork: ImageBitmap?, modifier: Modifier) {
    var reflection by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(artwork) {
        reflection =
            artwork?.let { withContext(Dispatchers.Default) { reflect(it.asAndroidBitmap()) } }
    }
    Crossfade(reflection, modifier, tween(FADE_MS), label = "reflection") { shown ->
        if (shown == null) return@Crossfade
        Image(
            shown,
            contentDescription = null,
            Modifier.fillMaxSize().drawWithContent {
                drawContent()
                drawRect(
                    Brush.verticalGradient(
                        0f to Color.Black,
                        1f to Color.Transparent,
                        endY = CameraShade.toPx(),
                    )
                )
            },
            contentScale = ContentScale.FillBounds,
        )
    }
}

/** So small and soft that it stays smooth when it is drawn large, without a blur in every frame. */
private fun reflect(cover: Bitmap): ImageBitmap {
    val readable =
        if (cover.config == Bitmap.Config.HARDWARE) cover.copy(Bitmap.Config.ARGB_8888, false)
        else cover
    // In two steps, or most of the cover would not count.
    val half = Bitmap.createScaledBitmap(readable, SIZE * 4, SIZE * 4, true)
    val small = Bitmap.createScaledBitmap(half, SIZE, SIZE, true)
    var pixels = IntArray(SIZE * SIZE)
    small.getPixels(pixels, 0, SIZE, 0, 0, SIZE, SIZE)
    repeat(3) { pixels = pixels.softened() }

    val saturation = ColorMatrix().apply { setSaturation(SATURATION) }.array
    for (i in pixels.indices) pixels[i] = pixels[i].through(saturation)
    val bright = pixels.map { AndroidColor.luminance(it) }.sorted()[pixels.size * 9 / 10]
    // Luminance grows with about the power of 2.2 of the values.
    val gain = (LUMINANCE / bright.coerceAtLeast(0.001f)).pow(1 / 2.2f).coerceAtMost(MAX_GAIN)

    val upsideDown =
        IntArray(pixels.size) { i ->
            pixels[(SIZE - 1 - i / SIZE) * SIZE + i % SIZE].brightened(gain)
        }
    return Bitmap.createBitmap(upsideDown, SIZE, SIZE, Bitmap.Config.ARGB_8888).asImageBitmap()
}

/** Every pixel becomes the average of those around it. */
private fun IntArray.softened(): IntArray {
    val from = this
    return IntArray(size) { i ->
        val x = i % SIZE
        val y = i / SIZE
        var red = 0
        var green = 0
        var blue = 0
        for (dy in -REACH..REACH) {
            for (dx in -REACH..REACH) {
                val near =
                    from[(y + dy).coerceIn(0, SIZE - 1) * SIZE + (x + dx).coerceIn(0, SIZE - 1)]
                red += AndroidColor.red(near)
                green += AndroidColor.green(near)
                blue += AndroidColor.blue(near)
            }
        }
        val count = (REACH * 2 + 1) * (REACH * 2 + 1)
        AndroidColor.rgb(red / count, green / count, blue / count)
    }
}

private fun Int.through(matrix: FloatArray): Int {
    val red = AndroidColor.red(this)
    val green = AndroidColor.green(this)
    val blue = AndroidColor.blue(this)
    fun row(start: Int) =
        (matrix[start] * red + matrix[start + 1] * green + matrix[start + 2] * blue)
            .roundToInt()
            .coerceIn(0, 255)
    return AndroidColor.rgb(row(0), row(5), row(10))
}

private fun Int.brightened(gain: Float): Int {
    fun scale(value: Int) = (value * gain).roundToInt().coerceIn(0, 255)
    return AndroidColor.rgb(
        scale(AndroidColor.red(this)),
        scale(AndroidColor.green(this)),
        scale(AndroidColor.blue(this)),
    )
}

private const val SIZE = 32
private const val REACH = 3
private const val SATURATION = 1.45f
/** White text on it has a contrast of 5 to 1. */
private const val LUMINANCE = 0.16f
/** Dark covers get a little more light. */
private const val MAX_GAIN = 1.6f
private const val FADE_MS = 400
/** Down to the lower edge of the pill it was. */
private val CameraShade = 56.dp
