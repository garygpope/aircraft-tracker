package com.codingpitch.aircrafttracker

import com.codingpitch.aircrafttracker.history.*
import com.codingpitch.aircrafttracker.model.Aircraft
import java.time.Instant
import kotlin.test.*

class RunwayUseTest {
    private val start = Instant.parse("2026-11-26T08:00:00Z").toEpochMilli()
    private fun plane() = Aircraft("test", "TEST123", null, null, 275.0, null, null, null, null,
        53.417032, -6.147875, .35, .2, true, altitudeFeet = 2200, verticalRate = -700)
    private fun estimate(p: Aircraft, count: Int = 3): RunwayAssessment {
        var evidence: RunwayEvidence? = null
        repeat(count) { evidence = RunwayUse.observe(evidence, p, start + it * 5000) }
        return RunwayUse.assess(Passage(p.hex, p.flight, start, start + count * 5000, start, .35, p.altitudeFeet,
            verticalRate = p.verticalRate, track = p.track, runwayEvidence = evidence))
    }
    @Test fun `centre line and motion distinguish 28L arrival 10R departure and north runway departure`() {
        assertEquals("28L", estimate(plane()).runway)
        assertEquals("arrival", estimate(plane()).operation)
        assertEquals("10R", estimate(plane().copy(track = 95.0, verticalRate = 1800)).runway)
        assertEquals("28R", estimate(plane().copy(lat = 53.435, lon = -6.29, track = 275.0, verticalRate = 1800)).runway)
        assertNull(estimate(plane(), 2).runway, "Short partial observations give direction, not a precise runway")
        assertNull(estimate(plane().copy(lat = 53.4206)).runway, "Do not assign a parallel runway between the centre lines")
        assertEquals("unknown", estimate(plane().copy(altitudeFeet = 30000)).operation)
    }
    private fun record(minute: Int, east: Boolean) = Passage("hex$minute", "FLT$minute", start + minute * 60000,
        start + minute * 60000 + 1000, start + minute * 60000, .5, 2500,
        verticalRate = if (east) 1400 else -700, track = if (east) 95.0 else 275.0)
    @Test fun `three distinct movements confirm a pattern and change is bounded by observations not exact switch time`() {
        val rows = listOf(record(0, false), record(10, false), record(20, false), record(30, true), record(40, true), record(50, true))
        val result = RunwayUse.timeline(rows, start + 51 * 60000)
        assertEquals(2, result.directionPeriods.size)
        val east = result.directionPeriods.last()
        assertEquals(start + 20 * 60000, east.changeEarliestAt)
        assertEquals(start + 30 * 60000, east.changeLatestAt)
        assertEquals(start + 50 * 60000, east.confirmedAt)
        assertEquals("eastbound", result.departures!!.direction)
        assertNull(result.departures!!.runway, "Historical heading alone cannot name the parallel runway")
        assertNull(result.arrivals, "Old arrival evidence expires rather than claiming continued use")
        val earlier = RunwayUse.timeline(rows, start + 35 * 60000)
        assertEquals(1, earlier.directionPeriods.size, "Future movements cannot influence an earlier assessment")
        assertNull(earlier.departures)
    }
    @Test fun `gaps are unknown and insufficient repeated evidence cannot establish active runway`() {
        val rows = listOf(record(0, false), record(10, false), record(20, false), record(120, true), record(130, true), record(140, true))
        assertTrue(RunwayUse.timeline(rows, start + 141 * 60000).directionPeriods.last().gapBefore)
        assertTrue(RunwayUse.timeline(rows.take(2), start + 21 * 60000).periods.isEmpty())
        val quiet = RunwayUse.timeline(rows, start + 170 * 60000)
        assertNull(quiet.arrivals); assertNull(quiet.departures)
    }
}
