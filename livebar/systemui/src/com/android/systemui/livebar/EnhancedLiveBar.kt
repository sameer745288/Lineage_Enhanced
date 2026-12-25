/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.livebar

import android.transition.TransitionSet
import com.android.systemui.plugins.keyguard.ui.clocks.ClockController

/** The questions that the lock screen of Android asks the Live Bar. Without a host nothing changes. */
object EnhancedLiveBar {

    interface Host {
        fun needsSmallClock(stock: Boolean): Boolean

        fun replacesMediaPlayer(): Boolean

        fun replacesAodIcons(): Boolean

        fun animatesClock(): Boolean

        fun replacesNotificationShelf(): Boolean

        fun replacesChargingText(): Boolean
    }

    /** Set once on the main thread, before the lock screen exists. */
    @Volatile var host: Host? = null

    /** [stock] is whether Android would make room for notifications or media. */
    @JvmStatic
    fun needsSmallClock(stock: Boolean): Boolean = host?.needsSmallClock(stock) ?: stock

    fun replacesMediaPlayer(): Boolean = host?.replacesMediaPlayer() == true

    fun replacesAodIcons(): Boolean = host?.replacesAodIcons() == true

    /**
     * The bar is where notifications collapse. So the list shows as many as fit, instead of one and
     * a shelf with the others, and it is glass like the bar.
     */
    @JvmStatic
    fun replacesNotificationShelf(): Boolean = host?.replacesNotificationShelf() == true

    /** Whether the charging card says it already. A [problem] with charging is still a text. */
    @JvmStatic
    fun replacesChargingText(problem: Boolean): Boolean =
        !problem && host?.replacesChargingText() == true

    /** Lets the big clock move into the small one instead of only fading. */
    fun animateClock(transitions: TransitionSet, clock: ClockController?) {
        if (clock != null && host?.animatesClock() == true) {
            ClockCollapseTransition.replaceFades(transitions, clock)
        }
    }
}
