package com.codingpitch.aircrafttracker.history

import com.codingpitch.aircrafttracker.model.*

/** Bounded look-ahead state; no position trail is retained. Live selection remains closest-to-home. */
class LocalFlightObserver(private val reports: IncidentReports, private val clock: () -> Long = System::currentTimeMillis) {
    private data class State(val firstAt: Long, val lastAt: Long, val flight: String?, val profile: MovementEvidence,
        val runway: RunwayEvidence?, val signals: FlightSignals, val reported: ReportedRoute?)
    private val states = LinkedHashMap<String, State>()
    @Synchronized fun observe(p: Aircraft): Aircraft {
        val now = clock()
        states.entries.removeAll { now - it.value.lastAt > 20 * 60_000 }
        if (p.distanceKm > 30 || !p.distanceKm.isFinite()) return p
        val previous = states[p.hex]?.takeIf { now - it.lastAt < 10 * 60_000 && (it.flight == p.flight || it.flight == null || p.flight == null) }
        val fresh = previous == null || now - previous.lastAt >= 4000
        val profile = if (fresh) MovementClassifier.observe(previous?.profile, p, now) else previous!!.profile
        val runway = if (fresh) RunwayUse.observe(previous?.runway, p, now) else previous!!.runway
        val code = p.squawk?.takeIf { it in setOf("7500", "7600", "7700") }
        val status = p.emergency?.lowercase()?.takeIf { it in setOf("general", "lifeguard", "minfuel", "nordo", "unlawful", "downed", "medical") }
        var signals = previous?.signals ?: FlightSignals()
        if (code != null || status != null) signals = signals.merge(FlightSignals(now, now, listOfNotNull(code), listOfNotNull(status)))
        val route = p.reportedRoute ?: previous?.reported
        if (route != null && route.originCode != "EIDW" && route.destinationCode != "EIDW" && route.agreements >= 2 &&
            now - route.checkedAt in 0..3_600_000L && profile.arrivalSamples >= 3 && profile.departureSamples == 0 &&
            profile.lastAt - profile.startedAt >= 15000) {
            signals = signals.merge(FlightSignals(possibleDiversionAt = now,
                diversionBasis = "Repeated Dublin approach observations conflict with a reported destination of ${route.destination}. ${route.agreements} route sources agree, but callsign databases can be stale; this is not a confirmed diversion or a medical diagnosis."))
        }
        if (states.size >= 1024 && p.hex !in states) states.remove(states.keys.first())
        states[p.hex] = State(previous?.firstAt ?: now, if (fresh) now else previous!!.lastAt, p.flight, profile, runway, signals, route)
        val summary = Passage(p.hex, p.flight, previous?.firstAt ?: now, now, now, p.distanceKm, p.altitudeFeet,
            origin = p.origin, destination = p.destination, routeStatus = p.routeStatus, verticalRate = p.verticalRate, track = p.track,
            reportedFlightNumber = p.reportedFlightNumber, registration = p.registration, airlineIata = p.airlineIata,
            reportedRoute = route, signals = signals, movementEvidence = profile, runwayEvidence = runway)
        return p.copy(signals = signals, reportedRoute = route, runwayEvidence = runway, runway = RunwayUse.assess(summary), events = reports.events(summary))
    }
}
