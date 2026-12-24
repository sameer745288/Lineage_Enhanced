/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.livebar

import android.graphics.drawable.Drawable
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.util.lerp
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** A notification that lights up the always-on display. */
@Immutable
data class AodAlert(
    val key: String,
    val icon: Drawable?,
    val appName: String,
    val title: String,
    val text: String,
    val clearable: Boolean,
)

/** What a touch does. The touchscreen only works while a notification lights up the display. */
interface AodLiveBarActions {
    /** Turns the screen on and shows the notifications on the lock screen. */
    fun openNotifications()

    /** Returns whether it was cleared, and not only brushed in a pocket. */
    fun clearAlert(key: String): Boolean

    /** Ends the alert. The notification stays. */
    fun putBackAlert(key: String)

    /** Brings the next one to the front (1) or the one before (-1). The others stay in line. */
    fun turnAlerts(steps: Int)

    /** The time of the card stops while a finger holds it. */
    fun holdAlert(isHeld: Boolean)
}

/**
 * The notifications on the always-on display, only in black and white. The pill has the size and
 * place of the one on the lock screen, which takes over when the screen turns on.
 *
 * A new notification opens the pill into a card with its text for as long as it is the first of
 * [alerts]. The next ones wait below it, only with an edge. Swipe up and down to go through them
 * like on the lock screen, and sideways to clear the one in front. Swiping down puts back a single
 * one. Give it the full width of the screen.
 */
