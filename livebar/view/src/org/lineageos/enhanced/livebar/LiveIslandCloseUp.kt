/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.livebar

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.view.MotionEvent
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * The island from close up, on a piece of the wallpaper, for the page of its settings. It goes
 * through its cards on its own and can not be touched. Without cards only the camera is left.
 */
class LiveIslandCloseUp(context: Context) : FrameLayout(context) {

    private val state = LiveIslandState()
    private var cards by mutableStateOf<List<LiveBarCard>>(emptyList())
    /** The card to turn to, once it is there. */
    private var wanted: String? = null
    private var changes by mutableIntStateOf(0)

    /** Null shows the colors of the theme. */
    var wallpaper by mutableStateOf<Bitmap?>(null)

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        addView(ComposeView(context).apply { setContent { PreviewTheme { CloseUp() } } })
    }

    override fun dispatchTouchEvent(event: MotionEvent) = false

    /** Without [cards] the island disappears. [turnTo] is the key of the card to show first. */
    fun show(cards: List<LiveBarCard>, turnTo: String? = null) {
        this.cards = cards
        wanted = turnTo
        changes++
    }

    @Composable
    private fun CloseUp() {
        LaunchedEffect(changes) {
            wanted?.let {
                // The island has to know the new cards first.
                withFrameNanos {}
                withFrameNanos {}
                state.comeBack(it)
                wanted = null
            }
            if (cards.size < 2 || !ValueAnimator.areAnimatorsEnabled()) return@LaunchedEffect
            while (true) {
                delay(CARD_MS)
                // Waits here while the page is not visible.
                withFrameNanos {}
                val front = cards.indexOfFirst { it.key == state.frontKey }.coerceAtLeast(0)
                state.comeBack(cards[(front + 1) % cards.size].key)
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize().clip(RoundedCornerShape(CLOSE_UP_CORNER_DP.dp))) {
            val zoom = (maxWidth / SHOWN_WIDTH_DP.dp).coerceIn(1f, MAX_ZOOM)
            val middle = maxHeight / zoom / 2
            PreviewWallpaper(wallpaper, Modifier.fillMaxSize())
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density * zoom, density.fontScale)
            ) {
                LiveIsland(cards, state, CameraHole(middle, CAMERA_DP.dp), onHide = {})
                Box(
                    Modifier.align(Alignment.TopCenter)
                        .offset(y = middle - (CAMERA_DP / 2).dp)
                        .size(CAMERA_DP.dp)
                        .background(CameraColor, CircleShape)
                )
            }
        }
    }

    companion object {
        /** How much of the width of the screen is visible. */
        const val SHOWN_WIDTH_DP = 260f
        private const val MAX_ZOOM = 1.8f
        private const val CAMERA_DP = 16f
        private const val CARD_MS = 3000L
        private val CameraColor = Color(0xff101216)
    }
}
