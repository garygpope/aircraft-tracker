package com.codingpitch.aircrafttracker

import com.codingpitch.aircrafttracker.history.*
import com.codingpitch.aircrafttracker.model.Aircraft
import com.codingpitch.aircrafttracker.routes.*
import java.nio.file.Files
import java.time.Instant
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.*

class MovementAssessmentTest {
    private val start = Instant.parse("2026-11-18T12:00:00Z").toEpochMilli()
    private fun plane() = Aircraft("abc123", "TEST123", null, null, 270.0, null, null, null, null,
        53.417, -6.148, 1.0, 0.54, true, altitudeFeet = 2500, verticalRate = -600)
    private fun profile(samples: List<Aircraft>): Passage {
        val time = AtomicLong(start)
        return PassageHistory(null, radiusKm = 10.0, clock = time::get).use { history ->
            samples.forEachIndexed { i, p -> time.set(start + i * 5000); history.observe(listOf(p)) }
            history.snapshot(all = true).entries.single()
        }
    }

    @Test fun `both runway directions and partial north-runway departures stay local without seeing a runway`() {
        val cases = listOf(
            plane() to "likely-arrival", // East of Dublin, descending west towards 28L.
            plane().copy(track = 90.0, verticalRate = 1600) to "likely-departure", // 10R eastbound.
            plane().copy(lat = 53.435, lon = -6.29, distanceKm = 9.5, track = 280.0, altitudeFeet = 3500, verticalRate = 1800) to "likely-departure",
            plane().copy(lat = 53.435, lon = -6.29, distanceKm = 9.5, track = 100.0, verticalRate = -700) to "likely-arrival")
        for ((p, kind) in cases) {
            val movement = profile(listOf(p, p))
            assertEquals(kind, MovementClassifier.assess(movement).kind)
            assertNull(movement.origin, "Do not fabricate a route from a movement estimate")
            assertNull(movement.destination)
            assertEquals(2, movement.movementEvidence!!.samples)
        }
    }

    @Test fun `known Dublin route is retained even when only high distant samples were received`() {
        val p = plane().copy(altitudeFeet = 35000, track = 90.0, verticalRate = 0, routeStatus = "found", origin = "Dublin (DUB)", destination = "London (LHR)")
        assertEquals("departure", MovementClassifier.assess(profile(List(7) { p })).kind)
        assertEquals("arrival", MovementClassifier.assess(profile(List(7) { p.copy(origin = "London (LHR)", destination = "Dublin (DUB)") })).kind)
    }

    @Test fun `only sustained high level straight profiles are hidden and recorded evidence survives restart`() {
        val time = AtomicLong(start)
        val file = Files.createTempDirectory("movement-profile").resolve("log.json")
        val p = plane().copy(altitudeFeet = 35000, track = 90.0, verticalRate = 0)
        PassageHistory(file, radiusKm = 10.0, clock = time::get).use { history ->
            repeat(7) { i -> time.set(start + i * 5000); history.observe(listOf(p.copy(distanceKm = if (i == 0) 1.0 else 2.0))) }
            val log = Logbook(history)
            assertEquals(1, log.query(emptyMap()).total)
            assertEquals(0, log.query(mapOf("route" to "local")).total)
            assertEquals(1, log.query(mapOf("route" to "passing")).stats.passages)
            assertEquals(1, log.csv(mapOf("route" to "local")).trim().lines().size)
            val stored = history.snapshot(all = true).entries.single()
            assertEquals(start, stored.closestAt)
            assertEquals(1.0, stored.closestDistanceKm)
            assertEquals(35000, stored.altitudeFeet)
            assertEquals(7, stored.movementEvidence!!.samples)
        }
        PassageHistory(file, radiusKm = 10.0, clock = time::get).use { history ->
            val log = Logbook(history)
            assertEquals("passing", log.query(emptyMap()).entries.single().movement.kind)
            val original = history.snapshot(all = true).entries.single()
            history.enrich(original, RouteResult("found", RouteAirport("London", iata_code = "LHR", icao_code = "EGLL"), RouteAirport("Dublin", iata_code = "DUB", icao_code = "EIDW")), true)
            assertEquals(1, log.query(mapOf("route" to "local")).total, "A recovered Dublin match takes precedence")
            assertEquals(0, log.query(mapOf("route" to "passing")).total)
        }
    }

    @Test fun `sparse missing climbing turning and lower profiles are never excluded as passing`() {
        val high = plane().copy(altitudeFeet = 35000, track = 90.0, verticalRate = 0)
        val cases = listOf(List(2) { high }, List(7) { high.copy(verticalRate = null) },
            List(7) { high.copy(verticalRate = 1400) }, List(7) { high.copy(altitudeFeet = 15000) },
            List(7) { i -> high.copy(track = if (i < 3) 90.0 else 180.0) },
            List(7) { i -> high.copy(altitudeFeet = if (i == 0) 24000 else 35000) })
        for (samples in cases) assertEquals("unknown", MovementClassifier.assess(profile(samples)).kind)
        val mixed = profile(listOf(plane(), plane(), plane().copy(track = 90.0, verticalRate = 1400), plane().copy(track = 90.0, verticalRate = 1400)))
        assertEquals("unknown", MovementClassifier.assess(mixed).kind, "A mixed/turning movement remains available")
    }

    @Test fun `older summaries use a stricter cautious overflight rule and never require runway visibility`() {
        val old = Passage("legacy", "OLD123", start, start + 90000, start + 30000, 3.0, 35000, verticalRate = 0, track = 90.0)
        assertEquals("passing", MovementClassifier.assess(old).kind)
        assertContains(MovementClassifier.assess(old).basis, "Older summary")
        for (p in listOf(old.copy(altitudeFeet = 28000), old.copy(verticalRate = null), old.copy(lastSeenAt = start + 10000, closestAt = start), old.copy(altitudeFeet = 4000)))
            assertEquals("unknown", MovementClassifier.assess(p).kind)
        assertEquals("departure", MovementClassifier.assess(old.copy(routeStatus = "found", origin = "Dublin (DUB)")).kind)
    }

    @Test fun `local filter retains unknowns and inferred departures with consistent statistics and CSV`() {
        val time = AtomicLong(start)
        val history = PassageHistory(null, radiusKm = 10.0, clock = time::get)
        val departure = plane().copy(hex = "dep", track = 90.0, verticalRate = 1600)
        val unknown = plane().copy(hex = "unk", altitudeFeet = 15000, track = null, verticalRate = null)
        val passing = plane().copy(hex = "pass", altitudeFeet = 35000, track = 90.0, verticalRate = 0)
        repeat(7) { i -> time.set(start + i * 5000); history.observe(listOf(departure, unknown, passing)) }
        val log = Logbook(history)
        assertEquals(3, log.query(emptyMap()).total)
        val local = log.query(mapOf("route" to "local"))
        assertEquals(setOf("dep", "unk"), local.entries.map { it.passage.hex }.toSet())
        assertEquals(2, local.stats.passages)
        assertEquals(3, log.csv(mapOf("route" to "local")).trim().lines().size)
        assertEquals(1, log.query(mapOf("route" to "departure")).total)
        assertEquals(1, log.query(mapOf("route" to "unknown")).total)
        history.close()
    }
}
