/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.charging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChargingTimelineTest {

    @Test
    fun ringWaitsForTheCable() {
        assertEquals(0f, ChargingTimeline.fill(0), 0f)
        assertEquals(0f, ChargingTimeline.fill(730), 0f)
        assertTrue(ChargingTimeline.fill(760) > 0f)
    }

    @Test
    fun ringEasesOutAndStaysFull() {
        assertEquals(0.875f, ChargingTimeline.fill(1290), 0.001f)
        assertEquals(1f, ChargingTimeline.fill(1850), 0f)
        assertEquals(1f, ChargingTimeline.fill(60_000), 0f)
        var last = 0f
        for (elapsed in 730L..1850L step 10) {
            val fill = ChargingTimeline.fill(elapsed)
            assertTrue(fill >= last)
            last = fill
        }
    }

    @Test
    fun durationOnlyMovesTheFade() {
        assertEquals(4800, ChargingTimeline.fadeStart(5))
        assertEquals(9800, ChargingTimeline.fadeStart(10))
        assertEquals(4800, ChargingTimeline.fadeStart(0))
        assertEquals(9800, ChargingTimeline.fadeStart(99))
    }

    @Test
    fun fadesAtTheEnd() {
        assertEquals(1f, ChargingTimeline.alpha(0, 4800), 0f)
        assertEquals(1f, ChargingTimeline.alpha(4800, 4800), 0f)
        assertEquals(0.5f, ChargingTimeline.alpha(5000, 4800), 0.001f)
        assertEquals(0f, ChargingTimeline.alpha(5200, 4800), 0f)
    }
}
