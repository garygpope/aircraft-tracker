package com.codingpitch.aircrafttracker.history

import com.codingpitch.aircrafttracker.model.Aircraft
import com.codingpitch.aircrafttracker.model.LatLng
import kotlinx.serialization.Serializable
import kotlin.math.*

/** Compact evidence across received samples, never a stored location trail. */
@Serializable data class MovementEvidence(
    val samples: Int = 0, val startedAt: Long = 0, val lastAt: Long = 0,
    val highLevelSamples: Int = 0, val arrivalSamples: Int = 0, val departureSamples: Int = 0,
    val minimumAltitudeFeet: Int? = null, val maximumAltitudeFeet: Int? = null,
    val headingSamples: Int = 0, val referenceTrack: Double? = null, val greatestTrackChange: Double = 0.0
)
@Serializable data class MovementAssessment(
    val kind: String = "unknown", val label: String = "Unknown",
    val basis: String = "Insufficient evidence; missing runway coverage is not evidence of an overflight."
)

object MovementClassifier {
    private val airport = LatLng(53.4213, -6.27007)
    private fun dublin(label: String?) = label?.endsWith(" (DUB)") == true || label?.endsWith(" (EIDW)") == true
    private fun angle(a: Double, b: Double) = abs(((a - b + 540) % 360) - 180)

    fun observe(previous: MovementEvidence?, p: Aircraft, now: Long): MovementEvidence {
        val e = previous ?: MovementEvidence(startedAt = now)
        val altitude = p.altitudeFeet
        val track = p.track?.takeIf { it.isFinite() && it in 0.0..360.0 }
        val rate = p.verticalRate
        var arrival = false; var departure = false
        if (altitude != null && altitude > 0 && track != null && rate != null &&
            p.lat.isFinite() && p.lon.isFinite() && p.lat in -90.0..90.0 && p.lon in -180.0..180.0) {
            val distance = LatLng(p.lat, p.lon).distanceKmTo(airport)
            val lat = Math.toRadians(p.lat); val airportLat = Math.toRadians(airport.latitude)
            val delta = Math.toRadians(airport.longitude - p.lon)
            val toward = (Math.toDegrees(atan2(sin(delta) * cos(airportLat),
                cos(lat) * sin(airportLat) - sin(lat) * cos(airportLat) * cos(delta))) + 360) % 360
            arrival = distance <= 20 && altitude <= 8000 && rate < -200 && angle(track, toward) <= 60
            departure = distance <= 25 && altitude <= 15000 && rate > 200 && angle(track, (toward + 180) % 360) <= 80
        }
        val reference = e.referenceTrack ?: track
        return e.copy(samples = e.samples + 1, lastAt = now,
            highLevelSamples = e.highLevelSamples + if (altitude != null && altitude >= 25000 && rate != null && abs(rate.toLong()) <= 300) 1 else 0,
            arrivalSamples = e.arrivalSamples + if (arrival) 1 else 0,
            departureSamples = e.departureSamples + if (departure) 1 else 0,
            minimumAltitudeFeet = listOfNotNull(e.minimumAltitudeFeet, altitude).minOrNull(),
            maximumAltitudeFeet = listOfNotNull(e.maximumAltitudeFeet, altitude).maxOrNull(),
            headingSamples = e.headingSamples + if (track != null) 1 else 0, referenceTrack = reference,
            greatestTrackChange = max(e.greatestTrackChange, if (reference != null && track != null) angle(reference, track) else 0.0))
    }

    fun assess(p: Passage): MovementAssessment {
        if (p.routeStatus == "found") {
            if (dublin(p.destination)) return MovementAssessment("arrival", "Dublin Arrival", "Dublin destination in the route database match; observing the landing is not required.")
            if (dublin(p.origin)) return MovementAssessment("departure", "Dublin Departure", "Dublin origin in the route database match; observing the take-off is not required.")
        }
        val e = p.movementEvidence
        if (e != null) {
            if (e.arrivalSamples >= 2 && e.departureSamples == 0)
                return MovementAssessment("likely-arrival", "Likely Dublin arrival", "Repeated low-altitude descent towards Dublin Airport; a movement estimate, not a runway or route confirmation.")
            if (e.departureSamples >= 2 && e.arrivalSamples == 0)
                return MovementAssessment("likely-departure", "Likely Dublin departure", "Repeated climb away from Dublin Airport; take-off need not have been visible and no particular runway is assumed.")
            if (e.samples >= 6 && e.lastAt - e.startedAt >= 30000 && e.highLevelSamples == e.samples &&
                e.headingSamples == e.samples && e.greatestTrackChange <= 25 &&
                e.minimumAltitudeFeet != null && e.maximumAltitudeFeet != null &&
                e.maximumAltitudeFeet.toLong() - e.minimumAltitudeFeet <= 1000)
                return MovementAssessment("passing", "Likely overflight", "Observed for at least 30 seconds, consistently at or above 25,000 ft, near-level and on a steady heading; no Dublin route match.")
        } else if (p.altitudeFeet != null && p.altitudeFeet >= 30000 && p.verticalRate != null &&
            abs(p.verticalRate.toLong()) <= 200 && p.track?.isFinite() == true && p.lastSeenAt - p.firstSeenAt >= 60000) {
            return MovementAssessment("passing", "Likely overflight", "Older summary: at least 30,000 ft and near-level at closest approach, observed for at least 60 seconds; a likely assessment because the full profile was not retained.")
        }
        return MovementAssessment()
    }
}
