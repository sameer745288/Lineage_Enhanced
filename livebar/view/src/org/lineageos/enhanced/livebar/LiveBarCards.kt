/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package org.lineageos.enhanced.livebar

import android.graphics.drawable.Drawable
import android.os.SystemClock
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import kotlinx.coroutines.delay

private val type
    @Composable get() = MaterialTheme.typography

private val PillArtwork = 42.dp
internal val ClearAllHeight = 48.dp
private val PillInset = 8.dp

/** From the edge of the always-on pill to the middle of its first symbol. */
internal val AodPillSymbol = PillInset + 16.dp + 3.dp

/** The small form. Without [state], it is only a picture of a card that slides in. */
@Composable
internal fun Pill(
    card: LiveBarCard,
    state: LiveBarState?,
    haptics: HapticFeedback?,
    modifier: Modifier,
    ownSurface: Boolean = true,
    hideArtwork: Boolean = false,
    boltScale: () -> Float = { 1f },
    awake: () -> Float = { 1f },
) {
    val surface =
        if (ownSurface) Modifier.clip(CircleShape).background(surfaceColor(card))
        else Modifier
    val clicks =
        if (state == null) Modifier
        else
            Modifier.combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = stringResource(R.string.livebar_expand),
                onLongClickLabel = stringResource(R.string.livebar_options),
                onLongClick = {
                    haptics?.performHapticFeedback(HapticFeedbackType.LongPress)
                    state.mode = LiveBarState.Mode.Options
                },
                onClick = {
                    state.mode =
                        if (state.mode == LiveBarState.Mode.Expanded) LiveBarState.Mode.Pill
                        else LiveBarState.Mode.Expanded
                },
            )
    CardContent(card) {
        Row(
            modifier.then(surface).then(clicks).padding(horizontal = PillInset),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (card) {
                is MusicCard -> MusicPill(card, hideArtwork)
                is LiveCard -> {
                    IconCircle(card.icon, 36.dp)
                    Spacer(Modifier.width(10.dp))
                    val time = card.timer?.let { timeText(it) }
                    BigAndSmall(time ?: card.title, if (time != null) card.title else card.text, time != null)
                }
                is ChargingCard -> {
                    BoltCircle(36.dp, boltScale)
                    Spacer(Modifier.width(10.dp))
                    BigAndSmall(stringResource(R.string.livebar_percent, card.level), card.status(), true)
                }
                is NotificationsCard -> NotificationsPill(card, state?.showsNotifications == true, awake)
                is ControlCard -> ControlPill(card)
            }
        }
    }
}

/** Gives everything inside the colors of [card]. */
@Composable
internal fun CardContent(card: LiveBarCard, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalCardColors provides card.colors(),
        // The buttons are as large as the design has them.
        LocalMinimumInteractiveComponentSize provides 0.dp,
        content = content,
    )
}

/** The pill of the always-on display, in white on black. [first] is the alpha of its first symbol. */
@Composable
internal fun AodPill(card: NotificationsCard, first: () -> Float = { 1f }) {
    CardContent(card) {
        Row(
            Modifier.size(LiveBarDefaults.PillWidth, LiveBarDefaults.PillHeight)
                .padding(horizontal = PillInset),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NotificationsPill(card, open = false, awake = { 0f }, isStill = true, first)
        }
    }
}

/**
 * While the phone wakes up, [awake] goes from 0 to 1: symbols side by side move together and get
 * their circles. Nothing in it moves by itself if it [isStill].
 */
