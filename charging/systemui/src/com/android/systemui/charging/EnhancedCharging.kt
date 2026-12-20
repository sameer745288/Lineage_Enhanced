/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.charging

/**
 * Lets another effect replace the stock ones for a wired connection. Without a host, or when it
 * declines, the stock effects play.
 */
object EnhancedCharging {

    interface Host {
        /** Whether [onWiredConnected] would take over right now. Changes nothing. */
        fun handlesWiredConnection(): Boolean

        /** Returns false to leave it to the stock effect. [fallback] plays that one later on. */
        fun onWiredConnected(level: Int, fallback: Runnable): Boolean
    }

    /** Main thread only. */
    var host: Host? = null

    fun handlesWiredConnection(): Boolean = host?.handlesWiredConnection() == true

    fun onWiredConnected(level: Int, fallback: Runnable): Boolean =
        host?.onWiredConnected(level, fallback) == true
}
