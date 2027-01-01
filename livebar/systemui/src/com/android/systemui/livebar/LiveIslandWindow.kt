/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.livebar

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Region
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.ViewTreeObserver.InternalInsetsInfo
import android.view.ViewTreeObserver.OnComputeInternalInsetsListener
import android.view.WindowManager
import android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
import android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
import android.view.WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
import android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
import android.view.WindowManager.LayoutParams.MATCH_PARENT
import android.view.WindowManager.LayoutParams.SYSTEM_FLAG_SHOW_FOR_ALL_USERS
import android.view.WindowManager.LayoutParams.TYPE_STATUS_BAR_SUB_PANEL
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect as ComposeRect
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.compose.theme.PlatformTheme
import com.android.systemui.compose.ComposeInitializer
import com.android.systemui.haptics.slider.compose.ui.SliderHapticsViewModel
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.StateFlow
import org.lineageos.enhanced.livebar.CameraHole
import org.lineageos.enhanced.livebar.LiveBarCard
import org.lineageos.enhanced.livebar.LiveIsland
import org.lineageos.enhanced.livebar.LiveIslandDefaults
import org.lineageos.enhanced.livebar.LiveIslandState

/**
 * The window of the island. It lies over the status bar, takes touches only on the island itself
 * and is gone while there is nothing to show.
 */