@Composable
private fun RowScope.NotificationsPill(
    card: NotificationsCard,
    open: Boolean,
    awake: () -> Float,
    isStill: Boolean = false,
    first: () -> Float = { 1f },
) {
    val colors = LocalCardColors.current
    val count = card.icons.take(3).size
    Box(Modifier.width(32.dp + 16.dp * (count - 1).coerceAtLeast(0))) {
        // The newest one lies on top.
        for (index in (0 until count).reversed()) {
            WakingIcon(
                card,
                index,
                awake,
                Modifier.offset(x = 16.dp * index).size(32.dp).graphicsLayer {
                    translationX = (3.dp + 10.dp * index).toPx() * (1f - awake())
                    if (index == 0) alpha = first()
                },
            )
        }
    }
    Spacer(Modifier.width(10.dp))
    Column(
        Modifier.weight(1f).graphicsLayer {
            translationX = (10.dp * count - 12.dp).toPx() * (1f - awake())
        }
    ) {
        WakingLine(
            pluralStringResource(R.plurals.livebar_notifications, card.count, card.count),
            type.titleSmallEmphasized,
            isStill,
        ) {
            lerp(Color.White, colors.text, awake())
        }
        WakingLine(card.appNames.joinToString(), type.labelSmall, isStill) {
            lerp(Color.White, colors.softText, awake())
        }
    }
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "arrow")
    Icon(
        painterResource(R.drawable.livebar_expand),
        contentDescription = null,
        tint = LocalCardColors.current.softText,
        modifier = Modifier.padding(start = 4.dp, end = 6.dp).size(22.dp).graphicsLayer {
            rotationZ = turn
            alpha = awake()
        },
    )
}

@Composable
private fun WakingLine(text: String, style: TextStyle, isStill: Boolean, color: () -> Color) {
    BasicText(
        text,
        if (isStill) Modifier else Modifier.basicMarquee(),
        style.copy(fontFeatureSettings = "tnum"),
        overflow = if (isStill) TextOverflow.Ellipsis else TextOverflow.Clip,
        maxLines = 1,
        color = color,
    )
}

/** The symbol of a notification. Its circle or the icon of its app grows over it. */
@Composable
private fun WakingIcon(card: NotificationsCard, index: Int, awake: () -> Float, modifier: Modifier) {
    val colors = LocalCardColors.current
    Box(modifier, contentAlignment = Alignment.Center) {
        card.icons.getOrNull(index)?.let {
            // Not behind the whole circle, whose edge would get a white line.
            val isCovered by remember(awake) { derivedStateOf { awake() > 0.9f } }
            if (!isCovered) DrawableIcon(it, Color.White, Modifier.size(18.dp))
        }
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer {
                    clip = true
                    shape = GrowingCircle(awake())
                }
                .background(colors.surface, CircleShape)
                .padding(1.5.dp)
        ) {
            NotificationIcon(card, index, 29.dp)
        }
    }
}

