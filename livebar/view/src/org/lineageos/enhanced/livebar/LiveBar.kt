/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package org.lineageos.enhanced.livebar

import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.launch

/** Survives new content. The owner calls [collapse] when the lock screen goes away. */
@Stable
class LiveBarState {
    enum class Mode {
        Pill,
        Expanded,
        Options,
    }

    var mode by mutableStateOf(Mode.Pill)

    /** The card in front, or null for the most important one. */
    internal var frontKey by mutableStateOf<String?>(null)

    /** The card that the owner is about to take away. */
    internal var leaving by mutableStateOf<String?>(null)

    /** The card that the owner wants to see. */
    internal var requested by mutableStateOf<String?>(null)

    /** The last charger that was welcomed with an animation. */
    internal var welcomed = 0L

    /** Whether the owner should show the notifications above the bar. */
    val showsNotifications
        get() = expandedKey == NotificationsCard.KEY

    /** The card that is expanded, if any. */
    val expandedKey
        get() = if (mode == Mode.Expanded) frontKey else null

    /** Brings a card to the front, such as the notifications when a new one arrives. */
    fun show(key: String) {
        if (mode == Mode.Pill) frontKey = key
    }

    /** Expands a card, such as the notifications after a tap on the always-on display. */
    fun open(key: String) {
        frontKey = key
        mode = Mode.Expanded
    }

    fun collapse() {
        mode = Mode.Pill
    }

    /** Turns to the next card before the owner takes this one away. */
    fun putAway(key: String) {
        leaving = key
    }

    /** Turns the pill to a card that it has. */
    fun turnTo(key: String) {
        requested = key
    }

    /** Starts over with the most important card. */
    fun reset() {
        collapse()
        frontKey = null
    }
}

object LiveBarDefaults {
    val PillWidth = 240.dp
    val PillHeight = 58.dp
    val ExpandedMaxHeight = 548.dp
    /** Room under the pill for the edges of the cards behind it. */
    val StackHeight = 10.dp
    /** The distance of the notifications from the edges of the screen. */
    val SideMargin = 16.dp
    internal val CardRadius = 32.dp
    internal val StackStep = 5.dp
    internal val StackInset = 14.dp
    internal val Travel = 72.dp
    internal const val CARD_WIDTH = 0.885f
}

/**
 * A pill with the most important card in front and the edges of the others below it. Swipe up for
 * the next card, tap to expand, press and hold for options, swipe down to close.
 *
 * Give it the full width of the screen. [glass] is set while something blurs what is behind
 * [onSurfaceMoved], which reports the bounds of the colored surface and its corner radius, and
 * behind [onClearAllMoved], which reports those of the round button beside it and how visible it
 * is. [wallpaperText] is for what stands directly on the wallpaper. The cover shrinks to keep
 * everything within [maxExpandedHeight], so that it ends below the clock. [torch] draws the torch
 * with the slider for its brightness. An open list of notifications stays open for [onRemove],
 * which can swipe them out before it closes the list. While the phone wakes up, [awake] goes from 0,
 * which is the look of [AodLiveBar], to 1. The pill then grows out of the card of an [alert].
 */
@Composable
fun LiveBar(
    cards: List<LiveBarCard>,
    state: LiveBarState,
    glass: LiveBarGlass?,
    onRemove: (LiveBarCard) -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
    wallpaperText: Color = Color.White,
    maxExpandedHeight: Dp = LiveBarDefaults.ExpandedMaxHeight,
    onSurfaceMoved: (Rect, Dp) -> Unit = { _, _ -> },
    onClearAllMoved: (Rect, Float) -> Unit = { _, _ -> },
    torch: @Composable (ControlLevel) -> Unit = {},
    awake: () -> Float = { 1f },
    alert: AodAlertPlace? = null,
) {
    if (cards.isEmpty()) return
    CompositionLocalProvider(LocalLiveBarGlass provides glass, LocalTorch provides torch) {
        Bar(
            cards,
            state,
            onRemove,
            onSettings,
            modifier,
            wallpaperText,
            maxExpandedHeight,
            onSurfaceMoved,
            onClearAllMoved,
            awake,
            alert,
        )
    }
}

