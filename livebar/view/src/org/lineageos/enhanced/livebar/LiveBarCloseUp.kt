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
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * The bar from close up, on a piece of the wallpaper, for the page of its settings. It goes through
 * its cards on its own and can not be touched.
 */
class LiveBarCloseUp(context: Context) : FrameLayout(context) {

    private data class Aod(val card: NotificationsCard, val isOn: Boolean)

    private val state = LiveBarState()
    private var cards by mutableStateOf<List<LiveBarCard>>(emptyList())
    private var glass by mutableStateOf<LiveBarGlass?>(null)
    private var aod by mutableStateOf<Aod?>(null)
    /** The card to turn to, once it is there. */
    private var wanted: String? = null
    private var changes by mutableIntStateOf(0)

    /** Null shows the colors of the theme. */
    var wallpaper by mutableStateOf<Bitmap?>(null)

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        addView(ComposeView(context).apply { setContent { Theme { CloseUp() } } })
    }

    override fun dispatchTouchEvent(event: MotionEvent) = false

    /** Without [cards] the bar disappears. [turnTo] is the key of the card to show first. */
    fun show(cards: List<LiveBarCard>, turnTo: String? = null) {
        this.cards = cards.sortedBy { it.order }
        wanted = turnTo
        changes++
    }

    /** The colors of the bar on a blur, or null without one. */
    fun setGlass(surface: Int, tonal: Int) {
        glass = LiveBarGlass(Color(surface), Color(tonal))
    }

    fun removeGlass() {
        glass = null
    }

    /** Shows for a moment how the pill comes to the always-on display, or how it leaves. */
    fun showAlwaysOnDisplay(card: NotificationsCard, isOn: Boolean) {
        aod = Aod(card, isOn)
    }

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    private fun Theme(content: @Composable () -> Unit) {
        val context = LocalContext.current
        MaterialTheme(
            colorScheme =
                if (isSystemInDarkTheme()) dynamicDarkColorScheme(context)
                else dynamicLightColorScheme(context),
            motionScheme = MotionScheme.expressive(),
            content = content,
        )
    }

    @Composable
    private fun CloseUp() {
        // The last cards stay while the bar fades out.
        var shown by remember { mutableStateOf(cards) }
        LaunchedEffect(changes) {
            val front = state.frontKey ?: shown.firstOrNull()?.key
            if (shown.size > 1 && cards.isNotEmpty() && cards.none { it.key == front }) {
                state.putAway(front!!)
                delay(TURN_MS)
            }
            if (cards.isNotEmpty()) shown = cards
            wanted?.let {
                withFrameNanos {}
                state.turnTo(it)
                wanted = null
            }
        }
        LaunchedEffect(shown, changes) {
            if (shown.size < 2 || !ValueAnimator.areAnimatorsEnabled()) return@LaunchedEffect
            while (true) {
                delay(CARD_MS)
                // Waits here while the page is not visible.
                withFrameNanos {}
                state.putAway(state.frontKey ?: shown.first().key)
            }
        }

        val visibility by
            animateFloatAsState(
                if (cards.isEmpty()) 0f else 1f,
                MaterialTheme.motionScheme.defaultEffectsSpec(),
                label = "visibility",
            )
        var bar by remember { mutableStateOf(Rect.Zero) }
        var radius by remember { mutableStateOf(0f) }
        val density = LocalDensity.current
        BoxWithConstraints(Modifier.fillMaxSize().clip(RoundedCornerShape(CORNER_DP.dp))) {
            val zoom = (maxWidth / SHOWN_WIDTH_DP.dp).coerceIn(1f, MAX_ZOOM)
            Wallpaper(Modifier.fillMaxSize())
            if (glass != null) {
                Box(
                    Modifier.fillMaxSize()
                        .graphicsLayer { alpha = visibility }
                        .drawWithContent {
                            val outline =
                                Path().apply { addRoundRect(RoundRect(bar, CornerRadius(radius))) }
                            clipPath(outline) { this@drawWithContent.drawContent() }
                        }
                ) {
                    Wallpaper(Modifier.fillMaxSize().blur(BLUR_DP.dp))
                }
            }
            CompositionLocalProvider(
                LocalDensity provides Density(density.density * zoom, density.fontScale)
            ) {
                val zoomed = LocalDensity.current
                Box(
                    Modifier.fillMaxSize().graphicsLayer { alpha = visibility },
                    contentAlignment = Alignment.Center,
                ) {
                    LiveBar(
                        cards = shown,
                        state = state,
                        glass = glass,
                        onRemove = {},
                        onSettings = {},
                        onSurfaceMoved = { bounds, corner ->
                            bar = bounds
                            radius = with(zoomed) { corner.toPx() }
                        },
                    )
                }
                AlwaysOnDisplay()
            }
        }
    }

    @Composable
    private fun Wallpaper(modifier: Modifier) {
        val image = remember(wallpaper) { wallpaper?.asImageBitmap() }
        if (image != null) {
            Image(image, contentDescription = null, modifier, contentScale = ContentScale.Crop)
        } else {
            val scheme = MaterialTheme.colorScheme
            Box(
                modifier.background(
                    Brush.linearGradient(listOf(scheme.primaryContainer, scheme.tertiaryContainer))
                )
            )
        }
    }

    @Composable
    private fun AlwaysOnDisplay() {
        val current = aod
        var last by remember { mutableStateOf<Aod?>(null) }
        val pill = remember { Animatable(0f) }
        val fade = MaterialTheme.motionScheme.slowEffectsSpec<Float>()
        LaunchedEffect(current) {
            if (current == null) return@LaunchedEffect
            last = current
            pill.snapTo(if (current.isOn) 0f else 1f)
            delay(AOD_CHANGE_MS)
            pill.animateTo(if (current.isOn) 1f else 0f, fade)
            delay(AOD_MS)
            aod = null
        }
        val darkness by
            animateFloatAsState(if (current != null) 1f else 0f, fade, label = "darkness")
        if (darkness <= 0f) return
        Box(
            Modifier.fillMaxSize().graphicsLayer { alpha = darkness }.background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.graphicsLayer { alpha = pill.value }) {
                last?.let { AodLiveBar(it.card, alerts = emptyList(), actions = NoActions) }
            }
        }
    }

    private object NoActions : AodLiveBarActions {
        override fun openNotifications() {}

        override fun clearAlert(key: String) = false

        override fun putBackAlert(key: String) {}

        override fun turnAlerts(steps: Int) {}

        override fun holdAlert(isHeld: Boolean) {}
    }

    companion object {
        /** How much of the width of the lock screen is visible. */
        const val SHOWN_WIDTH_DP = 340f
        private const val MAX_ZOOM = 1.6f
        private const val CORNER_DP = 28f
        private const val BLUR_DP = 24f
        private const val CARD_MS = 3000L
        /** Until a card that was turned off is out of sight. */
        private const val TURN_MS = 450L
        private const val AOD_CHANGE_MS = 700L
        private const val AOD_MS = 1600L
    }
}
