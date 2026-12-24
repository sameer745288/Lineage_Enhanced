/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.volume

/** Stored per user in Settings.Secure, with the values of the brightness slider of LineageOS. */
data class VolumeSliderOptions(private val show: Int, private val position: Int) {

    /** Whether the slider belongs above or below the tiles, there in the small or expanded view. */
    fun isAt(top: Boolean, expanded: Boolean): Boolean =
        top == (position != POSITION_BOTTOM) &&
            (show == SHOW_ALWAYS || (expanded && show == SHOW_EXPANDED))

    companion object {
        const val SHOW = "enhanced_volume_slider"
        const val SHOW_NEVER = 0
        const val SHOW_EXPANDED = 1
        const val SHOW_ALWAYS = 2

        const val POSITION = "enhanced_volume_slider_position"
        const val POSITION_TOP = 0
        const val POSITION_BOTTOM = 1

        val DEFAULTS = mapOf(SHOW to SHOW_EXPANDED, POSITION to POSITION_TOP)
    }
}
