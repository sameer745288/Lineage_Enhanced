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
    val aod: Boolean,
) {
    companion object {
        const val ENABLED = "enhanced_live_bar"
        const val MUSIC = "enhanced_live_bar_music"
        const val LIVE = "enhanced_live_bar_live"
        /** Off keeps the notification list of Android. */
        const val NOTIFICATIONS = "enhanced_live_bar_notifications"
        const val CHARGING = "enhanced_live_bar_charging"
        /** The notifications on the always-on display. */
        const val AOD = "enhanced_live_bar_aod"
        val KEYS = listOf(ENABLED, MUSIC, LIVE, NOTIFICATIONS, CHARGING, AOD)

        /** [values] in the order of [KEYS]. */
        fun of(values: List<Boolean>) =
            LiveBarOptions(
                enabled = values[0],
                music = values[1],
                live = values[2],
                notifications = values[3],
                charging = values[4],
                aod = values[5],
            )

        fun read(resolver: ContentResolver, userId: Int) =
            of(KEYS.map { Settings.Secure.getIntForUser(resolver, it, 1, userId) != 0 })
    }
}
