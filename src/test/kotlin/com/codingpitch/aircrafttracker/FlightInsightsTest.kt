package com.codingpitch.aircrafttracker

import com.codingpitch.aircrafttracker.aircraft.AircraftTypeResult
import com.codingpitch.aircrafttracker.history.*
import com.codingpitch.aircrafttracker.model.*
import java.nio.file.Files
import java.time.Instant
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.*

class FlightInsightsTest {
    private fun at(s: String) = Instant.parse(s).toEpochMilli()
    private val start = at("2026-11-26T08:00:00Z")
    private fun plane() = Aircraft("ac9923", "UAL994", null, null, 95.0, null, "5216", "none", "A5",
        53.417032, -6.147875, 1.0, .54, true, altitudeFeet = 2400, verticalRate = 1500,
        registration = "N91007", airlineIata = "UA")

    @Test fun `brief emergency persists after normal closest approach and restart`() {
        val now = AtomicLong(start)
        val file = Files.createTempDirectory("signals").resolve("log.json")
        PassageHistory(file, radiusKm = 10.0, clock = now::get).use { history ->
            history.observe(listOf(plane().copy(distanceKm = 5.0, squawk = "7700", emergency = "general")))
            now.addAndGet(5000); history.observe(listOf(plane().copy(distanceKm = .3)))
            val p = history.snapshot(all = true).entries.single()
            assertEquals("5216", p.squawk)
            assertEquals("none", p.emergency)
            assertEquals(listOf("7700"), p.signals.codes)
            assertEquals(start, p.signals.emergencyFirstAt)
        }
        PassageHistory(file, radiusKm = 10.0, clock = now::get).use { history ->
            val event = Logbook(history, now::get).query(emptyMap()).entries.single().events.single()
            assertEquals("emergency", event.kind)
            assertEquals(start, event.firstAt)
            assertFalse(event.label.contains("medical", true), "A signal is not a medical diagnosis")
        }
    }

    @Test fun `registration backfill preserves known identity measurements and every movement of a hex`() {
        val now = AtomicLong(start)
        val history = PassageHistory(null, radiusKm = 10.0, clock = now::get)
        history.observe(listOf(plane().copy(registration = null)))
        now.addAndGet(11 * 60_000); history.observe(listOf(plane().copy(registration = null)))
        val before = history.snapshot(all = true).entries
        assertTrue(history.enrichType("AC9923", AircraftTypeResult("found", "Boeing 787-10", "B78X", "adsbdb", "N91007", now.get(), "adsbdb")))
        val after = history.snapshot(all = true).entries
        assertEquals(2, after.count { it.registration == "N91007" })
        assertFalse(history.enrichType("ac9923", AircraftTypeResult("found", registration = "WRONG")), "Never silently overwrite an existing registration")
        for (p in after) {
            val old = before.single { it.firstSeenAt == p.firstSeenAt }
            assertEquals(old.closestAt, p.closestAt); assertEquals(old.closestDistanceKm, p.closestDistanceKm)
            assertEquals(old.altitudeFeet, p.altitudeFeet)
        }
    }

    private fun report() = IncidentReport("2026-11-26", "N91007", "UA994", "UA994 diverted to Dublin",
        "https://airlive.net/example", at("2026-11-26T08:30:00Z"), "Medical diversion reported by AIRLIVE.")
    private fun departure() = Passage("ac9923", "UAL994", start, start + 120000, start + 60000, .35, 2400,
        verticalRate = 1800, track = 95.0, registration = "N91007", airlineIata = "UA",
        movementEvidence = MovementEvidence(departureSamples = 3))

