/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.livebar

import android.content.ContentResolver
import android.provider.Settings

/** Stored per user in Settings.Secure. Everything is on until the user turns it off. */
data class LiveBarOptions(
    val enabled: Boolean,
    val music: Boolean,
    val live: Boolean,
    val notifications: Boolean,
    val charging: Boolean,
    val torch: Boolean,
    val alarm: Boolean,
    val hotspot: Boolean,
    val modes: Boolean,
    val recording: Boolean,
    val aod: Boolean,
    val appIcons: Boolean,
) {
    companion object {
        const val ENABLED = "enhanced_live_bar"
        const val MUSIC = "enhanced_live_bar_music"
        const val LIVE = "enhanced_live_bar_live"
        /** Off keeps the notification list of Android. */
        const val NOTIFICATIONS = "enhanced_live_bar_notifications"
        const val CHARGING = "enhanced_live_bar_charging"
        const val TORCH = "enhanced_live_bar_torch"
        const val ALARM = "enhanced_live_bar_alarm"
        const val HOTSPOT = "enhanced_live_bar_hotspot"
        const val MODES = "enhanced_live_bar_modes"
        /** Screen recording and casting. */
        const val RECORDING = "enhanced_live_bar_recording"
        /** The notifications on the always-on display. */
        const val AOD = "enhanced_live_bar_aod"
        /** Of the notifications in the pill and the open list. Off shows their symbols. */
        const val APP_ICONS = "enhanced_live_bar_app_icons"
        val KEYS =
            listOf(
                ENABLED,
                MUSIC,
                LIVE,
                NOTIFICATIONS,
                CHARGING,
                TORCH,
                ALARM,
                HOTSPOT,
                MODES,
                RECORDING,
                AOD,
                APP_ICONS,
            )

        /** [values] in the order of [KEYS]. */
        fun of(values: List<Boolean>) =
            LiveBarOptions(
                enabled = values[0],
                music = values[1],
                live = values[2],
                notifications = values[3],
                charging = values[4],
                torch = values[5],
                alarm = values[6],
                hotspot = values[7],
                modes = values[8],
                recording = values[9],
                aod = values[10],
                appIcons = values[11],
            )

        fun read(resolver: ContentResolver, userId: Int) =
            of(KEYS.map { Settings.Secure.getIntForUser(resolver, it, 1, userId) != 0 })
    }
}
