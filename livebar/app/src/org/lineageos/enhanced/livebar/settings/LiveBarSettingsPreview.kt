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
import android.view.WindowManager
import com.android.internal.R as InternalR
import kotlin.concurrent.thread
import kotlin.math.roundToInt
import org.lineageos.enhanced.livebar.LiveBarCloseUp
import org.lineageos.enhanced.livebar.LiveBarOptions

/** Shows above the switches what they do. */
class LiveBarSettingsPreview(private val context: Context) {

    private val closeUp = LiveBarCloseUp(context)
    private var cards: LiveBarExampleCards? = null

    val view: View
        get() = closeUp

    init {
        thread(name = "LiveBarPreview") {
            val cards = LiveBarExampleCards(context)
            context.mainExecutor.execute {
                this.cards = cards
                update()
            }
            val wallpaper = loadWallpaper()
            context.mainExecutor.execute { closeUp.wallpaper = wallpaper }
        }
    }

    /** Follows the options. [changed] is the key of the switch that the user has just used. */
    fun update(changed: String? = null) {
        val cards = cards ?: return
        val options = LiveBarOptions.read(context.contentResolver, context.userId)
        closeUp.show(
            cards.all(options),
            turnTo = changed?.let { cards.forSwitch(it, options) }?.key,
        )
        if (changed == LiveBarOptions.AOD) {
            cards.notifications(options)?.let { closeUp.showAlwaysOnDisplay(it, options.aod) }
        }
    }

    fun setBlurs(blurs: Boolean) {
        if (blurs) {
            closeUp.setGlass(
                context.getColor(InternalR.color.customColorSurfaceEffect1),
                context.getColor(InternalR.color.customColorSurfaceEffect3),
            )
        } else {
            closeUp.removeGlass()
        }
    }

    /** The part of the lock screen around the bar, as large as the preview shows it. */
    private fun loadWallpaper(): Bitmap? =
        try {
            findWallpaper()?.let { wallpaper ->
                val windows = context.getSystemService(WindowManager::class.java)!!
                val screen = windows.maximumWindowMetrics.bounds
                val density = context.resources.displayMetrics.density
                val width = minOf(screen.width(), screen.height())
                val height = maxOf(screen.width(), screen.height())
                val zoom = width / (LiveBarCloseUp.SHOWN_WIDTH_DP * density)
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
                    translate(0f, height * (0.5f - BAR_POSITION))
                    wallpaper.setBounds(-halfWidth, -halfHeight, halfWidth, halfHeight)
                    wallpaper.draw(this)
                }
                bitmap
            }
        } catch (e: Exception) {
            // The colors of the theme will do.
            null
        }

    /** The one of the lock screen, which often is that of the home screen. */
    private fun findWallpaper(): Drawable? {
        val manager = WallpaperManager.getInstance(context)
        for (which in listOf(WallpaperManager.FLAG_LOCK, WallpaperManager.FLAG_SYSTEM)) {
            manager.getWallpaperInfo(which)?.let { live ->
                return live.loadThumbnail(context.packageManager)
            }
            if (manager.getWallpaperId(which) > 0) manager.getDrawable(which)?.let { return it }
        }
        return manager.builtInDrawable
    }

    companion object {
        const val HEIGHT_DP = 200f
        /** Where the bar is on the height of the lock screen. */
        private const val BAR_POSITION = 0.82f
    }
}
