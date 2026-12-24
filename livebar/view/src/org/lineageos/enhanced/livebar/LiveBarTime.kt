/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.livebar

/** Where the song was at [updatedAt], both in the time base of SystemClock.elapsedRealtime. */
data class PlaybackPosition(
    val position: Long,
    val updatedAt: Long,
    val speed: Float,
    val duration: Long,
) {
    fun at(now: Long): Long {
        val moved = if (speed > 0f) ((now - updatedAt).coerceAtLeast(0) * speed).toLong() else 0
        return (position + moved).coerceIn(0, duration.coerceAtLeast(0))
    }

    fun fractionAt(now: Long): Float =
        if (duration > 0) at(now).toFloat() / duration.toFloat() else 0f
}

/** Counts up from [base] or down to it, in the time base of SystemClock.elapsedRealtime. */
data class LiveTimer(val base: Long, val countDown: Boolean) {
    fun textAt(now: Long): String {
        val left = if (countDown) base - now else now - base
        // A countdown shows 00:01 until the last second is over.
        val seconds = if (countDown) Math.ceilDiv(left, 1000L) else Math.floorDiv(left, 1000L)
        return if (seconds < 0) "-" + clockText(-seconds) else clockText(seconds)
    }
}

/** 03:07 or 1:02:09 */
fun clockText(seconds: Long): String {
    fun two(value: Long) = value.toString().padStart(2, '0')
    val hours = seconds / 3600
    val rest = two(seconds / 60 % 60) + ":" + two(seconds % 60)
    return if (hours > 0) "$hours:$rest" else rest
}