@Composable
private fun MusicPill(card: MusicCard, hideArtwork: Boolean) {
    Artwork(card, Modifier.size(PillArtwork).graphicsLayer { alpha = if (hideArtwork) 0f else 1f }.clip(CircleShape))
    Column(
        Modifier.fillMaxWidth().padding(start = 8.dp, end = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val line = if (card.artist.isEmpty()) card.title else "${card.title} \u2022 ${card.artist}"
        Line(line, type.labelMediumEmphasized, modifier = Modifier.fadedEdges())
        Row(
            Modifier.height(30.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlainButton(R.drawable.livebar_previous, R.string.livebar_previous, card.onPrevious, DpSize(40.dp, 30.dp))
            PlayPause(card, DpSize(48.dp, 28.dp), 20.dp)
            PlainButton(R.drawable.livebar_next, R.string.livebar_next, card.onNext, DpSize(40.dp, 30.dp))
        }
    }
}

/** Grows out of the round cover of the pill, with the title and the artist below it. */
@Composable
internal fun BigArtwork(
    card: MusicCard,
    expansion: Float,
    cardWidth: Dp,
    pillWidth: Dp,
    surfaceHeight: Dp,
    maxHeight: Dp,
    text: Color,
    modifier: Modifier,
) {
    val shown = expansion.coerceIn(0f, 1f)
    val bigSize = minOf(cardWidth, maxHeight - 152.dp - TextHeight - LiveBarDefaults.StackHeight)
    val size = lerp(PillArtwork, bigSize, expansion)
    // Distances of the center from that of the pill, and of the bottom from that of the surface.
    val x = lerp(-(pillWidth - PillArtwork) / 2 + PillInset, 0.dp, expansion)
    val bottom = lerp(PillInset, surfaceHeight + TextHeight, expansion)
    CardContent(card) {
        Box(modifier.height(surfaceHeight + TextHeight + bigSize).fillMaxWidth()) {
            Column(
                Modifier.align(Alignment.BottomCenter)
                    .padding(bottom = surfaceHeight)
                    .width(cardWidth)
                    .height(TextHeight)
                    .graphicsLayer { alpha = ((shown - 0.5f) * 2f).coerceIn(0f, 1f) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Line(card.title, type.titleLargeEmphasized, color = text)
                Spacer(Modifier.height(2.dp))
                Line(card.artist, type.bodyMedium, color = text)
            }
            val open = card.onOpen
            Artwork(
                card,
                Modifier.align(Alignment.BottomCenter)
                    .graphicsLayer { translationX = x.toPx() }
                    .padding(bottom = bottom.coerceAtLeast(0.dp))
                    .size(size)
                    .clip(RoundedCornerShape(lerp(PillArtwork / 2, LiveBarDefaults.CardRadius, shown)))
                    .then(if (open != null && expansion > 0.9f) Modifier.clickable { open() } else Modifier),
            )
        }
    }
}

private val TextHeight = 70.dp

@Composable
internal fun Artwork(card: MusicCard, modifier: Modifier) {
    if (card.artwork != null) {
        Image(card.artwork, contentDescription = null, modifier, contentScale = ContentScale.Crop)
    } else {
        val colors = card.colors()
        Box(modifier.background(colors.accent), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.livebar_music), contentDescription = null, tint = colors.onAccent)
        }
    }
}

@Composable
internal fun ExpandedCard(card: LiveBarCard, clicks: Modifier) = CardContent(card) {
    when (card) {
        is NotificationsCard -> {}
        is MusicCard -> MusicControls(card)
        is ControlCard -> WideControl(card, clicks)
        is LiveCard ->
            WideCard(clicks, card.progress) {
                IconCircle(card.icon, 48.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Line(card.title, type.titleMediumEmphasized)
                    Line(card.text.ifEmpty { card.appName.orEmpty() }, type.bodyMedium, color = LocalCardColors.current.softText)
                }
                card.timer?.let {
                    Spacer(Modifier.width(12.dp))
                    Line(timeText(it), type.headlineSmallEmphasized)
                }
            }
        is ChargingCard ->
            WideCard(clicks, card.level / 100f) {
                BoltCircle(48.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Line(
                        stringResource(if (card.level >= 100) R.string.livebar_charged else R.string.livebar_charging),
                        type.titleMediumEmphasized,
                    )
                    card.timeLeft?.let {
                        Line(stringResource(R.string.livebar_time_left, it), type.bodyMedium, color = LocalCardColors.current.softText)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Line(stringResource(R.string.livebar_percent, card.level), type.headlineSmallEmphasized)
            }
    }
}

@Composable
private fun WideCard(clicks: Modifier, progress: Float?, content: @Composable RowScope.() -> Unit) {
    val colors = LocalCardColors.current
    Column(
        Modifier.fillMaxSize().then(clicks).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, content = content)
        if (progress != null) {
            Spacer(Modifier.height(14.dp))
            if (progress < 0f) {
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.accent, trackColor = colors.tonal)
            } else {
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.accent,
                    trackColor = colors.tonal,
                )
            }
        }
    }
}

