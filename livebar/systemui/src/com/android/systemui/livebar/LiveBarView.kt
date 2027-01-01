/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.livebar

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect as ComposeRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.compose.theme.LocalAndroidColorScheme
import com.android.compose.theme.PlatformTheme
import com.android.internal.graphics.drawable.BackgroundBlurDrawable
import com.android.systemui.keyguard.shared.model.BurnInModel
import com.android.systemui.res.R as SysUIR
import kotlin.math.roundToInt
import org.lineageos.enhanced.livebar.AodLiveBar
import org.lineageos.enhanced.livebar.LiveBar
import org.lineageos.enhanced.livebar.LiveBarDefaults
import org.lineageos.enhanced.livebar.LiveBarGlass
import org.lineageos.enhanced.livebar.LiveBarState
import org.lineageos.enhanced.livebar.LiveBarWaking
import org.lineageos.enhanced.livebar.NotificationsCard
import org.lineageos.enhanced.livebar.rememberLiveBarWaking

/** Covers the lock screen, but only the bar in it is visible and takes touches. */
@SuppressLint("ViewConstructor")
class LiveBarView(
    context: Context,
    private val controller: EnhancedLiveBarController,
    private val viewModel: LiveBarViewModel,
    private val backdrop: LiveBarBackdrop,
) : FrameLayout(context) {

    /** Behind the colored surface of the bar and behind the button beside it. */
    private val barBlur = BlurPane()
    private val clearAllBlur = BlurPane()
    private val aodPill = Rect()

    /** The lower edge of the bar, in the coordinates of this view. */
    var barBottom by mutableIntStateOf(0)

    init {
        clipChildren = false
        addView(barBlur.view, LayoutParams(0, 0))
        addView(clearAllBlur.view, LayoutParams(0, 0))
        addView(
            ComposeView(context).apply { setContent { PlatformTheme { Bars() } } },
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
        )
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        barBlur.attach()
        clearAllBlur.attach()
        controller.isOnAodPill = { x, y ->
            val place = IntArray(2)
            getLocationOnScreen(place)
            val slop = (AOD_TOUCH_SLOP.value * resources.displayMetrics.density).roundToInt()
            Rect(aodPill)
                .apply { inset(-slop, -slop) }
                .contains(x.toInt() - place[0], y.toInt() - place[1])
        }
    }

    override fun onDetachedFromWindow() {
        controller.isOnAodPill = { _, _ -> false }
        barBlur.detach()
        clearAllBlur.detach()
        super.onDetachedFromWindow()
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        barBlur.place()
        clearAllBlur.place()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val x = event.x.toInt()
        val y = event.y.toInt()
        if (
            event.actionMasked == MotionEvent.ACTION_DOWN &&
                (barBlur.bounds.contains(x, y) || aodPill.contains(x, y))
        ) {
            // A swipe that starts on the bar turns its cards. It neither unlocks nor opens the shade.
            parent.requestDisallowInterceptTouchEvent(true)
        }
        return super.dispatchTouchEvent(event)
    }

    /** Blurs what is behind the window, like the notifications of Android do. */
    private inner class BlurPane {
        val view = View(context).apply { visibility = INVISIBLE }
        val bounds = Rect()
        private var blur: BackgroundBlurDrawable? = null

        var isEnabled = false
            set(value) {
                field = value
                place()
            }

        fun attach() {
            blur =
                viewRootImpl?.createBackgroundBlurDrawable()?.apply {
                    setBlurRadius(
                        resources.getDimensionPixelSize(
                            SysUIR.dimen.notification_background_blur_radius
                        )
                    )
                    // Without a hole in what this window shows behind it.
                    setXfermode(null)
                }
            view.background = blur
        }

        fun detach() {
            view.background = null
            blur = null
        }

        fun move(place: ComposeRect, radius: Float) {
            bounds.set(
                place.left.roundToInt(),
                place.top.roundToInt(),
                place.right.roundToInt(),
                place.bottom.roundToInt(),
            )
            blur?.setCornerRadius(radius)
            place()
        }

        fun fade(alpha: Float) {
            blur?.alpha = (alpha.coerceIn(0f, 1f) * 255).roundToInt()
        }

        fun place() {
            view.setLeftTopRightBottom(bounds.left, bounds.top, bounds.right, bounds.bottom)
            view.visibility = if (isEnabled && !bounds.isEmpty) VISIBLE else INVISIBLE
        }
    }

    // Not "Content": ComposeView has a function with that name, which would be called instead.
    @Composable
    private fun Bars() {
        val lockScreenAlpha = viewModel.lockScreenAlpha.collectAsStateWithLifecycle(0f)
        val isOnLockScreen by remember { derivedStateOf { lockScreenAlpha.value > 0f } }
        val aodCard by controller.aodCard.collectAsStateWithLifecycle()
        val movement by viewModel.burnInMovement.collectAsStateWithLifecycle(BurnInModel())
        val waking =
            rememberLiveBarWaking(
                aod = viewModel.aodAlpha.collectAsStateWithLifecycle(0f),
                lockScreen = viewModel.lockScreenPart.collectAsStateWithLifecycle(0f),
                shortcuts = lockScreenAlpha,
                hasPill = aodCard != null,
                isWaking = viewModel.isWaking.collectAsStateWithLifecycle(true).value,
            )
        val bottom = with(LocalDensity.current) { barBottom.toDp() }

        LaunchedEffect(isOnLockScreen) { controller.onLockScreenShown(isOnLockScreen) }
        Box(Modifier.fillMaxSize()) {
            if (waking.showsLiveBar) LockScreenBar(bottom, waking) { movement }
            if (waking.showsAodLiveBar) AodBar(bottom, aodCard, waking) { movement }
        }
    }

    @Composable
    private fun LockScreenBar(bottom: Dp, waking: LiveBarWaking, movement: () -> BurnInModel) {
        val cards by controller.cards.collectAsStateWithLifecycle()
        val blurs by viewModel.blurs.collectAsStateWithLifecycle(false)
        val bar = controller.bar
        if (cards.isEmpty() || bottom <= 0.dp) return

        val isOpen = bar.mode == LiveBarState.Mode.Expanded
        var clearAllAlpha by remember { mutableFloatStateOf(0f) }
        val opening =
            animateFloatAsState(
                if (isOpen) 1f else 0f,
                MaterialTheme.motionScheme.slowEffectsSpec(),
                label = "backdrop",
            )
        val textColor = remember(isOpen) { Color(LiveBarBackdrop.textColor(context)) }
        LaunchedEffect(blurs) {
            snapshotFlow { opening.value * waking.alpha() * waking.awake() }.collect { backdrop.show(it, blurs) }
        }
        val colors = LocalAndroidColorScheme.current
        DisposableEffect(blurs) {
            barBlur.isEnabled = blurs
            clearAllBlur.isEnabled = blurs
            onDispose {}
        }
        DisposableEffect(Unit) {
            onDispose {
                barBlur.move(ComposeRect.Zero, 0f)
                clearAllBlur.move(ComposeRect.Zero, 0f)
                backdrop.show(0f, blurs = false)
            }
        }
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                alpha = waking.alpha()
                barBlur.fade(alpha * waking.awake())
                clearAllBlur.fade(alpha * waking.awake() * clearAllAlpha)
            }
        ) {
            if (bar.mode != LiveBarState.Mode.Pill) {
                // A tap anywhere else closes it. Swipes still unlock and open the shade.
                Box(
                    Modifier.fillMaxSize()
                        .clickable(remember { MutableInteractionSource() }, indication = null) {
                            bar.collapse()
                        }
                )
            }
            Box(Modifier.fillMaxWidth().height(bottom)) {
                LiveBar(
                    cards = cards,
                    state = bar,
                    glass =
                        if (blurs) LiveBarGlass(colors.surfaceEffect1, colors.surfaceEffect3)
                        else null,
                    wallpaperText = textColor,
                    onRemove = controller::onRemove,
                    onSettings = controller::openSettings,
                    modifier =
                        Modifier.align(Alignment.BottomCenter).offset {
                            val asleep = 1f - waking.awake()
                            IntOffset(
                                (movement().translationX * asleep).roundToInt(),
                                (movement().translationY * asleep).roundToInt(),
                            )
                        },
                    maxExpandedHeight = minOf(LiveBarDefaults.ExpandedMaxHeight, bottom - ClockHeight),
                    onSurfaceMoved = { bounds, radius ->
                        barBlur.move(bounds, radius.value * resources.displayMetrics.density)
                    },
                    onClearAllMoved = { bounds, shown ->
                        clearAllAlpha = shown
                        clearAllBlur.move(bounds, bounds.height / 2)
                    },
                    torch = { LiveBarTorch(it, viewModel.sliderHaptics) },
                    awake = waking::awake,
                    alert = waking.alert,
                )
            }
        }
    }

    @Composable
    private fun AodBar(
        bottom: Dp,
        card: NotificationsCard?,
        waking: LiveBarWaking,
        movement: () -> BurnInModel,
    ) {
        val alerts by controller.aodAlerts.collectAsStateWithLifecycle()
        if (bottom <= 0.dp) return
        Box(Modifier.fillMaxWidth().height(bottom)) {
            AodLiveBar(
                card,
                alerts,
                controller,
                Modifier.align(Alignment.BottomCenter)
                    .graphicsLayer {
                        alpha = waking.aodAlpha()
                        translationX = movement().translationX.toFloat()
                        translationY = movement().translationY.toFloat()
                    },
                onMoved = { bounds ->
                    aodPill.set(
                        bounds.left.roundToInt(),
                        bounds.top.roundToInt(),
                        bounds.right.roundToInt(),
                        bounds.bottom.roundToInt(),
                    )
                },
                onAlertMoved = { waking.shownAlert = it },
            )
        }
    }

    private companion object {
        /** Below the small clock, its date and an alarm. */
        val ClockHeight = 232.dp
        val AOD_TOUCH_SLOP = 12.dp
    }
}