    @Test fun `published reports match registration flight date and publication time and distinguish onward departure`() {
        val now = at("2026-11-26T12:00:00Z")
        val store = IncidentReports(clock = { now }); store.merge(listOf(report()))
        val p = departure()
        val event = store.events(p).single()
        assertEquals("Departure after reported diversion", event.label)
        assertEquals(report().sourceUrl, event.sourceUrl)
        assertTrue(store.events(p.copy(registration = "N99999")).isEmpty())
        assertTrue(store.events(p.copy(flight = "UAL995")).isEmpty())
        assertTrue(store.events(p.copy(closestAt = at("2026-11-25T08:01:00Z"))).isEmpty())
        assertTrue(store.events(p, at("2026-11-26T08:00:00Z")).isEmpty())
        assertEquals("Reported diversion", store.events(p.copy(movementEvidence = MovementEvidence(arrivalSamples = 3), verticalRate = -800)).single().label)
    }

    @Test fun `RSS parsing requires Dublin diversion flight and registration and rejects external entities`() {
        val xml = """<rss xmlns:content="http://purl.org/rss/1.0/modules/content/"><channel><item><title>United UA994 diverted to Dublin</title><link>https://airlive.net/example</link><pubDate>Thu, 26 Nov 2026 08:30:00 GMT</pubDate><content:encoded><![CDATA[The Boeing aircraft registration N91007 had a medical emergency.]]></content:encoded></item></channel></rss>"""
        val parsed = IncidentReports.parseFeed(xml)
        assertEquals("N91007", parsed.single().registration)
        assertEquals("UA994", parsed.single().flight)
        assertContains(parsed.single().reason, "reported")
        assertTrue(IncidentReports.parseFeed(xml.replace("N91007", "unknown")).isEmpty())
        assertTrue(IncidentReports.parseFeed(xml.replace("Dublin", "Paris")).isEmpty())
        assertFails { IncidentReports.parseFeed("""<!DOCTYPE rss [<!ENTITY xxe SYSTEM "file:///etc/passwd">]><rss><channel>&xxe;</channel></rss>""") }
    }

    @Test fun `receiver lookahead retains alert before entering home range and does not infer diversion from one route mismatch`() {
        val time = AtomicLong(start)
        val observer = LocalFlightObserver(IncidentReports(clock = time::get), time::get)
        val foreign = ReportedRoute("Newark", "Brussels", "KEWR", "EBBR", "Fixture", start, 1, "UA994")
        var p = plane().copy(track = 275.0, verticalRate = -700, distanceKm = 18.0, reportedRoute = foreign)
        repeat(5) { time.set(start + it * 5000); p = observer.observe(p) }
        assertTrue(p.events.isEmpty(), "A single possibly stale route source cannot trigger a diversion")
        time.addAndGet(5000)
        p = observer.observe(p.copy(reportedRoute = foreign.copy(agreements = 2), squawk = "7700", emergency = "general"))
        assertTrue(p.events.any { it.kind == "possible-diversion" })
        assertTrue(p.events.any { it.kind == "emergency" })
        time.addAndGet(5000); p = observer.observe(p.copy(distanceKm = 1.0, squawk = "1234", emergency = "none"))
        assertTrue(p.events.any { it.kind == "emergency" })
        time.addAndGet(11 * 60_000)
        assertTrue(observer.observe(plane()).events.isEmpty(), "A subsequent flight leg must not inherit broadcast alerts")
    }

    @Test fun `notable high flights remain visible in hide overflights and reports persist without article bodies`() {
        val now = AtomicLong(start)
        val history = PassageHistory(null, radiusKm = 10.0, clock = now::get)
        repeat(7) { i -> now.set(start + i * 5000); history.observe(listOf(plane().copy(altitudeFeet = 35000, verticalRate = 0, squawk = if (i == 0) "7700" else "1234"))) }
        val log = Logbook(history, now::get)
        assertEquals("passing", log.query(emptyMap()).entries.single().movement.kind)
        assertEquals(1, log.query(mapOf("route" to "local")).total)
        val file = Files.createTempDirectory("reports").resolve("incident-reports.json")
        val reports = IncidentReports(file) { at("2026-11-26T12:00:00Z") }; reports.merge(listOf(report()))
        assertEquals(1, IncidentReports(file) { at("2026-11-26T12:00:00Z") }.events(departure()).size)
        assertTrue(Files.size(file) < 2000)
    }
}
