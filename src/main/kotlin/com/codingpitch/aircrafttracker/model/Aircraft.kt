package com.codingpitch.aircrafttracker.model

import kotlinx.serialization.Serializable

@Serializable
data class Aircraft(
    val hex: String,
    val flight: String?,
    val origin: String?,
    val destination: String?,
    val track: Double?,
    val mag_heading: Double?,
    val squawk: String?,
    val emergency: String?,
    val category: String?,
    val lat: Double,
    val lon: Double,
    val distanceKm: Double,
    val distanceNm: Double,
    val isWithinRange: Boolean,
    val altitudeFeet: Int? = null,
    val verticalRate: Int? = null,
    val groundSpeedKnots: Double? = null,
    val indicatedAirspeedKnots: Double? = null,
    val seenSeconds: Double? = null,
    val originCode: String? = null,
    val destinationCode: String? = null,
    val routeStatus: String = "not-requested",
    val routeSource: String? = null,
    val airlineName: String? = null,
    val airlineIcao: String? = null,
    val airlineIata: String? = null,
    val militaryStatus: String = "unknown",
    val militaryBasis: String? = null,
    val reportedFlightNumber: String? = null,
    val aircraftType: String? = null,
    val aircraftTypeCode: String? = null,
    val aircraftTypeSource: String? = null,
    val registration: String? = null, val registrationSource: String? = null, val registrationCheckedAt: Long? = null,
    val reportedRoute: ReportedRoute? = null, val signals: FlightSignals = FlightSignals(),
    val runwayEvidence: com.codingpitch.aircrafttracker.history.RunwayEvidence? = null,
    val events: List<FlightEvent> = emptyList(), val runway: com.codingpitch.aircrafttracker.history.RunwayAssessment? = null
)
