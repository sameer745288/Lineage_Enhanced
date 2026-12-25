/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package org.lineageos.enhanced.livebar

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import kotlin.math.abs
import kotlinx.coroutines.launch

/** Survives new content. The owner calls [close] for a touch outside of the island. */
@Stable
class LiveIslandState {
    var isOpen by mutableStateOf(false)

    /** The card in the pill, or null for the most important one. */
    internal var frontKey by mutableStateOf<String?>(null)

    /** What was there when the user swiped past the last card. Null while the island is in view. */
    private var left by mutableStateOf<Set<String>?>(null)

    val isAway
        get() = left != null

    fun open(key: String) {
        frontKey = key
        isOpen = true
    }

    fun close() {
        isOpen = false
    }

    /** Stays away if it is. */
    fun reset() {
        close()
        frontKey = null
    }

    /** Takes what ended off the list, so that it brings the island back when it starts again. */
    fun keep(running: Set<String>) {
        left = left?.intersect(running)
    }

    /** One further in [keys], or one back. After the last one and before the first one is nothing. */
    internal fun turn(keys: List<String>, current: String, isForward: Boolean) {
        val next =
            when {
                !isAway -> keys.indexOf(current) + if (isForward) 1 else -1
                isForward -> 0
                else -> keys.lastIndex
            }
        if (next in keys.indices) comeBack(keys[next])
        else {
            left = keys.toSet()
            reset()
        }
    }

    internal fun comeBack(key: String) {
        left = null
        frontKey = key
    }

    internal fun isNew(key: String) = left?.contains(key) == false
}

/** The hole of a camera in the middle of the upper edge, from the top of the island's window. */
data class CameraHole(val center: Dp, val size: Dp)

object LiveIslandDefaults {
    val Height = 34.dp
    /** The widest text in the pill. */
    val MaxText = 58.dp
    val SideMargin = 12.dp
    val MaxWidth = 420.dp
    internal val Icon = 24.dp
    internal val Inset = 5.dp
    /** Between the camera and what is beside it. */
    internal val CameraGap = 7.dp
    internal val BubbleGap = 6.dp
    /** Between the island and the icons of the status bar. */
    internal val IconMargin = 4.dp
    internal val OpenRadius = 34.dp
    /** Around the camera, where a swipe brings the island back. */
    internal val AwayWidth = 100.dp
}

/**
 * A black pill that grows out of the [camera] while there is a card, with the most important one in
 * it and the next one in a circle beside it. Tap to open, swipe up to hide the card with [onHide] or
 * to close the open one. Swipe sideways for the next card or the one before. Past the last one the
 * island goes away, until the next swipe or until there is something new.
 *
 * Give it the full width of the screen. [onMoved] reports the bounds that take touches: the pill or
 * the open card, and the circle, which are empty while there is nothing. While the island is away it
 * is the place for the swipe. [onRoomChanged] reports how
 * much room the pill and the circle need around the camera, once for every change.
 */
@Composable
fun LiveIsland(
    cards: List<LiveBarCard>,
    state: LiveIslandState,
    camera: CameraHole,
    onHide: (LiveBarCard) -> Unit,
    modifier: Modifier = Modifier,
    onMoved: (Rect, Rect) -> Unit = { _, _ -> },
    onRoomChanged: (Dp) -> Unit = {},
    torch: @Composable (ControlLevel) -> Unit = {},
) {
    // The last one stays while the pill goes back into the camera.
    var last by remember { mutableStateOf<LiveBarCard?>(null) }
    val front = cards.firstOrNull { it.key == state.frontKey } ?: cards.firstOrNull()
    val isAway = state.isAway && front != null
    val card = front.takeUnless { isAway }
    val new = cards.firstOrNull { state.isNew(it.key) }?.key
    LaunchedEffect(new) { if (new != null) state.comeBack(new) }
    if (card != null) last = card
    val shown by
        animateFloatAsState(
            if (card != null) 1f else 0f,
            MaterialTheme.motionScheme.defaultSpatialSpec(),
            label = "shown",
        )
    val current = card ?: last ?: front
    LaunchedEffect(card == null) {
        if (card == null) {
            state.reset()
            onRoomChanged(0.dp)
        }
    }
    if (current == null || (card == null && !isAway && shown < 0.01f)) {
        LaunchedEffect(Unit) { onMoved(Rect.Zero, Rect.Zero) }
        return
    }
    // Always dark, because it belongs to the camera.
    MaterialTheme(colorScheme = dynamicDarkColorScheme(LocalContext.current)) {
        CompositionLocalProvider(LocalOnIsland provides true, LocalTorch provides torch) {
            Island(cards, current, state, camera, { shown }, onHide, modifier, onMoved, onRoomChanged)
        }
    }
}

