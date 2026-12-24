/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.livebar

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Matrix
import android.graphics.Rect
import android.transition.Transition
import android.transition.TransitionSet
import android.transition.TransitionValues
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import com.android.app.animation.Interpolators
import com.android.systemui.keyguard.ui.view.layout.sections.transitions.ClockSizeTransition
import com.android.systemui.plugins.keyguard.ui.clocks.ClockController
import com.android.systemui.plugins.keyguard.ui.clocks.ClockViewIds

/**
 * The big clock moves up and shrinks until the small one takes over at the same place, and back.
 *
 * It only uses the animation matrix and the transition alpha of the views, which nothing else on
 * the lock screen touches.
 */
class ClockCollapseTransition private constructor(private val large: View) : Transition() {

    init {
        duration = DURATION_MS
        interpolator = Interpolators.EMPHASIZED
        addTarget(large)
        addTarget(ClockViewIds.LOCKSCREEN_CLOCK_VIEW_SMALL)
    }

    override fun getTransitionProperties() = arrayOf(VISIBILITY, OWN, OTHER)

    override fun captureStartValues(values: TransitionValues) = capture(values)

    override fun captureEndValues(values: TransitionValues) = capture(values)

    private fun capture(values: TransitionValues) {
        val view = values.view
        values.values[VISIBILITY] = view.visibility
        values.values[OWN] = view.bounds()
        val other =
            if (view === large) {
                (view.parent as? View)?.findViewById(ClockViewIds.LOCKSCREEN_CLOCK_VIEW_SMALL)
            } else {
                large
            }
        values.values[OTHER] = other?.bounds() ?: Rect()
    }

    override fun createAnimator(
        sceneRoot: ViewGroup,
        startValues: TransitionValues?,
        endValues: TransitionValues?,
    ): Animator? {
        if (startValues == null || endValues == null) return null
        val view = endValues.view
        val visibility = endValues.values[VISIBILITY] as Int
        val appears = visibility == View.VISIBLE
        if (appears == (startValues.values[VISIBILITY] == View.VISIBLE)) return null
        val own = endValues.values[OWN] as Rect
        val other = endValues.values[OTHER] as Rect
        // A clock that was never shown has no size yet.
        if (own.isEmpty || other.isEmpty) return null

        val isLarge = view === large
        val collapses = isLarge != appears
        val matrix = Matrix()

        /** [moved] is 0 at the big clock and 1 at the small one. */
        fun place(moved: Float) {
            // Every layout pass applies the final values again.
            view.setTransitionVisibility(View.VISIBLE)
            view.alpha = 1f
            val away = if (isLarge) moved else 1f - moved
            val scale =
                if (isLarge) 1f + (other.height().toFloat() / own.height() - 1f) * moved
                else 1f + SMALL_CLOCK_GROWTH * away
            matrix.setScale(scale, scale, own.width() / 2f, own.height() / 2f)
            matrix.postTranslate(
                if (isLarge) (other.exactCenterX() - own.exactCenterX()) * away else 0f,
                (other.exactCenterY() - own.exactCenterY()) * away,
            )
            view.setAnimationMatrix(matrix)
            view.transitionAlpha =
                if (isLarge) 1f - part(moved, 0.72f, 0.92f) else part(moved, 0.84f, 0.99f)
        }

        val animator = ValueAnimator.ofFloat(if (collapses) 0f else 1f, if (collapses) 1f else 0f)
        val beforeDraw =
            ViewTreeObserver.OnPreDrawListener {
                place(animator.animatedValue as Float)
                true
            }
        animator.addListener(
            object : AnimatorListenerAdapter() {
                private var observer: ViewTreeObserver? = null

                override fun onAnimationStart(animation: Animator) {
                    observer = view.viewTreeObserver.also { it.addOnPreDrawListener(beforeDraw) }
                    // Draws a frame for every step, although nothing else changes.
                    animator.addUpdateListener { view.invalidate() }
                }

                override fun onAnimationEnd(animation: Animator) {
                    observer?.takeIf { it.isAlive }?.removeOnPreDrawListener(beforeDraw)
                    view.viewTreeObserver.removeOnPreDrawListener(beforeDraw)
                    observer = null
                    view.setAnimationMatrix(null)
                    view.transitionAlpha = 1f
                    view.alpha = if (appears) 1f else 0f
                    view.setTransitionVisibility(visibility)
                }
            }
        )
        place(if (collapses) 0f else 1f)
        return animator
    }

    companion object {
        /** As long as the date needs to move. */
        private const val DURATION_MS = 467L
        private const val SMALL_CLOCK_GROWTH = 0.8f

        private const val VISIBILITY = "ClockCollapse:Visibility"
        private const val OWN = "ClockCollapse:Own"
        private const val OTHER = "ClockCollapse:Other"

        /** Takes the clocks out of the fades of Android, which keep the date. */
        fun replaceFades(transitions: TransitionSet, clock: ClockController) {
            // A clock made of several views, such as the weather clock, keeps its own way.
            val large = clock.largeClock.layout.views.singleOrNull() ?: return
            for (index in transitions.transitionCount - 1 downTo 0) {
                val fade =
                    transitions.getTransitionAt(index) as? ClockSizeTransition.ClockFaceTransition
                        ?: continue
                fade.removeTarget(large)
                fade.removeTarget(ClockViewIds.LOCKSCREEN_CLOCK_VIEW_SMALL)
                // Without any target it would animate every view.
                if (fade.targets.isEmpty() && fade.targetIds.isEmpty()) {
                    transitions.removeTransition(fade)
                }
            }
            transitions.addTransition(ClockCollapseTransition(large))
        }

        private fun View.bounds() = Rect(left, top, right, bottom)

        private fun part(value: Float, from: Float, to: Float) =
            ((value - from) / (to - from)).coerceIn(0f, 1f)
    }
}
