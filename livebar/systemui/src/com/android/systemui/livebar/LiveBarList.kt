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
import android.view.WindowInsets
import android.widget.OverScroller
import androidx.core.view.children
import com.android.app.animation.Interpolators
import com.android.systemui.common.shared.model.NotificationContainerBounds
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.res.R as SysUIR
import com.android.systemui.shade.domain.interactor.ShadeInteractor
import com.android.systemui.statusbar.notification.row.ExpandableNotificationRow
import com.android.systemui.statusbar.notification.row.ExpandableView
import com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout
import com.android.systemui.statusbar.notification.stack.domain.interactor.SharedNotificationContainerInteractor
import java.util.function.Consumer
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withTimeoutOrNull
import org.lineageos.enhanced.livebar.LiveBarDefaults

/**
 * Places the notifications of the lock screen: they stand on the bar and grow upwards, up to the
 * clock. What does not fit there scrolls.
 *
 * The rows stay where Android draws them. Only the top edge of the list is another one. While a
 * finger pulls the shade down, the list is on its way to the place that it has there: an open one
 * from the bar, and the one of a closed bar from above, right below quick settings.
 */
@SysUISingleton
class LiveBarList
@Inject
constructor(
    @Application private val context: Context,
    private val interactor: SharedNotificationContainerInteractor,
    private val shadeInteractor: ShadeInteractor,
) {
    enum class State {
        /** Android places the list. */
        Stock,
        Hidden,
        Open,
        /** Comes down with the shade. */
        Pulled,
    }

    private data class Place(
        val state: State,
        val scroll: Float,
        val keyboard: Int,
        val bounds: NotificationContainerBounds,
        /** Whether it is not where [bounds] has it, as the shade is on its way. */
        val isHeld: Boolean,
    )

    /** How far a finger has pulled each of them over the lock screen, from 0 to 1. */
    private data class Pulled(val shade: Float, val quickSettings: Float)

    private val state = MutableStateFlow(State.Stock)
    private val scroll = MutableStateFlow(0f)

    /** How high the keyboard is while a reply is written in the list, otherwise 0. */
    private val keyboard = MutableStateFlow(0)

    /** How far quick settings push an open list down. */
    private var push = 0f

    /** How far the list is on its way to the open shade, from 0 to 1, or null without a shade. */
    private var way: Float? = null

    /** Its top edge in the open shade, right below quick settings. */
    private var shadeTop = 0f

    /** How far the list can scroll. */
    private var range = 0f
    private var top = 0f
    private var bottom = 0f
    private var container: ViewGroup? = null
    private var rows: NotificationStackScrollLayout? = null
    private var isClearing = false

    /** How far a notification is swiped sideways, up to where it has left the edges. */
    private var pull = 0f
    private var pulledAt = 0L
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

    /** How far a finger pulls the edge of quick settings down to its place in the open shade. */
    val pullDistance: Float
        get() = ((headerHeight() ?: top) - LiveBarDefaults.SideMargin.value * density).coerceAtLeast(1f)

    /** The middle of the pill, out of which the list opens. */
    val pillCenter
        get() = bottom + gap + LiveBarDefaults.PillHeight.value / 2 * density

    fun show(container: ViewGroup, state: State) {
        if (this.container !== container) {
            this.container = container
            rows = container.findViewById(SysUIR.id.notification_stack_scroller)
            container.outlineProvider = edges
            container.viewTreeObserver.addOnPreDrawListener {
                followSwipe()
                followKeyboard()
                true
            }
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
        var last: Place? = null
        return combine(
                stock,
                state,
                scroll,
                shadeInteractor.shadeExpansion.combine(shadeInteractor.qsExpansion, ::Pulled),
                keyboard.combine(interactor.notificationStackChanged.onStart { emit(0L) }) {
                    keyboard,
                    _ ->
                    keyboard
                },
            ) { bounds, state, scroll, pulled, keyboard ->
                val before = last
                val wasOpen = before?.state == State.Open
                val isPulled = pulled.shade > 0f || pulled.quickSettings > 0f
                // Android's place for the lock screen comes a moment after the shade has gone.
                val isLate = before?.isHeld == true && before.bounds == bounds && bounds.top != top
                val isHeld =
                    when (state) {
                        State.Open -> wasOpen && (isPulled || isLate)
                        State.Pulled -> true
                        State.Stock,
                        State.Hidden -> false
                    }
                val now = Place(state, scroll, keyboard, bounds, isHeld)
                last = now
                push =
                    if (isHeld && pulled.quickSettings > 0f)
                        (bounds.top - maxOf(listTop, top)).coerceAtLeast(0f)
                    else 0f
                if (state == State.Pulled || (isHeld && pulled.shade > 0f)) {
                    // Android has it where it will be, and it is only drawn on the way there. So it
                    // is in its place when the shade is open.
                    shadeTop = headerHeight() ?: bounds.top
                    if (state == State.Pulled) content = height()
                    // Like the edge of quick settings.
                    move(Interpolators.FAST_OUT_SLOW_IN.getInterpolation(pulled.shade))
                    return@combine NotificationContainerBounds(shadeTop, bounds.bottom)
                }
                move(null)
                if (isHeld) return@combine NotificationContainerBounds(listTop + push, bounds.bottom)
                if (state == State.Stock) {
                    val isOnItsWay = wasOpen || before?.isHeld == true
                    return@combine if (isOnItsWay) bounds.copy(isAnimated = true) else bounds
                }
                // Only quick settings come down over a closed bar. They end where the list begins.
                if (state == State.Hidden && pulled.quickSettings > 0f) {
                    return@combine bounds.copy(isAnimated = false)
                }
                top = bounds.top
                bottom = bottomAbove(keyboard, bounds.bottom) - gap
                content = height()
                range = (content - (bottom - top)).coerceAtLeast(0f)
                clip()
                val isKeyboardNew = before != null && before.keyboard != keyboard
                val wanted = if (isKeyboardNew) showReply(scroll) else showExpanded(scroll)
                val offset = wanted.coerceIn(0f, range)
                if (offset != scroll) {
                    this.scroll.value = offset
                    last = now.copy(scroll = offset)
                }
                listTop = if (range > 0f) top - offset else bottom - content
                NotificationContainerBounds(
                    top = listTop,
                    bottom = bounds.bottom,
                    // The list follows the finger at once.
                    isAnimated = wasOpen && before?.scroll == scroll,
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

    /** The new scroll position, so that the keyboard does not cover what is replied to. */
    private fun showReply(scroll: Float): Float {
        val row = rows?.focusedChild as? ExpandableView ?: return scroll
        val end = row.y + row.actualHeight - listTop
        return maxOf(scroll, end - (bottom - top))
    }

    private fun bottomAbove(keyboard: Int, bottom: Float): Float {
        val height = container?.height ?: 0
        return if (keyboard == 0 || height == 0) bottom else minOf(bottom, (height - keyboard).toFloat())
    }

    private fun followKeyboard() {
        // The keyboard for the password of the phone does not belong to the list.
        val isReplying = state.value == State.Open && rows?.focusedChild != null
        val insets = if (isReplying) container?.rootWindowInsets else null
        keyboard.value = insets?.getInsets(WindowInsets.Type.ime())?.bottom ?: 0
    }

    private fun headerHeight() = rows?.qsHeaderHeight?.takeIf { it > 0 }?.toFloat()

    private fun move(way: Float?) {
        this.way = way
        container?.translationY =
            when {
                way == null -> 0f
                state.value == State.Open -> (listTop - shadeTop) * (1f - way)
                else -> -shadeTop * (1f - way)
            }
        clip()
    }

    /**
     * What scrolls out goes below the clock and the bar, with the corners of the whole list. What
     * comes down with the shade grows out of the edge of quick settings.
     */
    private fun clip() {
        val container = container ?: return
        container.clipToOutline =
            when (state.value) {
                State.Hidden,
                State.Open -> range > 0f
                State.Pulled -> true
                State.Stock -> false
            }
        container.invalidateOutline()
    }

    private val edges =
        object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                val side = (LiveBarDefaults.SideMargin.value * density - pull).roundToInt()
                val way = way
                val start: Float
                val end: Float
                when {
                    state.value == State.Pulled -> {
                        start = shadeTop
                        end = shadeTop + content * (way ?: 0f)
                    }
                    way != null -> {
                        // The shade has room down to the edge of the screen.
                        start = top + (shadeTop - top) * way - view.translationY
                        end = bottom + (view.height - bottom) * way - view.translationY
                    }
                    else -> {
                        start = top + push
                        end = if (push > 0f) view.height.toFloat() else bottom
                    }
                }
                outline.setRoundRect(
                    side,
                    start.roundToInt(),
                    view.width - side,
                    end.roundToInt(),
                    RADIUS_DP * density,
                )
            }
        }

    /**
     * The edges of a list that scrolls give way to a notification that is swiped sideways, or they
     * would cut it off.
     */
    private fun followSwipe() {
        val container = container ?: return
        if (!container.clipToOutline) {
            pull = 0f
            return
        }
        val farthest =
            rows?.children?.maxOfOrNull { abs((it as? ExpandableView)?.translation ?: 0f) } ?: 0f
        val target = farthest.coerceAtMost((LiveBarDefaults.SideMargin.value + RADIUS_DP) * density)
        val now = SystemClock.uptimeMillis()
        if (target != pull) {
            // Out with the notification, but not back in one step when it is gone.
            val step = (now - pulledAt).coerceIn(1, MAX_FRAME_MS) * PULL_BACK_DP_PER_MS * density
            pull = maxOf(target, pull - step)
            container.invalidateOutline()
            container.postInvalidateOnAnimation()
        }
        pulledAt = now
    }

    /**
     * Swipes everything out that can be cleared, the way Android does it: one after the other and
     * faster and faster, beginning at the bar. Returns whether nothing else is in the list.
     */
    suspend fun swipeOut(): Boolean {
        val list = rows ?: return false
        val all = list.children.filterIsInstance<ExpandableNotificationRow>().toList()
        val leaving =
            all.filter { isInView(it) }
                .flatMap { row ->
                    val children = if (row.areChildrenExpanded()) row.attachedChildren else null
                    listOf(row) + children.orEmpty()
                }
                .filter { it.canBeCleared() }
        if (leaving.isNotEmpty()) {
            stop()
            isClearing = true
            // The notifications go all at once in the end, not each after its swipe.
            list.setClearAllInProgress(true)
            val isOut = CompletableDeferred<Unit>()
            var step = FIRST_STEP_MS
            var delay = 0
            leaving.asReversed().forEachIndexed { i, row ->
                val end = Consumer<Boolean> { if (i == leaving.lastIndex) isOut.complete(Unit) }
                list.dismissViewAnimated(row, end, delay, SWIPE_MS)
                step = maxOf(LAST_STEP_MS, step - STEP_DECREMENT_MS)
                delay += step
            }
            withTimeoutOrNull(delay + SWIPE_MS + MAX_WAIT_MS) { isOut.await() }
        }
        return all.all { it.canBeCleared() }
    }

    /** After [swipeOut], once the notifications are gone. */
    fun endClearing() {
        isClearing = false
        rows?.setClearAllInProgress(false)
    }

    private fun ExpandableNotificationRow.canBeCleared() =
        !areGutsExposed() && hasFinishedInitialization() && canViewBeCleared()

    private fun isInView(row: ExpandableView) =
        row.visibility == View.VISIBLE && row.y < bottom && row.y + row.actualHeight > top

    /** Whether this touch scrolls the list instead of reaching the notifications. */
    fun interceptsTouch(container: ViewGroup, event: MotionEvent): Boolean {
        if (isClearing) return true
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
        if (!isTouched) return isClearing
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

        const val PULL_BACK_DP_PER_MS = 0.3f
        const val MAX_FRAME_MS = 32L

        /** As in NotificationStackScrollLayout.clearNotifications. */
        const val FIRST_STEP_MS = 60
        const val STEP_DECREMENT_MS = 5
        const val LAST_STEP_MS = 30
        const val SWIPE_MS = 200L
        const val MAX_WAIT_MS = 500L
    }
}