@Composable
fun AodLiveBar(
    card: NotificationsCard?,
    alerts: List<AodAlert>,
    actions: AodLiveBarActions,
    modifier: Modifier = Modifier,
    onMoved: (Rect) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val motion = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()

    // Already swiped away, but still in the list.
    var cleared by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(alerts) { if (alerts.none { it.key == cleared }) cleared = null }
    val waiting = alerts.filter { it.key != cleared }
    val first = waiting.firstOrNull()
    val currentFirst by rememberUpdatedState(first)

    // The card on top. It stays while it closes, slides away or sinks behind the next one.
    var top by remember { mutableStateOf<AodAlert?>(null) }
    val shown = alerts.firstOrNull { it.key == top?.key } ?: top
    SideEffect { top = shown }
    val next = waiting.firstOrNull { it.key != shown?.key }

    val opening = remember { Animatable(0f) }
    // The pill comes back after its card was swiped away.
    val returning = remember { Animatable(1f) }
    // From -1 (gone to the left) to 1.
    val swipe = remember { Animatable(0f) }
    // The time of the card is over, but another one waits.
    val sinking = remember { Animatable(0f) }
    // From -1 (the card before) to 1 (the next card) while a finger or a spring moves the stack.
    val turning = remember { Animatable(0f) }
    var coming by remember { mutableStateOf<String?>(null) }
    var isLeaving by remember { mutableStateOf(false) }
    LaunchedEffect(first?.key, isLeaving) {
        if (isLeaving) return@LaunchedEffect
        // The card can be gone while a finger moves it.
        launch { swipe.animateTo(0f, motion) }
        launch { turning.animateTo(0f, motion) }
        if (first != null && top != null && first.key != top?.key && opening.value > 0f) {
            sinking.animateTo(1f, fade)
            top = currentFirst
            sinking.snapTo(0f)
        } else {
            launch { sinking.animateTo(0f, fade) }
            if (first != null) top = first
        }
        opening.animateTo(if (first != null) 1f else 0f, motion)
    }

    if (card == null && first == null && opening.value <= 0f) return
    DisposableEffect(Unit) { onDispose { onMoved(Rect.Zero) } }

    // Only the card on top can be touched, and not while it goes away.
    val current = shown?.takeIf { !isLeaving && it.key == first?.key }
    DisposableEffect(current?.key) { onDispose { actions.holdAlert(false) } }

    suspend fun clear(direction: Float) {
        val key = current?.key ?: return
        if (!actions.clearAlert(key)) {
            swipe.animateTo(0f, motion)
            return
        }
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        isLeaving = true
        cleared = key
        swipe.animateTo(direction, fade)
        val following = currentFirst
        if (following != null) {
            top = following
        } else {
            returning.snapTo(0f)
            opening.snapTo(0f)
        }
        swipe.snapTo(0f)
        isLeaving = false
        returning.animateTo(1f, fade)
    }
    val currentClear by rememberUpdatedState<suspend (Float) -> Unit> { clear(it) }

    suspend fun turn(steps: Int) {
        val target = (if (steps > 0) next else waiting.lastOrNull())?.key
        if (isLeaving || target == null || target == shown?.key) {
            turning.animateTo(0f, motion)
            return
        }
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        isLeaving = true
        coming = target
        actions.turnAlerts(steps)
        turning.animateTo(steps.toFloat(), motion)
        // The new order can take a moment to arrive.
        withTimeoutOrNull(500) { snapshotFlow { currentFirst?.key }.first { it == target } }
        currentFirst?.let { top = it }
        turning.snapTo(0f)
        coming = null
        isLeaving = false
    }
    val currentTurn by rememberUpdatedState<suspend (Int) -> Unit> { turn(it) }
    val hasOthers by rememberUpdatedState(next != null)

    val gestures =
        if (current == null) Modifier
        else
            Modifier.semantics {
                    if (current.clearable) {
                        dismiss {
                            scope.launch { currentClear(1f) }
                            true
                        }
                    }
                }
                .pointerInput(current.key) {
                    val travel = LiveBarDefaults.Travel.toPx()
                    val velocity = VelocityTracker()
                    var moved = 0f
                    detectVerticalDragGestures(
                        onDragStart = {
                            velocity.resetTracking()
                            moved = 0f
                            actions.holdAlert(true)
                        },
                        onDragCancel = {
                            actions.holdAlert(false)
                            scope.launch { turning.animateTo(0f, motion) }
                        },
                        onDragEnd = {
                            actions.holdAlert(false)
                            val speed = -velocity.calculateVelocity().y
                            val flung = abs(speed) > travel * 4 && sign(speed) == sign(moved)
                            val far = flung || abs(moved) > 0.4f
                            scope.launch {
                                if (far && hasOthers) currentTurn(if (moved > 0) 1 else -1)
                                else turning.animateTo(0f, motion)
                            }
                            if (far && !hasOthers && moved < 0) actions.putBackAlert(current.key)
                        },
                    ) { change, amount ->
                        change.consume()
                        velocity.addPointerInputChange(change)
                        moved = (moved - amount / travel).coerceIn(-1f, 1f)
                        if (hasOthers) scope.launch { turning.snapTo(moved) }
                    }
                }
                .pointerInput(current.key, current.clearable) {
                    val velocity = VelocityTracker()
                    var moved = 0f
                    // One that has to stay only gives way a little.
                    val follow = if (current.clearable) 1f else 0.15f
                    detectHorizontalDragGestures(
                        onDragStart = {
                            velocity.resetTracking()
                            moved = 0f
                            actions.holdAlert(true)
                        },
                        onDragCancel = {
                            actions.holdAlert(false)
                            scope.launch { swipe.animateTo(0f, motion) }
                        },
                        onDragEnd = {
                            actions.holdAlert(false)
                            val speed = velocity.calculateVelocity().x
                            val flung =
                                abs(speed) > FLING_DP.dp.toPx() && sign(speed) == sign(moved)
                            val far = flung || abs(moved) > 0.4f
                            scope.launch {
                                if (far && current.clearable) currentClear(sign(moved))
                                else swipe.animateTo(0f, motion)
                            }
                        },
                    ) { change, amount ->
                        change.consume()
                        velocity.addPointerInputChange(change)
                        moved += amount / size.width
                        scope.launch { swipe.snapTo((moved * follow).coerceIn(-1f, 1f)) }
                    }
                }

    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
        val cardWidth = minOf(maxWidth * LiveBarDefaults.CARD_WIDTH, 420.dp)
        val pillWidth = minOf(LiveBarDefaults.PillWidth, cardWidth)
        val open = opening.value
        val radius = lerp(LiveBarDefaults.PillHeight / 2, LiveBarDefaults.CardRadius, open)
        val shape = RoundedCornerShape(radius.coerceAtLeast(0.dp))
        val behind = waiting.filter { it.key != shown?.key }
        // The next one is about to be on top.
        val isTurning = isLeaving || (first != null && first.key != shown?.key)
        for ((index, alert) in behind.withIndex().reversed()) {
            key(alert.key) {
                Edge(
                    depth = if (isTurning) index else index + 1,
                    width = lerp(pillWidth, cardWidth, open),
                    alpha = { open.coerceIn(0f, 1f) },
                )
            }
        }
        val isBefore by remember { derivedStateOf { turning.value < 0f } }
        val arriving =
            waiting.firstOrNull { it.key == coming }
                ?: if (isBefore) waiting.lastOrNull { it.key != shown?.key } else next
        if (arriving != null && open > 0f) {
            // The text of the card on top is almost gone before this one shows.
            NextCard(arriving, cardWidth, { (-turning.value).coerceIn(0f, 1f) }) {
                maxOf(
                        abs(swipe.value),
                        sinking.value * 2f - 1f,
                        abs(turning.value) * 1.5f - 0.5f,
                    )
                    .coerceIn(0f, 1f)
            }
        }
        Layout(
            content = {
                Box(Modifier.graphicsLayer { alpha = (1f - open * 3f).coerceIn(0f, 1f) }) {
                    if (card != null && open < 0.5f) PillContent(card)
                }
                Box(Modifier.graphicsLayer { alpha = ((open - 0.4f) / 0.6f).coerceIn(0f, 1f) }) {
                    if (shown != null && open > 0f) {
                        // Only new text in the same card changes its height smoothly.
                        key(shown.key) { AlertContent(shown, Modifier.animateContentSize()) }
                    }
                }
            },
            modifier =
                Modifier.padding(bottom = LiveBarDefaults.StackHeight)
                    .onGloballyPositioned { onMoved(it.boundsInRoot()) }
                    .then(gestures)
                    .graphicsLayer {
                        val way = (size.width + this@BoxWithConstraints.maxWidth.toPx()) / 2
                        translationX = swipe.value * way
                        val turned = turning.value
                        translationY =
                            LiveBarDefaults.StackHeight.toPx() * sinking.value -
                                LiveBarDefaults.Travel.toPx() * turned.coerceAtLeast(0f)
                        scaleX = 1f + 0.1f * turned.coerceIn(-1f, 0f)
                        scaleY = scaleX
                        transformOrigin = TransformOrigin(0.5f, 1f)
                        alpha =
                            (1f - abs(swipe.value)) *
                                (1f - sinking.value * 2f).coerceIn(0f, 1f) *
                                (1f - abs(turned) * 1.5f).coerceIn(0f, 1f) *
                                if (card == null) (open * 3f).coerceIn(0f, 1f) else returning.value
                    }
                    .clip(shape)
                    .background(Color.Black)
                    .border(1.dp, Color.White, shape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClickLabel = stringResource(R.string.livebar_expand),
                        onClick = actions::openNotifications,
                    ),
        ) { (pill, alertCard), _ ->
            val pillHeight = LiveBarDefaults.PillHeight.roundToPx()
            val openWidth = cardWidth.roundToPx()
            // As tall as its text.
            val alertPlaceable =
                alertCard.measure(Constraints(minWidth = openWidth, maxWidth = openWidth))
            val pillPlaceable =
                pill.measure(Constraints.fixed(pillWidth.roundToPx(), pillHeight))
            val width = lerp(pillPlaceable.width, openWidth, open)
            val height = lerp(pillHeight, maxOf(alertPlaceable.height, pillHeight), open)
            layout(width, height) {
                pillPlaceable.place(
                    (width - pillPlaceable.width) / 2,
                    (height - pillPlaceable.height) / 2,
                )
                alertPlaceable.place(
                    (width - alertPlaceable.width) / 2,
                    (height - alertPlaceable.height) / 2,
                )
            }
        }
    }
}