@Composable
private fun Bar(
    cards: List<LiveBarCard>,
    state: LiveBarState,
    onRemove: (LiveBarCard) -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier,
    wallpaperText: Color,
    maxExpandedHeight: Dp,
    onSurfaceMoved: (Rect, Dp) -> Unit,
    onClearAllMoved: (Rect, Float) -> Unit,
    awake: () -> Float,
    alert: AodAlertPlace?,
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    // Something more important arrived, such as a call.
    val first = cards.first().key
    LaunchedEffect(first) { if (state.mode == LiveBarState.Mode.Pill) state.frontKey = null }
    val gone = state.frontKey != null && cards.none { it.key == state.frontKey }
    LaunchedEffect(gone) {
        if (gone) {
            state.frontKey = null
            state.collapse()
        }
    }
    val front = cards.indexOfFirst { it.key == state.frontKey }.coerceAtLeast(0)
    val card = cards[front]
    // An open card stays in front, whatever arrives meanwhile.
    LaunchedEffect(state.mode) {
        // Unless the owner opened another one since this was drawn.
        if (state.mode != LiveBarState.Mode.Pill && state.frontKey == null) state.frontKey = card.key
    }
    fun cardAt(steps: Int) = cards[(front + steps).mod(cards.size)]

    val motion = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val expansion by
        animateFloatAsState(
            // The notifications open above the bar, which stays a pill.
            if (state.mode == LiveBarState.Mode.Expanded && card !is NotificationsCard) 1f else 0f,
            motion,
            label = "expansion",
        )
    val options by
        animateFloatAsState(if (state.mode == LiveBarState.Mode.Options) 1f else 0f, motion, label = "options")

    // The pill makes room for the button to clear all notifications. It starts in the middle, where
    // the one of the always-on display was.
    var isShown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { isShown = true }
    val hasClearAll = state.showsNotifications && card is NotificationsCard && card.clearable
    val aside by
        animateFloatAsState(if (isShown && hasClearAll) 1f else 0f, motion, label = "aside")

    val isWaking by remember(awake) { derivedStateOf { awake() < 1f } }

    // From -1 (the card before) to 1 (the next card) while a finger or a spring moves the stack.
    val swipe = remember { Animatable(0f) }
    val currentCards by rememberUpdatedState(cards)
    fun turn(steps: Int) {
        scope.launch {
            swipe.animateTo(steps.toFloat(), motion)
            // Looked up now: the cards and the one in front change while this function stays.
            val from = currentCards.indexOfFirst { it.key == state.frontKey }.coerceAtLeast(0)
            state.frontKey = currentCards[(from + steps).mod(currentCards.size)].key
            swipe.snapTo(0f)
        }
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
    }

    // A card that comes on its own, from wherever it is in the stack.
    var coming by remember { mutableStateOf<String?>(null) }
    suspend fun turnTo(key: String) {
        coming = key
        try {
            swipe.animateTo(1f, motion)
            state.frontKey = key
            swipe.snapTo(0f)
        } finally {
            coming = null
        }
    }

    LaunchedEffect(state.leaving) {
        val isInFront = state.leaving == card.key && state.mode == LiveBarState.Mode.Pill
        if (isInFront && cards.size > 1) turnTo(cardAt(1).key)
        state.leaving = null
    }

    LaunchedEffect(state.requested) {
        val key = state.requested ?: return@LaunchedEffect
        val isBehind = key != card.key && cards.any { it.key == key }
        if (isBehind && state.mode == LiveBarState.Mode.Pill) turnTo(key)
        state.requested = null
    }

    // A new charger brings its card to the front for as long as the pill fills.
    val fill = remember { ChargeFill() }
    val connectedAt = cards.firstNotNullOfOrNull { it as? ChargingCard }?.connectedAt ?: 0L
    LaunchedEffect(connectedAt) {
        if (connectedAt == 0L || connectedAt == state.welcomed) return@LaunchedEffect
        state.welcomed = connectedAt
        // The screen can turn on much later.
        val isNew = SystemClock.elapsedRealtime() - connectedAt < WELCOME_MS
        if (!isNew || state.mode != LiveBarState.Mode.Pill) return@LaunchedEffect
        val before = card.key
        fill.play { if (before != ChargingCard.KEY) turnTo(ChargingCard.KEY) }
        val isUntouched =
            state.mode == LiveBarState.Mode.Pill &&
                state.frontKey == ChargingCard.KEY &&
                swipe.value == 0f
        if (before != ChargingCard.KEY && isUntouched) {
            val back = currentCards.firstOrNull { it.key == before } ?: currentCards.first()
            if (back.key != ChargingCard.KEY) turnTo(back.key)
        }
    }
    fill.Waves()

    val swipes =
        Modifier.pointerInput(cards.size > 1, state.mode) {
            val travel = LiveBarDefaults.Travel.toPx()
            if (state.mode != LiveBarState.Mode.Pill) {
                var total = 0f
                detectVerticalDragGestures(onDragStart = { total = 0f }) { change, amount ->
                    change.consume()
                    total += amount
                    if (total > travel / 3) state.collapse()
                }
            } else if (cards.size > 1) {
                val velocity = VelocityTracker()
                var moved = 0f
                detectVerticalDragGestures(
                    onDragStart = {
                        velocity.resetTracking()
                        moved = 0f
                    },
                    onDragCancel = { scope.launch { swipe.animateTo(0f, motion) } },
                    onDragEnd = {
                        val speed = -velocity.calculateVelocity().y
                        val flung = abs(speed) > travel * 4 && sign(speed) == sign(moved)
                        if (flung || abs(moved) > 0.4f) {
                            turn(if (moved > 0) 1 else -1)
                        } else {
                            scope.launch { swipe.animateTo(0f, motion) }
                        }
                    },
                ) { change, amount ->
                    change.consume()
                    velocity.addPointerInputChange(change)
                    moved = (moved - amount / travel).coerceIn(-1f, 1f)
                    scope.launch { swipe.snapTo(moved) }
                }
            }
        }

    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
        val cardWidth = minOf(maxWidth * LiveBarDefaults.CARD_WIDTH, 420.dp)
        val pillWidth = minOf(LiveBarDefaults.PillWidth, cardWidth)
        val open = maxOf(expansion, options)
        val alertOpen = if (alert != null) alert.open * (1f - awake()) else 0f
        val width = lerp(pillWidth, cardWidth, maxOf(open, alertOpen))
        val height =
            lerp(
                lerp(
                    lerp(LiveBarDefaults.PillHeight, card.expandedHeight, expansion),
                    OptionsHeight,
                    options,
                ),
                alert?.height ?: 0.dp,
                alertOpen,
            )
        val radius =
            lerp(
                LiveBarDefaults.PillHeight / 2,
                LiveBarDefaults.CardRadius,
                maxOf(open, alertOpen),
            )
        val shape = RoundedCornerShape(radius.coerceAtLeast(0.dp))
        val shift = -((maxWidth - width) / 2 - LiveBarDefaults.SideMargin) * aside
        val stack = Modifier.offset(x = shift).padding(bottom = LiveBarDefaults.StackHeight)

        if (aside > 0f) {
            val shown = ((aside - 0.4f) / 0.6f).coerceIn(0f, 1f)
            val scale = 0.8f + 0.2f * aside
            var place by remember { mutableStateOf(Rect.Zero) }
            val inset =
                with(LocalDensity.current) { (LiveBarDefaults.PillHeight - ClearAllHeight).toPx() / 2 }
            SideEffect {
                // It grows from the middle of its right edge.
                val halfHeight = (place.height / 2 - inset) * scale
                val left = place.right - place.width * scale
                val middle = place.center.y
                onClearAllMoved(
                    Rect(left, middle - halfHeight, place.right, middle + halfHeight),
                    if (place.isEmpty) 0f else shown,
                )
            }
            DisposableEffect(Unit) { onDispose { onClearAllMoved(Rect.Zero, 0f) } }
            ClearAllButton(
                enabled = state.showsNotifications,
                Modifier.align(Alignment.BottomEnd)
                    .padding(end = LiveBarDefaults.SideMargin, bottom = LiveBarDefaults.StackHeight)
                    .height(LiveBarDefaults.PillHeight)
                    .onGloballyPositioned { place = it.boundsInRoot() }
                    .graphicsLayer {
                        alpha = shown * awake()
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(1f, 0.5f)
                    },
            ) {
                onRemove(card)
            }
        }

        for (depth in minOf(cards.size - 1, 2) downTo 1) {
            StackEdge(cardAt(depth), depth, pillWidth, shift) {
                (1f - open * 3f).coerceIn(0f, 1f) * awake()
            }
        }

        val music = card as? MusicCard
        if (music != null && expansion > 0f) {
            BigArtwork(music, expansion, cardWidth, pillWidth, height, maxExpandedHeight, wallpaperText, stack)
        }

        Box(
            stack
                .size(width, height)
                .onGloballyPositioned { onSurfaceMoved(it.boundsInRoot(), radius) }
                .then(swipes)
        ) {
            if (open < 0.02f && swipe.value != 0f) {
                val moved = swipe.value
                val next =
                    cards.firstOrNull { it.key == coming } ?: cardAt(if (moved > 0) 1 else -1)
                Pill(next, state = null, haptics = null, Modifier.fillMaxSize().graphicsLayer {
                    val behind = 1f - abs(moved)
                    alpha = abs(moved)
                    if (moved > 0) {
                        scaleX = 1f - 0.1f * behind
                        scaleY = scaleX
                        translationY = LiveBarDefaults.StackStep.toPx() * behind
                    } else {
                        translationY = -LiveBarDefaults.Travel.toPx() * behind
                    }
                })
            }
            Box(
                Modifier.fillMaxSize()
                    .graphicsLayer {
                        val moved = swipe.value
                        alpha = 1f - abs(moved)
                        if (moved > 0) {
                            translationY = -LiveBarDefaults.Travel.toPx() * moved
                        } else {
                            scaleX = 1f + 0.1f * moved
                            scaleY = scaleX
                        }
                    }
                    .clip(shape)
                    // The options can cover the clock, which must not shine through.
                    .background(surfaceColor(card, solid = options))
                    .then(
                        if (card is ChargingCard && open < 0.5f) {
                            fill.behind(card.level, card.colors().accent)
                        } else {
                            Modifier
                        }
                    )
                    .drawBehind { drawRect(Color.Black, alpha = 1f - awake()) }
            ) {
                if (open < 0.5f) {
                    Pill(
                        card,
                        state,
                        haptics,
                        Modifier.align(Alignment.Center)
                            .size(pillWidth, LiveBarDefaults.PillHeight)
                            .graphicsLayer {
                                alpha = (1f - open * 3f).coerceIn(0f, 1f)
                                // Something else comes after what was there has faded out.
                                if (card !is NotificationsCard || alert != null) {
                                    alpha *= ((awake() - 0.4f) / 0.6f).coerceIn(0f, 1f)
                                }
                            },
                        ownSurface = false,
                        hideArtwork = expansion > 0f,
                        boltScale = { fill.boltScale },
                        awake = awake,
                    )
                }
                val faded = ((open - 0.4f) / 0.6f).coerceIn(0f, 1f)
                if (expansion > 0.4f) {
                    Box(Modifier.fillMaxSize().graphicsLayer { alpha = faded }) {
                        ExpandedCard(card, Modifier.expandedClicks(card, state))
                    }
                }
                if (options > 0.4f) {
                    Box(Modifier.fillMaxSize().graphicsLayer { alpha = faded }) {
                        OptionsCard(
                            card,
                            onRemove = {
                                state.collapse()
                                onRemove(card)
                            },
                            onSettings = {
                                state.collapse()
                                onSettings()
                            },
                        )
                    }
                }
                if (isWaking) {
                    val notifications = cards.firstNotNullOfOrNull { it as? NotificationsCard }
                    Box(
                        // The symbol in a card that shrinks is not cut off.
                        Modifier.align(Alignment.TopStart)
                            .wrapContentSize(Alignment.TopStart, unbounded = true)
                            .graphicsLayer { alpha = (1f - awake() * 2.5f).coerceIn(0f, 1f) }
                    ) {
                        if (alert != null) AlertContent(alert.alert, Modifier.width(cardWidth))
                        else if (card !is NotificationsCard && notifications != null) {
                            AodPill(notifications)
                        }
                    }
                    Box(
                        Modifier.fillMaxSize()
                            .graphicsLayer { alpha = 1f - awake() }
                            .border(1.dp, Color.White, shape)
                    )
                }
            }
        }
    }
}

