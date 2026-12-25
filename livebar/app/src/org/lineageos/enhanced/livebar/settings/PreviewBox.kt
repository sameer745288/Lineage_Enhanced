/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.livebar.settings

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowManager
import android.widget.LinearLayout
import kotlin.math.roundToInt

/** The box above the switches of a page, which has the same size on all of them. */
object PreviewBox {
    private const val HEIGHT_DP = 200f
    private const val MARGIN_DP = 16f
    private const val MIN_SCREEN_HEIGHT_DP = 480

    /** Not where the switches need all of the height. */
    fun hasRoom(context: Context) =
        context.resources.configuration.screenHeightDp >= MIN_SCREEN_HEIGHT_DP

    /** Keeps the [preview] above the [list] while that scrolls. */
    fun above(list: View, preview: View): View {
        val context = list.context
        fun dp(value: Float) = (value * context.resources.displayMetrics.density).roundToInt()
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(
                preview,
                LinearLayout.LayoutParams(MATCH_PARENT, dp(HEIGHT_DP)).apply {
                    setMargins(dp(MARGIN_DP), dp(MARGIN_DP / 2), dp(MARGIN_DP), dp(MARGIN_DP / 2))
                },
            )
            addView(list, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        }
    }

    /**
     * The first wallpaper of [screens], as large as the box shows it: [shownWidth] dp of the width
     * of the screen, around [position] on its height. Null if there is none to load.
     */
    fun loadWallpaper(
        context: Context,
        screens: List<Int>,
        shownWidth: Float,
        position: Float,
    ): Bitmap? =
        try {
            findWallpaper(context, screens)?.let { wallpaper ->
                val windows = context.getSystemService(WindowManager::class.java)!!
                val screen = windows.maximumWindowMetrics.bounds
                val density = context.resources.displayMetrics.density
                val width = minOf(screen.width(), screen.height())
                val height = maxOf(screen.width(), screen.height())
                val zoom = width / (shownWidth * density)
                val bitmap =
                    Bitmap.createBitmap(
                        width,
                        (HEIGHT_DP * density).roundToInt(),
                        Bitmap.Config.ARGB_8888,
                    )
                val fill =
                    maxOf(
                        width.toFloat() / wallpaper.intrinsicWidth.coerceAtLeast(1),
                        height.toFloat() / wallpaper.intrinsicHeight.coerceAtLeast(1),
                    )
                val halfWidth = (wallpaper.intrinsicWidth * fill / 2).roundToInt()
                val halfHeight = (wallpaper.intrinsicHeight * fill / 2).roundToInt()
                Canvas(bitmap).apply {
                    translate(bitmap.width / 2f, bitmap.height / 2f)
                    scale(zoom, zoom)
                    translate(0f, height * (0.5f - position))
                    wallpaper.setBounds(-halfWidth, -halfHeight, halfWidth, halfHeight)
                    wallpaper.draw(this)
                }
                bitmap
            }
        } catch (e: Exception) {
            // The colors of the theme will do.
            null
        }

    /** The lock screen often has that of the home screen. */
    private fun findWallpaper(context: Context, screens: List<Int>): Drawable? {
        val manager = WallpaperManager.getInstance(context)
        for (which in screens) {
            manager.getWallpaperInfo(which)?.let { live ->
                return live.loadThumbnail(context.packageManager)
            }
            if (manager.getWallpaperId(which) > 0) manager.getDrawable(which)?.let { return it }
        }
        return manager.builtInDrawable
    }
}
