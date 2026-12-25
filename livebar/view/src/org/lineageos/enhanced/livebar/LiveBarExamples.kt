/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.livebar

import android.content.Context
import android.graphics.drawable.Drawable
import android.provider.Telephony
import android.telecom.TelecomManager

/**
 * Notifications for the previews, which never show the real ones. They come from the apps for
 * messages and calls. Loading them takes a moment.
 */
class ExampleNotifications(context: Context) {

    private class App(val name: String, val symbol: Drawable, val icon: Drawable)

    private val apps =
        listOf(
                Telephony.Sms.getDefaultSmsPackage(context) to R.drawable.livebar_message,
                context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage to
                    R.drawable.livebar_call,
            )
            .mapNotNull { (name, symbol) ->
                try {
                    val packages = context.packageManager
                    val app = packages.getApplicationInfo(name ?: return@mapNotNull null, 0)
                    App(
                        app.loadLabel(packages).toString(),
                        context.getDrawable(symbol)!!,
                        app.loadIcon(packages),
                    )
                } catch (e: Exception) {
                    // Without this app.
                    null
                }
            }

    /** Null on a device without these apps. */
    fun card(withAppIcons: Boolean): NotificationsCard? {
        if (apps.isEmpty()) return null
        return NotificationsCard(
            count = apps.size,
            icons = apps.map { it.symbol },
            appNames = apps.map { it.name },
            clearable = true,
            appIcons = if (withAppIcons) apps.map { it.icon } else emptyList(),
        )
    }
}
