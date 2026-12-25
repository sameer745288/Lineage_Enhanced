/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.livebar.settings

import android.app.WallpaperManager
import android.content.Context
import android.view.View
import com.android.internal.R as InternalR
import kotlin.concurrent.thread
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
        }
    }

    /** Also after the user came back, maybe with another one. */
    fun loadWallpaper() {
        thread(name = "LiveBarWallpaper") {
            val wallpaper =
                PreviewBox.loadWallpaper(
                    context,
                    listOf(WallpaperManager.FLAG_LOCK, WallpaperManager.FLAG_SYSTEM),
                    LiveBarCloseUp.SHOWN_WIDTH_DP,
                    BAR_POSITION,
                )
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

    private companion object {
        /** Where the bar is on the height of the lock screen. */
        const val BAR_POSITION = 0.82f
    }
}
