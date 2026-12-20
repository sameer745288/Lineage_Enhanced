/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.charging

/** When things happen, in milliseconds. SAM plays alone, so only the ring and the fade are here. */
object ChargingTimeline {
    /** The cable is connected and the ring starts to fill. */
    const val FILL_START = 730L
    const val FILL_END = 1850L
    const val CHARACTER_END = 4800L
    const val FADE = 400L

    /** Seconds on screen that the user can choose. The shortest lets SAM finish. */
    const val MIN_SECONDS = 5
    const val MAX_SECONDS = 10

    /** How full the ring is, as a share of the battery level. */
    fun fill(elapsed: Long): Float {
        val progress = (elapsed - FILL_START).toFloat() / (FILL_END - FILL_START)
        val left = 1f - progress.coerceIn(0f, 1f)
        return 1f - left * left * left
    }

    /** When the fade starts. A longer duration keeps the last picture, nothing plays slower. */
    fun fadeStart(seconds: Int): Long =
        CHARACTER_END + (seconds.coerceIn(MIN_SECONDS, MAX_SECONDS) - MIN_SECONDS) * 1000L

    fun alpha(elapsed: Long, fadeStart: Long): Float =
        1f - ((elapsed - fadeStart).toFloat() / FADE).coerceIn(0f, 1f)
}
