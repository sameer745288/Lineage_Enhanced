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

private const val ORDER_CALL = 0
private const val ORDER_LIVE = 1
private const val ORDER_MUSIC = 2
private const val ORDER_NOTIFICATIONS = 3
private const val ORDER_CHARGING = 4
private const val ORDER_PAUSED_MUSIC = 5
