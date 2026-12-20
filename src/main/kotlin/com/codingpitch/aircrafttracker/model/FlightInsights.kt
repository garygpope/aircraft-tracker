package com.codingpitch.aircrafttracker.model

import kotlinx.serialization.Serializable

@Serializable data class ReportedRoute(
    val origin: String, val destination: String, val originCode: String, val destinationCode: String,
    val source: String, val checkedAt: Long, val agreements: Int = 1, val flightNumber: String? = null
)
@Serializable data class FlightSignals(
    val emergencyFirstAt: Long? = null, val emergencyLastAt: Long? = null,
    val codes: List<String> = emptyList(), val statuses: List<String> = emptyList(),
    val possibleDiversionAt: Long? = null, val diversionBasis: String? = null
) {
    fun merge(other: FlightSignals): FlightSignals = FlightSignals(
        listOfNotNull(emergencyFirstAt, other.emergencyFirstAt).minOrNull(),
        listOfNotNull(emergencyLastAt, other.emergencyLastAt).maxOrNull(),
        (codes + other.codes).distinct().take(8), (statuses + other.statuses).distinct().take(8),
        listOfNotNull(possibleDiversionAt, other.possibleDiversionAt).minOrNull(), diversionBasis ?: other.diversionBasis)
}
@Serializable data class FlightEvent(
    val kind: String, val label: String, val detail: String, val firstAt: Long, val lastAt: Long,
    val sourceTitle: String? = null, val sourceUrl: String? = null, val reportedAt: Long? = null
)