@Composable
private fun MusicControls(card: MusicCard) {
    val colors = LocalCardColors.current
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 12.dp)) {
        Row(Modifier.height(32.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painterResource(R.drawable.livebar_music),
                contentDescription = null,
                tint = colors.text,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Line(
                card.outputName ?: stringResource(R.string.livebar_this_phone),
                type.labelLarge,
                modifier = Modifier.weight(1f),
            )
            card.onOutput?.let {
                TonalButton(R.string.livebar_output, it, Modifier.height(32.dp), type.labelMedium)
            }
        }
        Spacer(Modifier.weight(1f))
        card.position?.takeIf { it.duration > 0 }?.let { SeekBar(card, it, colors.accent) }
        Spacer(Modifier.weight(1f))
        Row(
            Modifier.fillMaxWidth().height(48.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ExtraButton(card.startAction)
            PlainButton(R.drawable.livebar_previous, R.string.livebar_previous, card.onPrevious, DpSize(48.dp, 48.dp), 28.dp)
            PlayPause(card, DpSize(72.dp, 48.dp), 28.dp)
            PlainButton(R.drawable.livebar_next, R.string.livebar_next, card.onNext, DpSize(48.dp, 48.dp), 28.dp)
            ExtraButton(card.endAction)
        }
    }
}

@Composable
internal fun SeekBar(card: MusicCard, position: PlaybackPosition, accent: Color) {
    val now by rememberNow(card.playing)
    var dragged by remember { mutableFloatStateOf(-1f) }
    // Drops the finger position once the player has confirmed the new one.
    LaunchedEffect(position) { dragged = -1f }
    val fraction = if (dragged >= 0f) dragged else position.fractionAt(now)
    val seek by rememberUpdatedState(card.onSeek)
    val duration by rememberUpdatedState(position.duration)
    val label = stringResource(R.string.livebar_position)
    WavyBar(
        { fraction },
        moving = card.playing && dragged < 0f,
        accent,
        Modifier.fillMaxWidth()
            .height(20.dp)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                if (card.onSeek != null) {
                    setProgress {
                        seek?.invoke((it * duration).toLong())
                        true
                    }
                }
            }
            .pointerInput(card.onSeek != null) {
                if (seek == null) return@pointerInput
                detectTapGestures {
                    dragged = (it.x / size.width).coerceIn(0f, 1f)
                    seek?.invoke((dragged * duration).toLong())
                }
            }
            .pointerInput(card.onSeek != null) {
                if (seek == null) return@pointerInput
                detectHorizontalDragGestures(
                    onDragEnd = { seek?.invoke((dragged * duration).toLong()) },
                    onDragCancel = { dragged = -1f },
                ) { change, _ ->
                    change.consume()
                    dragged = (change.position.x / size.width).coerceIn(0f, 1f)
                }
            },
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Line(clockText((fraction * position.duration).toLong() / 1000), type.labelSmall, color = LocalCardColors.current.softText)
        Line(clockText(position.duration / 1000), type.labelSmall, color = LocalCardColors.current.softText)
    }
}

@Composable
internal fun OptionsCard(card: LiveBarCard, onRemove: () -> Unit, onSettings: () -> Unit) = CardContent(card) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            when {
                card.appIcon != null -> DrawableIcon(card.appIcon!!, null, Modifier.size(28.dp))
                card is ChargingCard -> BoltCircle(28.dp)
                card is NotificationsCard -> NotificationIcon(card, 0, 28.dp)
                card is ControlCard -> IconCircle(card.icon, 28.dp)
                else -> IconCircle((card as? LiveCard)?.icon, 28.dp)
            }
            Spacer(Modifier.width(12.dp))
            val name =
                card.appName
                    ?: when (card) {
                        is MusicCard -> card.title
                        is LiveCard -> card.title
                        is ChargingCard -> stringResource(R.string.livebar_charging)
                        is ControlCard -> card.title
                        is NotificationsCard ->
                            pluralStringResource(R.plurals.livebar_notifications, card.count, card.count)
                    }
            Line(name, type.titleMediumEmphasized)
        }
        val wide = Modifier.fillMaxWidth().height(40.dp)
        if (card !is NotificationsCard) {
            TonalButton(R.string.livebar_remove, onRemove, wide)
        } else if (card.clearable) {
            TonalButton(R.string.livebar_clear_all, onRemove, wide)
        }
        TonalButton(R.string.livebar_settings, onSettings, wide)
    }
}

