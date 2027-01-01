/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.livebar

import android.graphics.Rect
import android.transition.TransitionSet
import android.view.MotionEvent
import android.view.ViewGroup
import androidx.constraintlayout.widget.ConstraintLayout
import com.android.systemui.common.shared.model.NotificationContainerBounds
import com.android.systemui.plugins.keyguard.ui.clocks.ClockController
import kotlinx.coroutines.flow.Flow

/** The questions that the lock screen of Android asks the Live Bar. Without a host nothing changes. */
object EnhancedLiveBar {

    interface Host {
        fun needsSmallClock(stock: Boolean): Boolean

        fun replacesMediaPlayer(): Boolean

        fun replacesAodIcons(): Boolean

        fun animatesClock(): Boolean

        fun replacesNotificationShelf(): Boolean

        fun replacesChargingText(): Boolean

        fun replacesAppIcons(): Boolean

        fun repliesInPlace(): Boolean

        val pull: LiveBarPull?

        fun placeNotifications(
            stock: Flow<NotificationContainerBounds>,
            height: () -> Int,
        ): Flow<NotificationContainerBounds>

        fun interceptsListTouch(list: ViewGroup, event: MotionEvent): Boolean

        fun onListTouch(list: ViewGroup, event: MotionEvent): Boolean

        fun addPreview(lockScreen: ConstraintLayout, sensor: Rect, alpha: Float)
    }

    /** Set once on the main thread, before the lock screen exists. */
    @Volatile var host: Host? = null

    /** [stock] is whether Android would make room for notifications or media. */
    @JvmStatic
    fun needsSmallClock(stock: Boolean): Boolean = host?.needsSmallClock(stock) ?: stock

    fun replacesMediaPlayer(): Boolean = host?.replacesMediaPlayer() == true

    fun replacesAodIcons(): Boolean = host?.replacesAodIcons() == true

    /**
     * The bar is where notifications collapse. So the lock screen has no shelf: the list has all of
     * them, and it is glass like the bar.
     */
    @JvmStatic
    fun replacesNotificationShelf(): Boolean = host?.replacesNotificationShelf() == true

    /**
     * Whether a reply is written in the open list. Otherwise Android unlocks the phone first and
     * opens the shade for it, also without a PIN.
     */
    @JvmStatic fun repliesInPlace(): Boolean = host?.repliesInPlace() == true

    /** What lets the shade follow the finger over the lock screen, or null to leave it to Android. */
    val pull: LiveBarPull?
        get() = host?.pull

    /** Lets the list stand on the bar. [height] is how high all of it is. */
    fun placeNotifications(
        stock: Flow<NotificationContainerBounds>,
        height: () -> Int,
    ): Flow<NotificationContainerBounds> = host?.placeNotifications(stock, height) ?: stock

    fun interceptsListTouch(list: ViewGroup, event: MotionEvent): Boolean =
        host?.interceptsListTouch(list, event) == true

    fun onListTouch(list: ViewGroup, event: MotionEvent): Boolean =
        host?.onListTouch(list, event) == true

    /**
     * Adds the bar to the preview of the [lockScreen] in Wallpaper & style. [sensor] is the place of
     * the fingerprint sensor, or empty without one in the display.
     */
    fun addPreview(lockScreen: ConstraintLayout, sensor: Rect, alpha: Float) {
        host?.addPreview(lockScreen, sensor, alpha)
    }

    /** Whether the charging card says it already. A [problem] with charging is still a text. */
    @JvmStatic
    fun replacesChargingText(problem: Boolean): Boolean =
        !problem && host?.replacesChargingText() == true

    /** Whether notifications show their symbols instead of the icons of the apps. */
    fun replacesAppIcons(): Boolean = host?.replacesAppIcons() == true

    /** Lets the big clock move into the small one instead of only fading. */
    fun animateClock(transitions: TransitionSet, clock: ClockController?) {
        if (clock != null && host?.animatesClock() == true) {
            ClockCollapseTransition.replaceFades(transitions, clock)
        }
    }
}