@SuppressLint("ViewConstructor")
class LiveIslandWindow
private constructor(
    context: Context,
    private val state: LiveIslandState,
    private val camera: StateFlow<RectF?>,
    private val sliderHaptics: SliderHapticsViewModel.Factory,
    private val onHide: (LiveBarCard) -> Unit,
    private val onPull: (MotionEvent) -> Unit,
) : FrameLayout(context), OnComputeInternalInsetsListener {

    private val windowManager = context.getSystemService(WindowManager::class.java)!!
    private val density = context.resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val params =
        WindowManager.LayoutParams(
                MATCH_PARENT,
                height(isOpen = false),
                TYPE_STATUS_BAR_SUB_PANEL,
                FLAG_NOT_FOCUSABLE or FLAG_LAYOUT_IN_SCREEN or FLAG_WATCH_OUTSIDE_TOUCH,
                PixelFormat.TRANSLUCENT,
            )
            .apply {
                title = "LiveIsland"
                gravity = Gravity.TOP
                layoutInDisplayCutoutMode = LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                fitInsetsTypes = 0
                privateFlags = privateFlags or SYSTEM_FLAG_SHOW_FOR_ALL_USERS
                // Apps still get touches around it, also those that refuse them below other windows.
                setTrustedOverlay()
            }

    private var cards by mutableStateOf<List<LiveBarCard>>(emptyList())
    private val body = Rect()
    private val circle = Rect()

    private var pullStart: MotionEvent? = null
    private var isPulling = false

    init {
        visibility = GONE
        addView(
            ComposeView(context).apply { setContent { PlatformTheme { Island() } } },
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
        )
    }

    fun show(cards: List<LiveBarCard>) {
        this.cards = cards
        if (cards.isNotEmpty()) visibility = VISIBLE else leaveIfEmpty()
    }

    /** Not before the pill is back in the camera, and not under a finger that opens the shade. */
    private fun leaveIfEmpty() {
        if (cards.isEmpty() && body.isEmpty && !isPulling) visibility = GONE
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        ComposeInitializer.onAttachedToWindow(this)
        viewTreeObserver.addOnComputeInternalInsetsListener(this)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnComputeInternalInsetsListener(this)
        super.onDetachedFromWindow()
        ComposeInitializer.onDetachedFromWindow(this)
    }

    override fun onComputeInternalInsets(info: InternalInsetsInfo) {
        info.setTouchableInsets(InternalInsetsInfo.TOUCHABLE_INSETS_REGION)
        info.touchableRegion.set(touchArea(body))
        info.touchableRegion.op(touchArea(circle), Region.Op.UNION)
    }

    /** A little more than what is visible, up to the edge of the screen: the pill is small. */
    private fun touchArea(bounds: Rect): Rect {
        if (bounds.isEmpty || state.isOpen) return bounds
        val margin = (LiveIslandDefaults.TouchMargin.value * density).roundToInt()
        return Rect(bounds.left - margin, 0, bounds.right + margin, bounds.bottom + margin)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_OUTSIDE -> {
                state.close()
                return true
            }
            MotionEvent.ACTION_DOWN -> {
                endPull()
                if (!state.isOpen) pullStart = MotionEvent.obtain(event)
            }
            MotionEvent.ACTION_MOVE -> if (!isPulling && isPull(event)) startPull(event)
        }
        val isPulled = isPulling
        if (isPulled) pull(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> endPull()
        }
        return isPulled || super.dispatchTouchEvent(event)
    }

    /**
     * A swipe down that starts on the pill opens the shade, as beside it. Decided only once for
     * every swipe, and like in the island itself: slanted ones turn the cards.
     */
    private fun isPull(event: MotionEvent): Boolean {
        val start = pullStart ?: return false
        val down = event.rawY - start.rawY
        val sideways = abs(event.rawX - start.rawX)
        if (hypot(sideways, down) <= touchSlop) return false
        if (!LiveIslandDefaults.isSideways(sideways, down) && down > 0) return true
        endPull()
        return false
    }

    private fun startPull(event: MotionEvent) {
        isPulling = true
        val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
        super.dispatchTouchEvent(cancel)
        cancel.recycle()
        pullStart?.let { pull(it) }
    }

    private fun pull(event: MotionEvent) {
        val onScreen = MotionEvent.obtain(event).apply { setLocation(event.rawX, event.rawY) }
        onPull(onScreen)
        onScreen.recycle()
    }

    private fun endPull() {
        pullStart?.recycle()
        pullStart = null
        if (isPulling) {
            isPulling = false
            leaveIfEmpty()
        }
    }

    // Not "Content": ComposeView has a function with that name, which would be called instead.
    @Composable
    private fun Island() {
        val hole by camera.collectAsStateWithLifecycle()
        val lastHole = rememberLast(hole) ?: return
        val density = LocalDensity.current
        LaunchedEffect(state.isOpen) { if (state.isOpen) resize(isOpen = true) }
        LiveIsland(
            cards,
            state,
            with(density) { CameraHole(lastHole.centerY().toDp(), lastHole.width().toDp()) },
            onHide,
            onMoved = ::onMoved,
            onRoomChanged = { EnhancedLiveIsland.makeRoom(with(density) { it.roundToPx() }) },
            torch = { LiveBarTorch(it, sliderHaptics) },
        )
    }

    /** The pill still needs the place of the camera while it goes back into it. */
    @Composable
    private fun rememberLast(hole: RectF?): RectF? {
        val last = remember { arrayOf(hole) }
        if (hole != null) last[0] = hole
        return last[0]
    }

    private fun onMoved(body: ComposeRect, circle: ComposeRect) {
        this.body.set(body)
        this.circle.set(circle)
        if (!state.isOpen && body.height < height(isOpen = false)) resize(isOpen = false)
        // Asks for the area that takes touches once more.
        invalidate()
        if (body.isEmpty) post { leaveIfEmpty() }
    }

    private fun Rect.set(bounds: ComposeRect) =
        set(
            bounds.left.roundToInt(),
            bounds.top.roundToInt(),
            bounds.right.roundToInt(),
            bounds.bottom.roundToInt(),
        )

    /** Only as high as it has to be, because the screen has to draw all of it. */
    private fun resize(isOpen: Boolean) {
        val height = height(isOpen)
        if (params.height == height || !isAttachedToWindow) return
        params.height = height
        windowManager.updateViewLayout(this, params)
    }

    private fun height(isOpen: Boolean) =
        ((if (isOpen) OPEN_HEIGHT_DP else PILL_HEIGHT_DP) * density).roundToInt()

    companion object {
        private const val PILL_HEIGHT_DP = 72f
        private const val OPEN_HEIGHT_DP = 480f

        /** Adds the window to the main display. It is not visible yet. */
        fun create(
            context: Context,
            state: LiveIslandState,
            camera: StateFlow<RectF?>,
            sliderHaptics: SliderHapticsViewModel.Factory,
            onHide: (LiveBarCard) -> Unit,
            onPull: (MotionEvent) -> Unit,
        ): LiveIslandWindow {
            val windowContext =
                context.createWindowContext(context.display, TYPE_STATUS_BAR_SUB_PANEL, null)
            return LiveIslandWindow(windowContext, state, camera, sliderHaptics, onHide, onPull)
                .also { it.windowManager.addView(it, it.params) }
        }
    }
}