/** Beside the pill while the notifications are open. Looks like the one in the shade. */
@Composable
internal fun ClearAllButton(enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val glass = LocalLiveBarGlass.current
    Box(modifier, contentAlignment = Alignment.Center) {
        Button(
            onClick = { if (enabled) onClick() },
            shapes = ButtonDefaults.shapes(),
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = glass?.surface ?: scheme.surfaceContainerHigh,
                    contentColor = scheme.onSurface,
                ),
            contentPadding = PaddingValues(horizontal = 20.dp),
            modifier = Modifier.height(ClearAllHeight),
        ) {
            Text(stringResource(R.string.livebar_clear_all), style = type.labelLargeEmphasized, maxLines = 1)
        }
    }
}

@Composable
internal fun TonalButton(
    label: Int,
    onClick: () -> Unit,
    modifier: Modifier,
    style: TextStyle = type.labelLarge,
) {
    val colors = LocalCardColors.current
    FilledTonalButton(
        onClick = onClick,
        shapes = ButtonDefaults.shapes(),
        colors =
            ButtonDefaults.filledTonalButtonColors(
                containerColor = colors.tonal,
                contentColor = colors.onTonal,
            ),
        contentPadding = PaddingValues(horizontal = 16.dp),
        modifier = modifier,
    ) {
        Text(stringResource(label), style = style, maxLines = 1)
    }
}

