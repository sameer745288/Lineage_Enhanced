/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.livebar

/** What the island shows. Stored per user in the secure settings, everything on by default. */
data class LiveIslandOptions(
    val enabled: Boolean,
    val music: Boolean,
    val live: Boolean,
    val charging: Boolean,
    val torch: Boolean,
    val hotspot: Boolean,
    val recording: Boolean,
) {
    companion object {
        const val ENABLED = "enhanced_live_island"
        const val MUSIC = "enhanced_live_island_music"
        const val LIVE = "enhanced_live_island_live"
        const val CHARGING = "enhanced_live_island_charging"
        const val TORCH = "enhanced_live_island_torch"
        const val HOTSPOT = "enhanced_live_island_hotspot"
        /** Screen recording and casting. */
        const val RECORDING = "enhanced_live_island_recording"
        val KEYS = listOf(ENABLED, MUSIC, LIVE, CHARGING, TORCH, HOTSPOT, RECORDING)

        /** [values] in the order of [KEYS]. */
        fun of(values: List<Boolean>) =
            LiveIslandOptions(
                enabled = values[0],
                music = values[1],
                live = values[2],
                charging = values[3],
                torch = values[4],
                hotspot = values[5],
                recording = values[6],
            )
    }
}