/** What an expanded card opens when touched outside of its buttons. */
@Composable
private fun Modifier.expandedClicks(card: LiveBarCard, state: LiveBarState): Modifier {
    val haptics = LocalHapticFeedback.current
    return combinedClickable(
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
        onClickLabel = stringResource(R.string.livebar_open),
        onLongClickLabel = stringResource(R.string.livebar_options),
        onLongClick = {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            state.mode = LiveBarState.Mode.Options
        },
        onClick = { card.onOpen?.invoke() ?: state.collapse() },
    )
}

/** The visible edge of a card behind the pill. */
@Composable
private fun StackEdge(
    card: LiveBarCard,
    depth: Int,
    pillWidth: Dp,
    shift: Dp,
    shown: () -> Float,
) {
    val color by animateColorAsState(card.colors().edge, label = "edge")
    val inset = LiveBarDefaults.StackInset * depth
    Box(
        Modifier.offset(x = shift, y = -LiveBarDefaults.StackHeight + LiveBarDefaults.StackStep * depth)
            .size(pillWidth - inset * 2, LiveBarDefaults.PillHeight / 2)
            .graphicsLayer {
                alpha = shown() * (if (depth == 1) 0.8f else 0.45f)
                // Only the edge, so that nothing shines through the glass.
                clip = true
                this.shape = BottomEdge(LiveBarDefaults.StackStep.toPx())
                transformOrigin = TransformOrigin(0.5f, 1f)
            }
            .background(
                color,
                RoundedCornerShape(
                    bottomStart = LiveBarDefaults.PillHeight / 2,
                    bottomEnd = LiveBarDefaults.PillHeight / 2,
                ),
            )
    )
}

/** Glass while there is a blur behind it, unless it has to be [solid]. */
@Composable
internal fun surfaceColor(card: LiveBarCard, solid: Float = 0f): Color {
    val colors = card.colors()
    val spec = MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
    val glass by animateColorAsState(colors.glass, spec, label = "glass")
    val surface by animateColorAsState(colors.surface, spec, label = "surface")
    return lerp(glass, surface, solid.coerceIn(0f, 1f))
}

internal val OptionsHeight = 168.dp

/** Longer after connecting a charger, there is no animation. */
private const val WELCOME_MS = 3000L

private val LiveBarCard.expandedHeight: Dp
    get() =
        when (this) {
            is MusicCard -> 152.dp
            is LiveCard -> if (progress != null) 112.dp else 88.dp
            is ChargingCard -> 112.dp
            is ControlCard -> if (level != null) 288.dp else 88.dp
            is NotificationsCard -> LiveBarDefaults.PillHeight
        }
