/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.livebar

import android.graphics.drawable.Icon
import android.view.View
import android.view.ViewGroup
import androidx.core.view.children
import com.android.internal.R as InternalR
import com.android.internal.widget.NotificationRowIconView
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.statusbar.notification.row.ExpandableNotificationRow
import javax.inject.Inject

/**
 * The icons of the notifications in the open list. Android shows the icon of the app, and only
 * without one the symbol that the notification brings for the status bar. The bar can show the
 * symbols of all. The shade has the same rows, so they change whenever the list comes to the bar or
 * leaves it.
 */
@SysUISingleton
class LiveBarIcons @Inject constructor() {
    /** Notifications also ask for it in the background, while they are made. */
    @Volatile
    var showsSymbols = false
        private set

    fun show(list: ViewGroup, symbols: Boolean) {
        if (symbols == showsSymbols) return
        showsSymbols = symbols
        list.update(null)
    }

    private fun View.update(symbol: Icon?) {
        when (this) {
            is NotificationRowIconView -> if (id == InternalR.id.icon) reload(symbol)
            is ExpandableNotificationRow -> {
                val own = entryAdapter?.sbn?.notification?.smallIcon
                children.forEach { it.update(own) }
            }
            is ViewGroup -> children.forEach { it.update(symbol) }
        }
    }

    private fun NotificationRowIconView.reload(symbol: Icon?) {
        if (symbol == null) return
        // Asks again which one to show, but only sets the icon of an app.
        setIconTypeOverride(NotificationRowIconView.ICON_TYPE_INVALID)
        if (showsSymbols) setImageIcon(symbol)
    }
}