@Composable
private fun Island(
    cards: List<LiveBarCard>,
    card: LiveBarCard,
    state: LiveIslandState,
    camera: CameraHole,
    shown: () -> Float,
    onHide: (LiveBarCard) -> Unit,
    modifier: Modifier,
    onMoved: (Rect, Rect) -> Unit,
    onRoomChanged: (Dp) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val motion = MaterialTheme.motionScheme
    val isAway = state.isAway
    // Something more important arrived, such as a call.
    val first = cards.firstOrNull()?.key
    LaunchedEffect(first) { if (!state.isOpen) state.frontKey = null }
    // What was open has ended.
    val isGone = state.isOpen && cards.none { it.key == state.frontKey }
    LaunchedEffect(isGone) { if (isGone) state.reset() }

    val open by
        animateFloatAsState(if (state.isOpen && !isGone) 1f else 0f, motion.defaultSpatialSpec(), label = "open")
    // From its content once that is there, which can be higher with larger text.
    var contentHeight by remember(card.key) { mutableIntStateOf(0) }
    val openHeight by
        animateDpAsState(
            if (contentHeight == 0) card.islandHeight
            else with(LocalDensity.current) { contentHeight.toDp() },
            motion.defaultSpatialSpec(),
            label = "height",
        )
    var textWidth by remember { mutableIntStateOf(0) }
    val sideWidth = maxOf(LiveIslandDefaults.Icon, with(LocalDensity.current) { textWidth.toDp() })
    val gap = camera.size + LiveIslandDefaults.CameraGap * 2
    val side by
        animateDpAsState(
            sideWidth,
            // Without a bounce, or the pill stretches with every swipe.
            spring(stiffness = SETTLE_STIFFNESS),
            label = "side",
        )
    // The one after it. The last one is alone.
    val second =
        if (isAway || cards.none { it.key == card.key }) null
        else cards.getOrNull(cards.indexOfFirst { it.key == card.key } + 1)
    var lastSecond by remember { mutableStateOf(second) }
    if (second != null) lastSecond = second
    val bubble by
        animateFloatAsState(
            if (second != null && !state.isOpen) 1f else 0f,
            motion.defaultSpatialSpec(),
            label = "bubble",
        )

    // As much on the other side of the camera, which stays in the middle.
    val besides = if (second == null) 0.dp else LiveIslandDefaults.Height + LiveIslandDefaults.BubbleGap
    val room = gap + (sideWidth + LiveIslandDefaults.Inset * 2 + besides + LiveIslandDefaults.IconMargin) * 2
    val needsRoom = cards.isNotEmpty() && !isAway
    LaunchedEffect(room, needsRoom) { if (needsRoom) onRoomChanged(room) }

    var body by remember { mutableStateOf(Rect.Zero) }
    var circle by remember { mutableStateOf(Rect.Zero) }
    var away by remember { mutableStateOf(Rect.Zero) }
    fun report() {
        if (isAway) onMoved(away, Rect.Zero)
        else onMoved(body, if (second != null && !state.isOpen) circle else Rect.Zero)
    }
    LaunchedEffect(second != null, state.isOpen, isAway) { report() }

    // The pill gives way to the finger a little.
    val drag = remember { Animatable(0f) }
    val lift = remember { Animatable(0f) }
    val currentCard by rememberUpdatedState(card)
    val currentKeys by rememberUpdatedState(cards.map { it.key })
    val isRtl by rememberUpdatedState(LocalLayoutDirection.current == LayoutDirection.Rtl)

    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val visible = shown()
        val pillHeight = lerp(camera.size, LiveIslandDefaults.Height, visible).coerceAtLeast(0.dp)
        val pillWidth =
            lerp(camera.size, gap + (side + LiveIslandDefaults.Inset * 2) * 2, visible).coerceAtLeast(0.dp)
        val cardWidth = minOf(maxWidth - LiveIslandDefaults.SideMargin * 2, LiveIslandDefaults.MaxWidth)
        val width = lerp(pillWidth, cardWidth, open)
        val height = lerp(pillHeight, openHeight, open)
        val radius = lerp(pillHeight / 2, LiveIslandDefaults.OpenRadius, open).coerceAtLeast(0.dp)
        val shape = RoundedCornerShape(radius)
        val top = camera.center - pillHeight / 2

        if (bubble > 0.01f) {
            lastSecond?.let { other ->
                val apart = (pillWidth + LiveIslandDefaults.Height) / 2 + LiveIslandDefaults.BubbleGap
                Box(
                    Modifier.offset(x = lerp(0.dp, apart, bubble), y = top)
                        .size(LiveIslandDefaults.Height)
                        .onGloballyPositioned {
                            circle = it.boundsInRoot()
                            report()
                        }
                        .graphicsLayer {
                            scaleX = lerpFloat(0.5f, 1f, bubble) * visible
                            scaleY = scaleX
                        }
                        .background(Color.Black, CircleShape)
                        .combinedClickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClickLabel = stringResource(R.string.livebar_expand),
                        ) {
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            state.frontKey = other.key
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    CardContent(other) { IslandIcon(other) }
                }
            }
        }

        val clicks =
            Modifier.combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel =
                    stringResource(if (state.isOpen) R.string.livebar_open else R.string.livebar_expand),
                onLongClick = {
                    if (!state.isOpen) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        state.open(currentCard.key)
                    }
                },
                onClick = {
                    if (state.isOpen) {
                        currentCard.onOpen?.invoke()
                        state.close()
                    } else {
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        state.open(currentCard.key)
                    }
                },
            )
        val swipes =
            Modifier.pointerInput(state.isOpen) {
                val far = SwipeDistance.toPx()
                val reach = FollowDistance.toPx()
                var moved = Offset.Zero
                fun settle() {
                    scope.launch { drag.animateTo(0f, spring(stiffness = SETTLE_STIFFNESS)) }
                    scope.launch { lift.animateTo(0f, spring(stiffness = SETTLE_STIFFNESS)) }
                }
                detectDragGestures(
                    onDragStart = { moved = Offset.Zero },
                    onDragCancel = { settle() },
                    onDragEnd = {
                        val isSideways = abs(moved.x) > abs(moved.y)
                        if (state.isOpen) {
                            if (!isSideways && moved.y < -far) state.close()
                        } else if (isSideways && abs(moved.x) > far) {
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            state.turn(currentKeys, currentCard.key, (moved.x < 0) != isRtl)
                        } else if (!isSideways && moved.y < -far / 2 && !state.isAway) {
                            onHide(currentCard)
                        }
                        settle()
                    },
                ) { change, amount ->
                    change.consume()
                    moved += amount
                    val isSideways = abs(moved.x) > abs(moved.y)
                    scope.launch { drag.snapTo(if (isSideways && !state.isOpen) follow(moved.x, reach) else 0f) }
                    scope.launch { lift.snapTo(if (isSideways) 0f else follow(moved.y.coerceAtMost(0f), reach)) }
                }
            }

        if (isAway) {
            Box(
                Modifier.offset(y = camera.center - LiveIslandDefaults.Height / 2)
                    .size(LiveIslandDefaults.AwayWidth, LiveIslandDefaults.Height)
                    .onGloballyPositioned {
                        away = it.boundsInRoot()
                        report()
                    }
                    .then(swipes)
            )
            if (visible < 0.01f) return@BoxWithConstraints
        }

        Box(
            Modifier.offset(y = top)
                .size(width, height.coerceAtLeast(0.dp))
                .onGloballyPositioned {
                    body = it.boundsInRoot()
                    report()
                }
                .graphicsLayer {
                    translationX = drag.value
                    translationY = lift.value
                }
                .clip(shape)
                .background(Color.Black)
                // Only the open card needs an edge: it can lie on a black app.
                .border(1.dp, Color.White.copy(alpha = 0.12f * open.coerceIn(0f, 1f)), shape)
                .then(swipes)
                .then(clicks)
        ) {
            if (open < 0.4f) {
                AnimatedContent(
                    card,
                    Modifier.align(Alignment.TopCenter)
                        .requiredWidth(pillWidth)
                        .height(pillHeight)
                        .graphicsLayer {
                            alpha = (1f - open * 3f).coerceIn(0f, 1f) * ((visible - 0.5f) * 2f).coerceIn(0f, 1f)
                        },
                    transitionSpec = {
                        (fadeIn(tween(220, 60)) + scaleIn(tween(220, 60), 0.7f)) togetherWith
                            (fadeOut(tween(120)) + scaleOut(tween(120), 0.7f))
                    },
                    contentAlignment = Alignment.Center,
                    contentKey = { it.key },
                    label = "card",
                ) { shownCard ->
                    CardContent(shownCard) {
                        IslandPill(shownCard, if (shownCard.key == card.key) ({ textWidth = it }) else ({}))
                    }
                }
            }
            if (open > 0.3f) {
                Box(
                    Modifier.align(Alignment.TopCenter)
                        .requiredWidth(cardWidth)
                        .wrapContentHeight(Alignment.Top, unbounded = true)
                        .onSizeChanged { contentHeight = it.height }
                        .graphicsLayer { alpha = ((open - 0.4f) / 0.6f).coerceIn(0f, 1f) }
                        .padding(vertical = CardPadding)
                ) {
                    if (card is MusicCard) CardContent(card) { IslandMusic(card) }
                    else {
                        Box(Modifier.padding(horizontal = CardPadding - OwnSidePadding)) {
                            ExpandedCard(card, Modifier)
                        }
                    }
                }
            }
        }
    }
}

