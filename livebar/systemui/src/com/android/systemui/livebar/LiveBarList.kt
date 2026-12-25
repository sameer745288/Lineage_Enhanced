/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.livebar

import android.content.Context
import android.graphics.Outline
import android.os.SystemClock
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.OverScroller
import com.android.systemui.common.shared.model.NotificationContainerBounds
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.statusbar.notification.stack.domain.interactor.SharedNotificationContainerInteractor
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.onStart
import org.lineageos.enhanced.livebar.LiveBarDefaults

/**
 * Places the notifications of the lock screen: they stand on the bar and grow upwards, up to the
 * clock. What does not fit there scrolls.
 *
 * The rows stay where Android draws them. Only the top edge of the list is another one.
 */
@SysUISingleton
class LiveBarList
@Inject
constructor(
    @Application private val context: Context,
    private val interactor: SharedNotificationContainerInteractor,
) {
    enum class State {
        /** Android places the list. */
        Stock,
        Hidden,
        Open,
    }

    private val state = MutableStateFlow(State.Stock)
    private val scroll = MutableStateFlow(0f)

    /** How far the list can scroll. */
    private var range = 0f
    private var top = 0f
    private var bottom = 0f
    private var container: View? = null
    private var listTop = 0f
    private var content = 0

    /** Where the last touch was in the list, and how high the list was then. */
    private var touchedAt = 0f
    private var contentAtTouch = 0
    private var touchTime = 0L

    private val density = context.resources.displayMetrics.density
    private val gap = GAP_DP * density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val minVelocity = ViewConfiguration.get(context).scaledMinimumFlingVelocity
    private val maxVelocity = ViewConfiguration.get(context).scaledMaximumFlingVelocity.toFloat()
    private val scroller = OverScroller(context)
    private var velocity: VelocityTracker? = null
    private var isTouched = false
    private var isDragged = false
    private var downX = 0f
    private var lastY = 0f

    /** The middle of the pill, out of which the list opens. */
    val pillCenter
        get() = bottom + gap + LiveBarDefaults.PillHeight.value / 2 * density

    fun show(container: View, state: State) {
        if (this.container !== container) {
            this.container = container
            container.outlineProvider = edges
        }
        if (this.state.value != state) {
            stop()
            // The state first, so that the way back to the first notification is not a jump.
            this.state.value = state
            if (state != State.Hidden) scroll.value = 0f
        }
        clip()
    }

    /** [stock] is where Android wants the list, [height] how high all of it is. */
    fun place(
        stock: Flow<NotificationContainerBounds>,
        height: () -> Int,
    ): Flow<NotificationContainerBounds> {
        var last: Triple<NotificationContainerBounds, State, Float>? = null
        return combine(
                stock,
                state,
                scroll,
                interactor.notificationStackChanged.onStart { emit(0L) },
            ) { bounds, state, scroll, _ ->
                val before = last
                last = Triple(bounds, state, scroll)
                val wasOpen = before?.second == State.Open
                if (state == State.Stock) {
                    return@combine if (wasOpen) bounds.copy(isAnimated = true) else bounds
                }
                top = bounds.top
                bottom = bounds.bottom - gap
                content = height()
                range = (content - (bottom - top)).coerceAtLeast(0f)
                clip()
                val offset = showExpanded(scroll).coerceIn(0f, range)
                if (offset != scroll) {
                    this.scroll.value = offset
                    last = Triple(bounds, state, offset)
                }
                listTop = if (range > 0f) top - offset else bottom - content
                NotificationContainerBounds(
                    top = listTop,
                    bottom = bounds.bottom,
                    // The list follows the finger at once.
                    isAnimated = wasOpen && before?.third == scroll,
                )
            }
            // A new place is a change of the list too, which would come back here.
            .distinctUntilChanged { old, new -> old.top == new.top && old.bottom == new.bottom }
    }

    /**
     * The new scroll position after a notification grew under the finger. It stays in view: first its
     * end moves above the bar, but its start never below the clock.
     */
    private fun showExpanded(scroll: Float): Float {
        val growth = content - contentAtTouch
        val isByTouch = SystemClock.uptimeMillis() - touchTime < EXPAND_MS
        if (range <= 0f || growth <= 0 || !isByTouch) return scroll
        val start = touchedAt - ROW_HALF_DP * density
        val end = touchedAt + ROW_HALF_DP * density + growth
        return minOf(start, maxOf(scroll, end - (bottom - top)))
    }

    /** What scrolls out goes below the clock and the bar, with the corners of the whole list. */
    private fun clip() {
        val container = container ?: return
        container.clipToOutline = state.value != State.Stock && range > 0f
        container.invalidateOutline()
    }

    private val edges =
        object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                val side = (LiveBarDefaults.SideMargin.value * density).roundToInt()
                outline.setRoundRect(
                    side,
                    top.roundToInt(),
                    view.width - side,
                    bottom.roundToInt(),
                    RADIUS_DP * density,
                )
            }
        }

    /** Whether this touch scrolls the list instead of reaching the notifications. */
    fun interceptsTouch(container: ViewGroup, event: MotionEvent): Boolean {
        touchTime = SystemClock.uptimeMillis()
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val wasMoving = !scroller.isFinished
                stop()
                touchedAt = event.y - listTop
                contentAtTouch = content
                if (state.value != State.Open || range <= 0f) return false
                isTouched = event.y >= top && event.y <= bottom
                // What scrolled out is still there, such as below the bar. The touch is not for it.
                if (!isTouched) return true
                // Otherwise it would unlock or open the shade.
                container.parent.requestDisallowInterceptTouchEvent(true)
                velocity = VelocityTracker.obtain().apply { addMovement(event) }
                downX = event.x
                lastY = event.y
                isDragged = wasMoving
            }
            MotionEvent.ACTION_MOVE -> {
                if (!isTouched) return false
                velocity?.addMovement(event)
                val distance = abs(event.y - lastY)
                if (!isDragged && distance > touchSlop && distance > abs(event.x - downX)) {
                    isDragged = true
                    lastY = event.y
                }
            }
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> {
                // It was for a notification.
                release()
                return false
            }
        }
        return isTouched && isDragged
    }

    fun onTouch(container: ViewGroup, event: MotionEvent): Boolean {
        if (!isTouched) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                // Between two notifications nothing else sees the touch before.
                if (!isDragged) {
                    interceptsTouch(container, event)
                } else {
                    velocity?.addMovement(event)
                    scrollTo(scroll.value + lastY - event.y)
                    lastY = event.y
                }
            }
            MotionEvent.ACTION_POINTER_DOWN,
            MotionEvent.ACTION_POINTER_UP -> {
                // Stays where it is when another finger takes over.
                release()
            }
            MotionEvent.ACTION_UP -> {
                velocity?.addMovement(event)
                velocity?.computeCurrentVelocity(1000, maxVelocity)
                val speed = velocity?.yVelocity ?: 0f
                val isFling = isDragged && abs(speed) > minVelocity
                release()
                if (isFling) fling(container, -speed)
            }
            MotionEvent.ACTION_CANCEL -> release()
        }
        return true
    }

    private fun fling(container: View, speed: Float) {
        scroller.fling(
            0,
            scroll.value.roundToInt(),
            0,
            speed.roundToInt(),
            0,
            0,
            0,
            range.roundToInt(),
        )
        container.postOnAnimation(
            object : Runnable {
                override fun run() {
                    if (!scroller.computeScrollOffset()) return
                    scrollTo(scroller.currY.toFloat())
                    container.postOnAnimation(this)
                }
            }
        )
    }

    private fun scrollTo(position: Float) {
        scroll.value = position.coerceIn(0f, range)
    }

    private fun stop() {
        scroller.forceFinished(true)
        release()
    }

    private fun release() {
        velocity?.recycle()
        velocity = null
        isTouched = false
        isDragged = false
    }

    private companion object {
        const val GAP_DP = 12f

        /** As notification_corner_radius. */
        const val RADIUS_DP = 28f

        /** From the button that expands a notification to its edges, while it is small. */
        const val ROW_HALF_DP = 44f
        const val EXPAND_MS = 1000L
    }
}
