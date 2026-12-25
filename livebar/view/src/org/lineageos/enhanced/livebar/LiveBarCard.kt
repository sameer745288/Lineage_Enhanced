/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.livebar

import android.graphics.drawable.Drawable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap

/** One card of the bar. [key] stays the same while its content changes. */
sealed interface LiveBarCard {
    val key: String
    /** Lower comes first. */
    val order: Int
    /** Shown above the options after a long press. Null uses the title of the card itself. */
    val appName: String?
    val appIcon: Drawable?
    val onOpen: (() -> Unit)?
}

/** An extra button of the media app, such as shuffle or like. */
@Immutable
data class MediaAction(val icon: Drawable, val label: String, val onClick: () -> Unit)

@Immutable
data class MusicCard(
    override val key: String,
    override val appName: String?,
    override val appIcon: Drawable?,
    val title: String,
    val artist: String,
    val artwork: ImageBitmap?,
    val colors: MediaColors?,
    val playing: Boolean,
    val position: PlaybackPosition?,
    val onPlayPause: (() -> Unit)?,
    val onPrevious: (() -> Unit)?,
    val onNext: (() -> Unit)?,
    val onSeek: ((Long) -> Unit)?,
    val startAction: MediaAction?,
    val endAction: MediaAction?,
    /** Null while the phone itself plays the sound. */
    val outputName: String?,
    val onOutput: (() -> Unit)?,
    override val onOpen: (() -> Unit)?,
    /** As in [LiveCard]. */
    val uid: Int? = null,
) : LiveBarCard {
    override val order
        get() = if (playing) ORDER_MUSIC else ORDER_PAUSED_MUSIC
}

/** A call, a timer, a delivery or anything else that an app promotes as a live notification. */
@Immutable
data class LiveCard(
    override val key: String,
    override val appName: String?,
    override val appIcon: Drawable?,
    val icon: Drawable?,
    val title: String,
    val text: String,
    val timer: LiveTimer?,
    /** From 0 to 1. Negative when the end is not known, null without progress. */
    val progress: Float?,
    val isCall: Boolean,
    /** A few characters for the island, such as "5 min". Null uses the time or the progress. */
    val shortText: String? = null,
    /** Of the app. The island leaves out what the app on the screen shows itself. */
    val uid: Int? = null,
    override val onOpen: (() -> Unit)?,
) : LiveBarCard {
    override val order
        get() = if (isCall) ORDER_CALL else ORDER_LIVE
}

/**
 * All other notifications of the lock screen. The bar only shows who they are from: while it is
 * expanded on this card, the owner shows the notifications themselves above it.
 */
@Immutable
data class NotificationsCard(
    val count: Int,
    /** The small icons of the newest ones, newest first. */
    val icons: List<Drawable>,
    val appNames: List<String>,
    /** Whether any of them can be cleared. A running call or download can not. */
    val clearable: Boolean,
    /**
     * The icons of the apps to show instead of [icons], in the same order. Null for one keeps its
     * small icon, as the always-on display does for all.
     */
    val appIcons: List<Drawable?> = emptyList(),
) : LiveBarCard {
    override val key
        get() = KEY

    override val order
        get() = ORDER_NOTIFICATIONS

    override val appName
        get() = null

    override val appIcon
        get() = null

    override val onOpen
        get() = null

    companion object {
        const val KEY = "notifications"
    }
}

/** [connectedAt] is the SystemClock.elapsedRealtime of the charger, or 0 if it was there before. */
@Immutable
data class ChargingCard(val level: Int, val timeLeft: String?, val connectedAt: Long = 0) :
    LiveBarCard {
    override val key
        get() = KEY

    override val order
        get() = ORDER_CHARGING

    override val appName
        get() = null

    override val appIcon
        get() = null

    override val onOpen
        get() = null

    companion object {
        const val KEY = "charging"
    }
}

/** Something of the phone itself that is on, such as the torch, or the next alarm. */
@Immutable
data class ControlCard(
    val kind: Kind,
    /** Tells one alarm or mode from the next. */
    val id: String = "",
    val icon: Drawable?,
    val title: String,
    val text: String,
    /** The time of an alarm, which stands out more than the title. */
    val time: String? = null,
    val level: ControlLevel? = null,
    val onStop: (() -> Unit)? = null,
    override val onOpen: (() -> Unit)? = null,
    /** Instead of [text] on the island, which has room for a few characters. */
    val shortText: String? = null,
) : LiveBarCard {
    enum class Kind(internal val order: Int, internal val stopLabel: Int) {
        Recording(ORDER_RECORDING, R.string.livebar_stop),
        Torch(ORDER_TORCH, R.string.livebar_turn_off),
        GlyphTorch(ORDER_GLYPH_TORCH, R.string.livebar_turn_off),
        Casting(ORDER_CASTING, R.string.livebar_stop),
        Hotspot(ORDER_HOTSPOT, R.string.livebar_turn_off),
        Mode(ORDER_MODE, R.string.livebar_turn_off),
        Alarm(ORDER_ALARM, R.string.livebar_turn_off),
    }

    override val key
        get() = kind.name + id

    override val order
        get() = kind.order

    override val appName
        get() = null

    override val appIcon
        get() = null
}

/** From 0, which is off, to [max]. [onChange] is called while a finger moves it, [onChanged] after. */
@Immutable
data class ControlLevel(
    val value: Int,
    val max: Int,
    val onChange: (Int) -> Unit,
    val onChanged: (Int) -> Unit,
)

private const val ORDER_CALL = 0
private const val ORDER_LIVE = 1
private const val ORDER_RECORDING = 2
private const val ORDER_TORCH = 3
private const val ORDER_GLYPH_TORCH = 4
private const val ORDER_MUSIC = 5
private const val ORDER_NOTIFICATIONS = 6
private const val ORDER_CHARGING = 7
private const val ORDER_PAUSED_MUSIC = 8
private const val ORDER_CASTING = 9
private const val ORDER_HOTSPOT = 10
private const val ORDER_MODE = 11
private const val ORDER_ALARM = 12