/** Beside the camera: what it is on the left and how far it is on the right. */
@Composable
private fun IslandPill(card: LiveBarCard, onTextWidth: (Int) -> Unit) {
    Row(
        Modifier.fillMaxSize().padding(horizontal = LiveIslandDefaults.Inset),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IslandIcon(card)
        Box(
            Modifier.wrapContentWidth(Alignment.End, unbounded = true)
                .widthIn(max = LiveIslandDefaults.MaxText)
                .onSizeChanged { onTextWidth(it.width) },
            contentAlignment = Alignment.CenterEnd,
        ) {
            IslandStatus(card)
        }
    }
}

@Composable
private fun IslandIcon(card: LiveBarCard) {
    val size = LiveIslandDefaults.Icon
    when (card) {
        is MusicCard -> Artwork(card, Modifier.size(size).clip(CircleShape))
        is LiveCard -> IconCircle(card.icon, size)
        is ChargingCard -> BoltCircle(size)
        is ControlCard -> IconCircle(card.icon, size)
        is NotificationsCard -> IconCircle(card.icons.firstOrNull(), size)
    }
}

@Composable
private fun IslandStatus(card: LiveBarCard) {
    val accent = LocalCardColors.current.accent
    when (card) {
        is MusicCard -> MusicWaves(card.playing, accent, Modifier.padding(end = 4.dp))
        is LiveCard -> {
            val time = card.timer?.let { timeText(it) } ?: card.shortText
            when {
                time != null -> IslandText(time, accent)
                card.progress == null -> IslandText(card.title, accent)
                card.progress < 0f -> CircularProgressIndicator(RingSize, accent, 3.dp)
                else ->
                    CircularProgressIndicator(
                        progress = { card.progress.coerceIn(0f, 1f) },
                        modifier = RingSize,
                        color = accent,
                        strokeWidth = 3.dp,
                        trackColor = LocalCardColors.current.tonal,
                    )
            }
        }
        is ChargingCard -> IslandText(stringResource(R.string.livebar_percent, card.level), accent)
        is ControlCard ->
            if (card.kind == ControlCard.Kind.Recording) RecordingDot()
            else IslandText(card.time ?: card.shortText ?: card.text, accent)
        is NotificationsCard -> IslandText(card.count.toString(), accent)
    }
}