/** The lower edge of a card that waits. A new one comes out from below the card on top. */
@Composable
private fun Edge(depth: Int, width: Dp, alpha: () -> Float) {
    val place = remember { Animatable(0f) }
    val motion = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(depth) { place.animateTo(depth.toFloat(), motion) }
    val shape =
        RoundedCornerShape(
            bottomStart = LiveBarDefaults.CardRadius,
            bottomEnd = LiveBarDefaults.CardRadius,
        )
    Box(
        Modifier.offset(
                y = -LiveBarDefaults.StackHeight + LiveBarDefaults.StackStep * place.value
            )
            .size(width - LiveBarDefaults.StackInset * 2 * place.value, LiveBarDefaults.CardRadius)
            .graphicsLayer {
                this.alpha = alpha() * (place.value * 2f).coerceIn(0f, 1f)
                clip = true
                this.shape = BottomEdge(LiveBarDefaults.StackStep.toPx())
            }
            .border(1.dp, Color.White, shape)
    )
}

/**
 * Comes forward while the card on top goes away, or down from above when it was the one before.
 * [fallen] goes from 0 to 1 then.
 */
@Composable
private fun NextCard(alert: AodAlert, width: Dp, fallen: () -> Float, shown: () -> Float) {
    val shape = RoundedCornerShape(LiveBarDefaults.CardRadius)
    Box(
        Modifier.padding(bottom = LiveBarDefaults.StackHeight)
            .width(width)
            .graphicsLayer {
                alpha = shown()
                if (fallen() > 0f) {
                    translationY = -LiveBarDefaults.Travel.toPx() * (1f - fallen())
                } else {
                    scaleX = 0.9f + 0.1f * shown()
                    scaleY = scaleX
                }
                transformOrigin = TransformOrigin(0.5f, 1f)
            }
            .clip(shape)
            .background(Color.Black)
            .border(1.dp, Color.White, shape)
    ) {
        AlertContent(alert)
    }
}

@Composable
private fun PillContent(card: NotificationsCard) {
    Row(
        Modifier.size(LiveBarDefaults.PillWidth, LiveBarDefaults.PillHeight)
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        card.icons.take(3).forEach { DrawableIcon(it, Color.White, Modifier.size(18.dp)) }
        Column(Modifier.weight(1f).padding(start = 4.dp)) {
            Text(
                pluralStringResource(R.plurals.livebar_notifications, card.count, card.count),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                card.appNames.joinToString(),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

@Composable
private fun AlertContent(alert: AodAlert, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier.size(40.dp).border(1.dp, Color.White, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            alert.icon?.let { DrawableIcon(it, Color.White, Modifier.size(20.dp)) }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (alert.appName != alert.title) {
                Text(
                    alert.appName,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            Text(
                alert.title,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium,
            )
            if (alert.text.isNotEmpty()) {
                Text(
                    alert.text,
                    color = Color.White,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/** Per second. */
private const val FLING_DP = 500
