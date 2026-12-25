/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.livebar

import android.content.ContentResolver
import android.provider.Settings

data class LiveIslandOptions(
    val enabled: Boolean,
    val music: Boolean,
    val calls: Boolean,
    /** All live notifications but calls. */
    val live: Boolean,
    val charging: Boolean,
    val torch: Boolean,
    val hotspot: Boolean,
    val recording: Boolean,
) {
    companion object {
        const val ENABLED = "enhanced_live_island"
        const val MUSIC = "enhanced_live_island_music"
        const val CALLS = "enhanced_live_island_calls"
        const val LIVE = "enhanced_live_island_live"
        const val CHARGING = "enhanced_live_island_charging"
        const val TORCH = "enhanced_live_island_torch"
        const val HOTSPOT = "enhanced_live_island_hotspot"
        /** Screen recording and casting. */
        const val RECORDING = "enhanced_live_island_recording"
        val KEYS = listOf(ENABLED, MUSIC, CALLS, LIVE, CHARGING, TORCH, HOTSPOT, RECORDING)

        /** [values] in the order of [KEYS]. */
        fun of(values: List<Boolean>) =
            LiveIslandOptions(
                enabled = values[0],
                music = values[1],
                calls = values[2],
                live = values[3],
                charging = values[4],
                torch = values[5],
                hotspot = values[6],
                recording = values[7],
            )

        fun read(resolver: ContentResolver) =
            of(KEYS.map { Settings.Secure.getInt(resolver, it, 1) != 0 })
    }
}