@Composable
private fun IslandText(text: String, color: Color) =
    Line(text, MaterialTheme.typography.labelLargeEmphasized, color, Modifier.padding(end = 4.dp))

/** Moves while the music plays and lies flat while it is paused. */
@Composable
private fun MusicWaves(playing: Boolean, color: Color, modifier: Modifier) {
    val height by animateFloatAsState(if (playing) 1f else 0f, tween(400), label = "playing")
    val waves = rememberInfiniteTransition(label = "waves")
    val bars = BarTimes.map { time ->
        waves.animateFloat(
            0.25f,
            1f,
            infiniteRepeatable(tween(time, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "bar",
        )
    }
    Spacer(
        modifier.size(20.dp, 18.dp).drawBehind {
            val width = 3.dp.toPx()
            val step = (size.width - width) / (bars.size - 1)
            bars.forEachIndexed { index, bar ->
                val barHeight = lerpFloat(width, size.height * bar.value, height).coerceAtLeast(width)
                drawRoundRect(
                    color,
                    Offset(step * index, (size.height - barHeight) / 2),
                    Size(width, barHeight),
                    CornerRadius(width / 2),
                )
            }
        }
    )
}

@Composable
private fun RecordingDot() {
    val alpha by
        rememberInfiniteTransition(label = "recording")
            .animateFloat(1f, 0.35f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "dot")
    Spacer(
        Modifier.padding(horizontal = 6.dp)
            .size(12.dp)
            .graphicsLayer { this.alpha = alpha }
            .background(RecordingRed, CircleShape)
    )
}

/** The cover fills the corner beside the camera, the title stands below it. */
@Composable
private fun IslandMusic(card: MusicCard) {
    val type = MaterialTheme.typography
    Column(Modifier.fillMaxWidth().padding(horizontal = CardPadding)) {
        Row(Modifier.fillMaxWidth().height(64.dp), verticalAlignment = Alignment.Bottom) {
            Artwork(card, Modifier.size(64.dp).clip(RoundedCornerShape(CoverRadius)))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Line(card.title, type.titleMediumEmphasized)
                Line(card.artist, type.bodyMedium, color = LocalCardColors.current.softText)
            }
            Spacer(Modifier.width(14.dp))
            Box(Modifier.height(44.dp), Alignment.Center) {
                MusicWaves(card.playing, LocalCardColors.current.accent, Modifier)
            }
        }
        card.position?.takeIf { it.duration > 0 }?.let {
            Spacer(Modifier.height(14.dp))
            SeekBar(card, it, LocalCardColors.current.accent)
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth().height(48.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Their symbols, not their touch areas, line up with the cover and the waves.
            Box(Modifier.offset(x = -ButtonInset)) { ExtraButton(card.startAction) }
            PlainButton(R.drawable.livebar_previous, R.string.livebar_previous, card.onPrevious, DpSize(48.dp, 48.dp), 28.dp)
            PlayPause(card, DpSize(72.dp, 48.dp), 28.dp)
            PlainButton(R.drawable.livebar_next, R.string.livebar_next, card.onNext, DpSize(48.dp, 48.dp), 28.dp)
            Box(Modifier.offset(x = ButtonInset)) { ExtraButton(card.endAction) }
        }
    }
}

internal val LocalOnIsland = staticCompositionLocalOf { false }

/** Black like the camera. The covers and the wallpaper only color what is on it. */
@Composable
internal fun LiveBarCard.islandColors(): CardColors {
    val scheme = MaterialTheme.colorScheme
    val media = (this as? MusicCard)?.colors
    return CardColors(
        surface = Color.Black,
        glass = Color.Black,
        text = Color.White,
        softText = Color.White.copy(alpha = 0.72f),
        accent = media?.primary ?: scheme.primary,
        onAccent = media?.onPrimary ?: scheme.onPrimary,
        tonal = Color.White.copy(alpha = 0.16f),
        onTonal = Color.White,
        edge = media?.primary ?: scheme.secondary,
    )
}

private fun lerpFloat(from: Float, to: Float, fraction: Float) = from + (to - from) * fraction

/** With text of the usual size. */
private val LiveBarCard.islandHeight: Dp
    get() =
        when (this) {
            is MusicCard -> 220.dp
            is LiveCard -> if (progress != null) 114.dp else 96.dp
            is ChargingCard -> 114.dp
            is ControlCard -> if (level != null) 292.dp else 96.dp
            is NotificationsCard -> LiveIslandDefaults.Height
        }

/** Around the content of every open card. */
private val CardPadding = 24.dp
/** What the cards of the Live Bar bring along. */
private val OwnSidePadding = 20.dp
private val CoverRadius = 16.dp
private val ButtonInset = 12.dp
private val SwipeDistance = 28.dp
private val RingSize = Modifier.padding(end = 1.dp).size(22.dp)
private val BarTimes = listOf(420, 560, 380, 500)
private val RecordingRed = Color(0xFFFF5449)
/** How far the pill gives way at most. */
private val FollowDistance = 5.dp
private const val SETTLE_STIFFNESS = 700f

/** Less and less with the distance of the finger, never more than [reach]. */
private fun follow(moved: Float, reach: Float) = reach * moved / (abs(moved) + reach * 4)
