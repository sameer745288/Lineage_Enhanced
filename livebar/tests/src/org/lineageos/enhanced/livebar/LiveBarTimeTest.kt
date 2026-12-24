/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.livebar

import org.junit.Assert.assertEquals
import org.junit.Test

class LiveBarTimeTest {
    private val song = PlaybackPosition(position = 60_000, updatedAt = 1_000, speed = 1f, duration = 180_000)

    @Test
    fun songMovesWithTime() {
        assertEquals(70_000, song.at(11_000))
        assertEquals(80_000, song.copy(speed = 2f).at(11_000))
        assertEquals(60_000, song.copy(speed = 0f).at(11_000))
    }

    @Test
    fun songStaysWithinItsLength() {
        assertEquals(180_000, song.at(1_000_000))
        // An update from the future, after the clock of the player was ahead.
        assertEquals(60_000, song.at(0))
        assertEquals(0, song.copy(duration = -1).at(11_000))
        assertEquals(0f, song.copy(duration = 0).fractionAt(11_000), 0f)
    }

    @Test
    fun timersCountBothWays() {
        assertEquals("00:09", LiveTimer(1_000, countDown = false).textAt(10_999))
        assertEquals("00:01", LiveTimer(10_000, countDown = true).textAt(9_999))
        assertEquals("00:00", LiveTimer(10_000, countDown = true).textAt(10_000))
        assertEquals("-00:05", LiveTimer(10_000, countDown = true).textAt(15_000))
    }

    @Test
    fun hoursOnlyWhenNeeded() {
        assertEquals("03:07", clockText(187))
        assertEquals("59:59", clockText(3_599))
        assertEquals("1:02:09", clockText(3_729))
    }
}
