/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package org.lineageos.enhanced.livebar

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import kotlin.math.abs
import kotlin.math.sign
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

    /** To one of the [keys], or to the nothing after the last one and before the first one. */
    internal fun turnTo(keys: List<String>, key: String?) {
        if (key != null) comeBack(key)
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
    /** A thumb draws a curve, so a swipe does not have to be exactly sideways. */
    fun isSideways(x: Float, y: Float) = abs(x) > abs(y) * 0.7f

    /** Around the pill and the circle, where a touch still counts. */
    val TouchMargin = 8.dp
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
            // The place without a card has a movement of its own.
            if (front != null) 1f else 0f,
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

/**
 * What is in the pill and how far it has turned. A finger or a spring moves [swipe] from 0 to 1 (the
 * next card) or to -1 (the one before). After the last card and before the first one is a place
 * without a card, whose key is null.
 */
@Stable
private class IslandPager(front: String?) {
    var front by mutableStateOf(front)
        private set

    var swipe by mutableFloatStateOf(0f)

    var isDragged = false
        private set

    /** Cards per second, for the spring after the finger. */
    private var speed = 0f
    /** Where the finger turned it to, or 0. */
    private var direction = 0
    /** Changes with every finger that lets go. */
    var releases by mutableIntStateOf(0)
        private set

    /** Where the spring brings it, if that is not a neighbour. */
    private var coming by mutableStateOf<Place?>(null)
    /** The direction and the place that the spring moves to. */
    private var settling: Pair<Int, String?>? = null
    /** Only the last one of the springs may still move it. */
    private var movement = 0

    private class Place(val key: String?)

    fun neighbour(keys: List<String>, steps: Int): String? {
        val places = keys + null
        return places[(places.indexOf(front) + steps).mod(places.size)]
    }

    /** What comes into view at the moment. */
    fun target(keys: List<String>): String? {
        val place = coming
        return if (place != null) place.key else neighbour(keys, if (swipe < 0f) -1 else 1)
    }

    /** The finger takes over, also while the spring still moves. */
    fun grab() {
        movement++
        arrive()
        isDragged = true
    }

    fun release(speed: Float, direction: Int) {
        this.speed = speed
        this.direction = direction
        isDragged = false
        releases++
    }

    /** Counts the last turn as done. Nothing moves by that. */
    private fun arrive() {
        val (steps, key) = settling ?: return
        settling = null
        coming = null
        front = key
        swipe = (swipe - steps).coerceIn(-1f, 1f)
    }

    suspend fun turnTo(key: String?, keys: List<String>) {
        val mine = ++movement
        val start = speed
        val toward = direction
        speed = 0f
        direction = 0
        if (settling != null && settling?.second != key) arrive()
        val steps =
            if (key == front) {
                settling = null
                coming = null
                0
            } else {
                val near = if (toward != 0) toward else if (swipe < 0f) -1 else 1
                listOf(near, -near).firstOrNull { neighbour(keys, it) == key }
                    ?: 1.also { coming = Place(key) }
            }
        if (steps != 0) settling = steps to key
        // Without a bounce, or the pill stretches with every swipe.
        val turn = spring(stiffness = SETTLE_STIFFNESS, visibilityThreshold = 0.002f)
        // A quick swipe would still carry it beyond its place.
        val way = minOf(swipe, steps.toFloat())..maxOf(swipe, steps.toFloat())
        animate(swipe, steps.toFloat(), start, turn) { value, _ ->
            if (mine == movement) swipe = value.coerceIn(way)
        }
        if (mine == movement) arrive()
    }

    /** Without an animation, below an open card. */
    fun jumpTo(key: String?) {
        movement++
        settling = null
        coming = null
        front = key
        swipe = 0f
        speed = 0f
        direction = 0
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
    val density = LocalDensity.current
    val motion = MaterialTheme.motionScheme
    val isAway = state.isAway
    // Something more important arrived, such as a call.
    val first = cards.firstOrNull()?.key
    LaunchedEffect(first) { if (!state.isOpen) state.frontKey = null }
    // What was open has ended.
    val isGone = state.isOpen && cards.none { it.key == state.frontKey }
    LaunchedEffect(isGone) { if (isGone) state.reset() }

    // Cards that ended are still there until the next one has come into view.
    val known = remember { mutableMapOf<String, LiveBarCard>() }
    known[card.key] = card
    cards.forEach { known[it.key] = it }
    val keys = cards.map { it.key }
    val currentKeys by rememberUpdatedState(keys)

    val wanted = if (isAway) null else card.key
    val pager = remember { IslandPager(wanted) }
    LaunchedEffect(wanted, pager.releases, state.isOpen) {
        if (state.isOpen) pager.jumpTo(wanted)
        else if (!pager.isDragged) pager.turnTo(wanted, currentKeys)
    }
    val front = pager.front?.let { known[it] }
    val currentFront by rememberUpdatedState(front)
    // Most of the time nothing moves, and only one card has to be there.
    val isTurning by remember { derivedStateOf { pager.swipe != 0f } }
    val target by remember { derivedStateOf { if (isTurning) pager.target(currentKeys) else null } }
    val arriving = target?.let { known[it] }
    val turned = { abs(pager.swipe) }

    val opening =
        animateFloatAsState(if (state.isOpen && !isGone) 1f else 0f, motion.defaultSpatialSpec(), label = "open")
    val open = { opening.value }
    val showsPill by remember { derivedStateOf { opening.value < 0.4f } }
    val showsCard by remember { derivedStateOf { opening.value > 0.3f } }
    // From its content once that is there, which can be higher with larger text.
    var contentHeight by remember(card.key) { mutableIntStateOf(0) }
    val openHeight =
        animateDpAsState(
            if (contentHeight == 0) card.islandHeight else with(density) { contentHeight.toDp() },
            motion.defaultSpatialSpec(),
            label = "height",
        )

    /** The width of the text of every card beside the camera. */
    val texts = remember { mutableStateMapOf<String, Int>() }
    val gap = camera.size + LiveIslandDefaults.CameraGap * 2
    fun sideOf(key: String) =
        maxOf(LiveIslandDefaults.Icon, with(density) { (texts[key] ?: 0).toDp() })
    fun widthFor(side: Dp) = gap + (side + LiveIslandDefaults.Inset * 2) * 2
    // Longer text in the same card, such as from 9:59 to 10:00.
    val frontSide =
        key(front?.key) {
            animateDpAsState(front?.let { sideOf(it.key) } ?: 0.dp, spring(stiffness = SETTLE_STIFFNESS), label = "side")
        }

    // From 0 (only the camera) to 1. Nothing is there beside the last card.
    fun presence(): Float {
        val from = if (front != null) 1f else 0f
        val to = if (!isTurning) from else if (arriving != null) 1f else 0f
        return shown() * lerpFloat(from, to, turned())
    }
    fun pillHeight() = lerp(camera.size, LiveIslandDefaults.Height, presence()).coerceAtLeast(0.dp)
    fun pillWidth(): Dp {
        val from = front?.let { widthFor(frontSide.value) }
        val to = arriving?.let { widthFor(sideOf(it.key)) }
        val width = if (from != null && to != null) lerp(from, to, turned()) else from ?: to ?: camera.size
        return lerp(camera.size, width, presence()).coerceAtLeast(0.dp)
    }

    // The one after it. The last one is alone.
    fun after(card: LiveBarCard?) =
        cards.indexOfFirst { it.key == card?.key }.let { if (it < 0) null else cards.getOrNull(it + 1) }
    val second = after(front)
    val nextSecond = after(arriving)
    val currentSecond by rememberUpdatedState(second)
    val currentNextSecond by rememberUpdatedState(nextSecond)
    var lastSecond by remember(front?.key) { mutableStateOf(second) }
    if (second != null) lastSecond = second
    val bubble =
        key(front?.key) {
            animateFloatAsState(if (second != null) 1f else 0f, motion.defaultSpatialSpec(), label = "bubble")
        }
    // The circle leaves in the first half of a turn, and that of the next card comes in the second.
    val isHalfway by remember { derivedStateOf { turned() > 0.5f } }
    val inCircle = if (isHalfway) nextSecond else lastSecond
    fun circleSize(): Float {
        val size =
            if (isHalfway) (turned() * 2f - 1f) * if (currentNextSecond != null) 1f else 0f
            else bubble.value * (1f - turned() * 2f)
        return size * (1f - open()).coerceIn(0f, 1f) * shown()
    }

    // As much on the other side of the camera, which stays in the middle.
    val besides =
        if (after(card) == null) 0.dp else LiveIslandDefaults.Height + LiveIslandDefaults.BubbleGap
    val room =
        gap + (sideOf(card.key) + LiveIslandDefaults.Inset * 2 + besides + LiveIslandDefaults.IconMargin) * 2
    val needsRoom = cards.isNotEmpty() && !isAway
    LaunchedEffect(room, needsRoom) { if (needsRoom) onRoomChanged(room) }

    var body by remember { mutableStateOf(Rect.Zero) }
    var circle by remember { mutableStateOf(Rect.Zero) }
    var away by remember { mutableStateOf(Rect.Zero) }
    fun report() {
        if (state.isAway) onMoved(away, Rect.Zero)
        else onMoved(body, if (currentSecond != null && !state.isOpen) circle else Rect.Zero)
    }
    LaunchedEffect(second != null, state.isOpen, isAway, isTurning) { report() }

    // The pill gives way to a finger that moves up.
    val lift = remember { Animatable(0f) }
    val isRtl by rememberUpdatedState(LocalLayoutDirection.current == LayoutDirection.Rtl)
    val currentHide by rememberUpdatedState(onHide)

    // On something that stays where it is, or its own movement would count as one of the finger.
    val swipes =
        Modifier.pointerInput(Unit) {
            val travel = SwipeTravel.toPx()
            val reach = FollowDistance.toPx()
            val velocity = VelocityTracker()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                velocity.resetTracking()
                velocity.addPointerInputChange(down)
                var beyond = Offset.Zero
                val start =
                    awaitTouchSlopOrCancellation(down.id) { change, over ->
                        change.consume()
                        beyond = over
                    } ?: return@awaitEachGesture
                // Short, fast swipes have little more than this one.
                velocity.addPointerInputChange(start)
                val way = start.position - down.position
                val wasOpen = state.isOpen
                val isSideways = LiveIslandDefaults.isSideways(way.x, way.y)
                val forward = if (isRtl) 1f else -1f
                var moved = if (isSideways) beyond.x else beyond.y
                var origin = 0f
                var last = start
                val isTurn = isSideways && !wasOpen
                if (isTurn) {
                    pager.grab()
                    origin = pager.swipe
                }
                fun follow() {
                    if (isTurn) {
                        pager.swipe = (origin + moved * forward / travel).coerceIn(-1f, 1f)
                    } else if (!isSideways) {
                        val to = reach * moved.coerceAtMost(0f) / (abs(moved) + reach * 4)
                        scope.launch { lift.snapTo(to) }
                    }
                }
                follow()
                val isDone =
                    drag(start.id) { change ->
                        val by = change.positionChange()
                        change.consume()
                        velocity.addPointerInputChange(change)
                        last = change
                        moved += if (isSideways) by.x else by.y
                        follow()
                    }
                // The tracker finds no speed in the few points of a very short swipe.
                val time = last.uptimeMillis - down.uptimeMillis
                val average = (last.position - down.position) * (1000f / time.coerceAtLeast(1))
                val tracked = velocity.calculateVelocity()
                val flung = if (time < SHORT_MS) average else Offset(tracked.x, tracked.y)
                if (isTurn) {
                    val pace = flung.x * forward / travel
                    // Only what this finger did. The turn before may still have been on its way.
                    val toward = sign(moved * forward)
                    val isFling = abs(pace) > FLING
                    val isFar = pager.swipe * toward > TURN_AT
                    val turns = isDone && if (isFling) sign(pace) == toward else isFar
                    if (turns) {
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        state.turnTo(currentKeys, pager.neighbour(currentKeys, toward.toInt()))
                    }
                    pager.release(
                        if (isDone) pace.coerceIn(-MAX_PACE, MAX_PACE) else 0f,
                        if (turns) toward.toInt() else 0,
                    )
                } else if (!isSideways) {
                    val isUp = moved < -HideDistance.toPx() || flung.y < -HideSpeed.toPx()
                    if (isDone && isUp && moved < 0f) {
                        if (wasOpen) state.close()
                        else if (!state.isAway) currentFront?.let { currentHide(it) }
                    }
                    scope.launch { lift.animateTo(0f, spring(stiffness = SETTLE_STIFFNESS)) }
                }
            }
        }

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .heightIn(min = camera.center + LiveIslandDefaults.Height / 2 + LiveIslandDefaults.TouchMargin)
            .then(swipes),
        contentAlignment = Alignment.TopCenter,
    ) {
        val cardWidth = minOf(maxWidth - LiveIslandDefaults.SideMargin * 2, LiveIslandDefaults.MaxWidth)
        fun radius() = lerp(pillHeight() / 2, LiveIslandDefaults.OpenRadius, open()).coerceAtLeast(0.dp)
        fun Density.top() = (camera.center - pillHeight() / 2).roundToPx()

        if (inCircle != null) {
            Box(
                Modifier.offset {
                        val apart = (pillWidth() + LiveIslandDefaults.Height) / 2 + LiveIslandDefaults.BubbleGap
                        IntOffset(
                            lerp(0.dp, apart, circleSize()).roundToPx(),
                            (camera.center - LiveIslandDefaults.Height / 2).roundToPx() - TouchMarginPx,
                        )
                    }
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClickLabel = stringResource(R.string.livebar_expand),
                    ) {
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        state.frontKey = inCircle.key
                    }
                    .padding(LiveIslandDefaults.TouchMargin)
                    .size(LiveIslandDefaults.Height)
                    .onGloballyPositioned {
                        circle = it.boundsInRoot()
                        report()
                    }
                    .graphicsLayer {
                        val size = circleSize()
                        scaleX = lerpFloat(0.5f, 1f, size)
                        scaleY = scaleX
                        alpha = (size * 3f).coerceIn(0f, 1f)
                    }
                    .background(Color.Black, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                CardContent(inCircle) { IslandIcon(inCircle) }
            }
        }

        val clicks =
            Modifier.combinedClickable(
                enabled = !isAway,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel =
                    stringResource(if (state.isOpen) R.string.livebar_open else R.string.livebar_expand),
                onLongClick = {
                    if (!state.isOpen) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        state.open(card.key)
                    }
                },
                onClick = {
                    if (state.isOpen) {
                        card.onOpen?.invoke()
                        state.close()
                    } else {
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        state.open(card.key)
                    }
                },
            )

        if (isAway) {
            Spacer(
                Modifier.offset(y = camera.center - LiveIslandDefaults.Height / 2)
                    .size(LiveIslandDefaults.AwayWidth, LiveIslandDefaults.Height)
                    .onGloballyPositioned {
                        away = it.boundsInRoot()
                        report()
                    }
            )
        }

        Box(
            Modifier.offset { IntOffset(0, top() - TouchMarginPx) }
                .then(clicks)
                .padding(LiveIslandDefaults.TouchMargin)
                .layout { measurable, _ ->
                    val width = lerp(pillWidth(), cardWidth, open()).coerceAtLeast(0.dp).roundToPx()
                    val height = lerp(pillHeight(), openHeight.value, open()).coerceAtLeast(0.dp).roundToPx()
                    val placeable = measurable.measure(Constraints.fixed(width, height))
                    layout(width, height) { placeable.place(0, 0) }
                }
                .onGloballyPositioned {
                    body = it.boundsInRoot()
                    report()
                }
                .graphicsLayer {
                    translationY = lift.value
                    alpha = if (presence() < 0.01f) 0f else 1f
                    clip = true
                    shape = RoundedCornerShape(radius())
                }
                .background(Color.Black)
                .drawWithContent {
                    drawContent()
                    // Only the open card needs an edge: it can lie on a black app.
                    val edge = Color.White.copy(alpha = 0.12f * open().coerceIn(0f, 1f))
                    if (edge.alpha > 0f) {
                        val line = 1.dp.toPx()
                        drawRoundRect(
                            edge,
                            Offset(line / 2, line / 2),
                            Size(size.width - line, size.height - line),
                            CornerRadius(radius().toPx() - line / 2),
                            Stroke(line),
                        )
                    }
                }
        ) {
            val pillAlpha = {
                (1f - open() * 3f).coerceIn(0f, 1f) * ((presence() - 0.5f) * 2f).coerceIn(0f, 1f)
            }
            if (showsPill) {
                for (shownCard in listOfNotNull(front, arriving).distinctBy { it.key }) {
                    val isFront = shownCard.key == front?.key
                    key(shownCard.key) {
                        Box(
                            Modifier.align(Alignment.TopCenter)
                                .requiredWidth(widthFor(sideOf(shownCard.key)))
                                .requiredHeight(LiveIslandDefaults.Height)
                                .graphicsLayer {
                                    // With the finger, out on one side and in from the other.
                                    val at = pager.swipe
                                    val from = if (isFront) at else at - sign(at)
                                    translationX = from * SwipeTravel.toPx() * if (isRtl) 1f else -1f
                                    // In the middle of the pill while that grows out of the camera.
                                    translationY = (pillHeight() - LiveIslandDefaults.Height).toPx() / 2
                                    alpha = pillAlpha() * (1f - abs(from) * 1.6f).coerceIn(0f, 1f)
                                }
                        ) {
                            CardContent(shownCard) {
                                IslandPill(shownCard) { texts[shownCard.key] = it }
                            }
                        }
                    }
                }
            }
            if (showsCard) {
                if (card is MusicCard) {
                    ArtworkReflection(
                        card.artwork,
                        Modifier.matchParentSize().graphicsLayer {
                            alpha = ((open() - 0.3f) / 0.7f).coerceIn(0f, 1f)
                        },
                    )
                }
                Box(
                    Modifier.align(Alignment.TopCenter)
                        .requiredWidth(cardWidth)
                        .wrapContentHeight(Alignment.Top, unbounded = true)
                        .onSizeChanged { contentHeight = it.height }
                        .graphicsLayer { alpha = ((open() - 0.4f) / 0.6f).coerceIn(0f, 1f) }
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

private val Density.TouchMarginPx
    get() = LiveIslandDefaults.TouchMargin.roundToPx()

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
/** From one card to the next. The cards move exactly as far as the finger. */
private val SwipeTravel = 72.dp
/** How far a finger has to turn them, unless it is faster. */
private const val TURN_AT = 0.3f
/** Cards per second. */
private const val FLING = 1.5f
private const val MAX_PACE = 12f
private const val SHORT_MS = 120
private val HideDistance = 14.dp
/** Per second. */
private val HideSpeed = 300.dp
private val RingSize = Modifier.padding(end = 1.dp).size(22.dp)
private val BarTimes = listOf(420, 560, 380, 500)
private val RecordingRed = Color(0xFFFF5449)
/** How far the pill gives way at most. */
private val FollowDistance = 5.dp
private const val SETTLE_STIFFNESS = 700f
