/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.livebar.settings

import android.app.WallpaperManager
import android.content.Context
import android.view.View
import kotlin.concurrent.thread
import org.lineageos.enhanced.livebar.LiveIslandCloseUp
import org.lineageos.enhanced.livebar.LiveIslandExamples
import org.lineageos.enhanced.livebar.LiveIslandOptions

/** Shows above the switches what they do. */
class LiveIslandSettingsPreview(private val context: Context) {

    private val closeUp = LiveIslandCloseUp(context)
    private val examples = LiveIslandExamples(context)

    val view: View
        get() = closeUp

    init {
        update()
    }

    /** Also after the user came back, maybe with another one. */
    fun loadWallpaper() {
        thread(name = "LiveIslandPreview") {
            val wallpaper =
                PreviewBox.loadWallpaper(
                    context,
                    listOf(WallpaperManager.FLAG_SYSTEM),
                    LiveIslandCloseUp.SHOWN_WIDTH_DP,
                    CAMERA_POSITION,
                )
            context.mainExecutor.execute { closeUp.wallpaper = wallpaper }
        }
    }

    /** Follows the options. [changed] is the key of the switch that the user has just used. */
    fun update(changed: String? = null) {
        val options = LiveIslandOptions.read(context.contentResolver)
        closeUp.show(
            examples.all(options),
            turnTo = changed?.takeIf { options.enabled }?.let { examples.forSwitch(it, options) }?.key,
        )
    }

    private companion object {
        /** Not the edge itself, or the wallpaper ends in the middle of the box. */
        const val CAMERA_POSITION = 0.12f
    }
}