/** Round while paused, squarer while playing, as in the media player of Android. */
@Composable
internal fun PlayPause(card: MusicCard, size: DpSize, iconSize: Dp) {
    val colors = LocalCardColors.current
    val corner by
        animateDpAsState(
            if (card.playing) size.height * 0.33f else size.height / 2,
            MaterialTheme.motionScheme.fastSpatialSpec(),
            label = "corner",
        )
    FilledIconButton(
        onClick = { card.onPlayPause?.invoke() },
        enabled = card.onPlayPause != null,
        shape = RoundedCornerShape(corner.coerceAtLeast(0.dp)),
        colors =
            IconButtonDefaults.filledIconButtonColors(
                containerColor = colors.accent,
                contentColor = colors.onAccent,
            ),
        modifier = Modifier.size(size),
    ) {
        Icon(
            painterResource(if (card.playing) R.drawable.livebar_pause else R.drawable.livebar_play),
            contentDescription =
                stringResource(if (card.playing) R.string.livebar_pause else R.string.livebar_play),
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
internal fun PlainButton(icon: Int, label: Int, onClick: (() -> Unit)?, size: DpSize, iconSize: Dp = 22.dp) {
    IconButton(
        onClick = { onClick?.invoke() },
        enabled = onClick != null,
        colors = IconButtonDefaults.iconButtonColors(contentColor = LocalCardColors.current.text),
        modifier = Modifier.size(size),
    ) {
        Icon(
            painterResource(icon),
            contentDescription = stringResource(label),
            modifier = Modifier.size(iconSize),
        )
    }
}

/** Keeps its place when the app has no such button. */
@Composable
internal fun ExtraButton(action: MediaAction?) {
    if (action == null) {
        Spacer(Modifier.size(48.dp))
        return
    }
    IconButton(onClick = action.onClick, modifier = Modifier.size(48.dp)) {
        DrawableIcon(
            action.icon,
            LocalCardColors.current.text,
            Modifier.size(24.dp).semantics { contentDescription = action.label },
        )
    }
}

@Composable
internal fun BigAndSmall(
    big: String,
    small: String,
    short: Boolean,
    modifier: Modifier = Modifier.fillMaxWidth().padding(end = 12.dp),
) {
    Column(modifier) {
        Line(big, if (short) type.titleMediumEmphasized else type.titleSmallEmphasized)
        if (small.isNotEmpty()) Line(small, type.labelMedium, color = LocalCardColors.current.softText)
    }
}

@Composable
private fun ChargingCard.status(): String =
    when {
        level >= 100 -> stringResource(R.string.livebar_charged)
        timeLeft != null -> stringResource(R.string.livebar_time_left, timeLeft)
        else -> stringResource(R.string.livebar_charging)
    }

@Composable
internal fun BoltCircle(size: Dp, scale: () -> Float = { 1f }) {
    val colors = LocalCardColors.current
    Box(
        Modifier.size(size)
            .graphicsLayer {
                scaleX = scale()
                scaleY = scaleX
            }
            .background(colors.accent, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(R.drawable.livebar_bolt),
            contentDescription = null,
            tint = colors.onAccent,
            modifier = Modifier.size(size * 0.6f),
        )
    }
}

/** The same kind of icon as in the open list. */
@Composable
private fun NotificationIcon(card: NotificationsCard, index: Int, size: Dp) {
    val appIcon = card.appIcons.getOrNull(index)
    if (appIcon != null) {
        DrawableIcon(appIcon, null, Modifier.size(size))
    } else {
        IconCircle(card.icons.getOrNull(index), size)
    }
}

@Composable
internal fun IconCircle(icon: Drawable?, size: Dp) {
    val colors = LocalCardColors.current
    Box(Modifier.size(size).background(colors.accent, CircleShape), contentAlignment = Alignment.Center) {
        if (icon != null) DrawableIcon(icon, colors.onAccent, Modifier.size(size * 0.58f))
    }
}

@Composable
internal fun DrawableIcon(drawable: Drawable, tint: Color?, modifier: Modifier) {
    // A copy, because the size and the tint of a drawable are shared with whoever else shows it.
    val own = remember(drawable, tint) {
        (drawable.constantState?.newDrawable()?.mutate() ?: drawable).apply {
            if (tint != null) setTint(tint.toArgb())
        }
    }
    Box(
        modifier.drawBehind {
            drawIntoCanvas {
                own.setBounds(0, 0, size.width.toInt(), size.height.toInt())
                own.draw(it.nativeCanvas)
            }
        }
    )
}

@Composable
internal fun timeText(timer: LiveTimer): String {
    val now by rememberNow(true)
    return timer.textAt(now)
}

@Composable
internal fun Line(
    text: String,
    style: TextStyle,
    color: Color = LocalCardColors.current.text,
    modifier: Modifier = Modifier,
) {
    Text(
        text,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Clip,
        // Digits of equal width, so that a running time does not wobble.
        style = style.copy(fontFeatureSettings = "tnum"),
        modifier = modifier.basicMarquee(),
    )
}

/** The time of SystemClock.elapsedRealtime, updated twice a second while [running]. */
@Composable
private fun rememberNow(running: Boolean): State<Long> {
    val now = remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(running) {
        now.longValue = SystemClock.elapsedRealtime()
        while (running) {
            delay(500)
            now.longValue = SystemClock.elapsedRealtime()
        }
    }
    return now
}

/** Lets a scrolling text fade out at both ends. */
private fun Modifier.fadedEdges() =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val edge = (6.dp.toPx() / size.width).coerceIn(0f, 0.5f)
            drawRect(
                Brush.horizontalGradient(
                    0f to Color.Transparent,
                    edge to Color.Black,
                    1f - edge to Color.Black,
                    1f to Color.Transparent,
                ),
                blendMode = BlendMode.DstIn,
            )
        }
        .padding(horizontal = 4.dp)

/** A circle around the middle, [part] of the size. */
private class GrowingCircle(private val part: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) =
        Outline.Rounded(
            RoundRect(
                Rect(size.center, size.minDimension / 2 * part),
                CornerRadius(size.minDimension / 2 * part),
            )
        )
}

/** Cuts off everything but the lowest [height] pixels. */
internal class BottomEdge(private val height: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) =
        Outline.Rectangle(Rect(0f, size.height - height, size.width, size.height))
}
