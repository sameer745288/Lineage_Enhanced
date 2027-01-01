/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.livebar

import android.content.Context
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.view.animation.PathInterpolator
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.res.R as SysUIR
import javax.inject.Inject

/**
 * Lets the shade follow the finger that pulls it over the lock screen.
 *
 * Android has it open after a short way, and moves the rest on its own when the finger lets go. Here
 * the edge of quick settings is as far down as the finger has pulled, and then a spring goes on with
 * the speed of the finger. Everything else on the screen depends on that one way.
 */
@SysUISingleton
class LiveBarPull
@Inject
constructor(@Application context: Context, private val list: LiveBarList) {
    /** After this way Android has the shade open. */
    private val stockDistance =
        context.resources.getDimension(SysUIR.dimen.lockscreen_shade_full_transition_distance)
    private val minVelocity = ViewConfiguration.get(context).scaledMinimumFlingVelocity
    private val maxVelocity = ViewConfiguration.get(context).scaledMaximumFlingVelocity.toFloat()

    /** How far the shade is pulled down, in pixels of the finger. */
    private var distance = 0f
    private var velocity: VelocityTracker? = null
    private var spring: SpringAnimation? = null

    /**
     * A finger begins to pull, or catches the shade on its way. Returns how far that is down, which
     * is nothing if it is not for Android either.
     */
    fun start(stockAmount: Float): Float {
        spring?.cancel()
        if (stockAmount == 0f) distance = 0f
        velocity?.recycle()
        velocity = VelocityTracker.obtain()
        return distance
    }

    /** Returns how far a finger would have pulled for the same with Android's short way. */
    fun follow(event: MotionEvent, distance: Float): Float {
        velocity?.addMovement(event)
        this.distance = distance.coerceAtLeast(0f)
        return stockAmount()
    }

    /**
     * The finger lets go to open the shade. Returns false if that is all the way down. Otherwise it
     * goes there first, which calls [show] for every step and [end] after the last one.
     */
    fun finish(show: (Float) -> Unit, end: () -> Unit): Boolean {
        val speed = takeSpeed()
        when {
            // The last moment counts, as everywhere else.
            speed < -minVelocity -> move(0f, speed, show)
            distance >= list.pullDistance -> return false
            else -> move(list.pullDistance, speed, show, end)
        }
        return true
    }

    /** The finger lets go without opening the shade, which goes up again. */
    fun goBack(show: (Float) -> Unit) = move(0f, takeSpeed(), show)

    private fun move(to: Float, speed: Float, show: (Float) -> Unit, end: () -> Unit = {}) {
        spring?.cancel()
        spring =
            SpringAnimation(FloatValueHolder(distance)).apply {
                spring = SpringForce(to).setStiffness(STIFFNESS).setDampingRatio(1f)
                setStartVelocity(speed)
                addUpdateListener { _, value, _ ->
                    distance = value.coerceAtLeast(0f)
                    show(stockAmount())
                }
                addEndListener { _, isCancelled, _, _ ->
                    if (!isCancelled) {
                        distance = to
                        show(stockAmount())
                        end()
                    }
                }
                start()
            }
    }

    private fun takeSpeed(): Float {
        val tracker = velocity ?: return 0f
        velocity = null
        tracker.computeCurrentVelocity(1000, maxVelocity)
        return tracker.yVelocity.also { tracker.recycle() }
    }

    private fun stockAmount(): Float {
        val all = list.pullDistance
        val part = (distance / all).coerceIn(0f, 1f)
        // Android stretches the shade a little for what is beyond.
        return stockDistance * STRAIGHT.getInterpolation(part) + (distance - all).coerceAtLeast(0f)
    }

    private companion object {
        const val STIFFNESS = 320f

        /** The opposite of FAST_OUT_SLOW_IN, which Android moves the edge of quick settings with. */
        val STRAIGHT = PathInterpolator(0f, 0.4f, 1f, 0.2f)
    }
}
