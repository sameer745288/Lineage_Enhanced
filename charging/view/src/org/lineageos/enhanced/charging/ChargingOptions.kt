/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.charging

import android.content.ContentResolver
import android.content.Context
import android.provider.Settings

/** The user's choices. The settings page writes them and SystemUI reads them for each charge. */
data class ChargingOptions(val enabled: Boolean, val dynamicColor: Boolean, val seconds: Int) {

    fun ringColor(context: Context): Int =
        if (dynamicColor) context.getColor(android.R.color.system_accent1_200)
        else SamChargingView.MINT

    companion object {
        const val ENABLED = "enhanced_charging_animation"
        const val DYNAMIC_COLOR = "enhanced_charging_animation_dynamic_color"
        const val SECONDS = "enhanced_charging_animation_seconds"

        fun read(resolver: ContentResolver, userId: Int) =
            ChargingOptions(
                enabled = Settings.Secure.getIntForUser(resolver, ENABLED, 1, userId) == 1,
                dynamicColor =
                    Settings.Secure.getIntForUser(resolver, DYNAMIC_COLOR, 0, userId) == 1,
                seconds =
                    Settings.Secure.getIntForUser(
                            resolver,
                            SECONDS,
                            ChargingTimeline.MIN_SECONDS,
                            userId,
                        )
                        .coerceIn(ChargingTimeline.MIN_SECONDS, ChargingTimeline.MAX_SECONDS),
            )
    }
}
