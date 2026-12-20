package com.codingpitch.aircrafttracker.history

import com.codingpitch.aircrafttracker.model.Aircraft
import kotlinx.serialization.Serializable
import java.time.Instant
import kotlin.math.*

@Serializable data class RunwayEvidence(val votes: Map<String, Int> = emptyMap(), val firstAt: Long = 0, val lastAt: Long = 0)
@Serializable data class RunwayAssessment(
    val operation: String = "unknown", val direction: String? = null, val runway: String? = null,
    val label: String = "Runway uncertain", val confidence: String = "unknown", val basis: String = "Insufficient position evidence."
)
@Serializable data class RunwayPeriod(
    val operation: String, val direction: String, val runway: String?, val label: String, val confidence: String,
    val firstEvidenceAt: Long, val confirmedAt: Long, val lastEvidenceAt: Long, val movements: Int,
    val changeEarliestAt: Long? = null, val changeLatestAt: Long? = null, val gapBefore: Boolean = false
)
@Serializable data class RunwayTimeline(
    val asOf: Long, val arrivals: RunwayPeriod? = null, val departures: RunwayPeriod? = null,
    val periods: List<RunwayPeriod> = emptyList(), val directionPeriods: List<RunwayPeriod> = emptyList(),
    val note: String = "Inferred from received movements, not an official runway status. Three matching movements support a pattern; quiet periods remain unknown."
)

object RunwayUse {
    // AirNav Ireland EIDW AD 2.12, effective 26 Nov 2026. Threshold positions only;
    // these observations are not suitable for navigation or confirmation of runway availability.
    private data class End(val name: String, val lat: Double, val lon: Double, val heading: Double)
    private val ends = listOf(
        End("10R", 53 + 25.0/60 + 20.75/3600, -(6 + 17.0/60 + 24.27/3600), 95.24),
        End("28L", 53 + 25.0/60 + 12.94/3600, -(6 + 15.0/60 + 2.08/3600), 275.27),
        End("10L", 53 + 26.0/60 + 13.79/3600, -(6 + 16.0/60 + 50.22/3600), 95.25),
        End("28R", 53 + 26.0/60 + 6.73/3600, -(6 + 14.0/60 + 41.87/3600), 275.28),
        End("16", 53 + 26.0/60 + 13.16/3600, -(6 + 15.0/60 + 43.12/3600), 156.59),
        End("34", 53 + 25.0/60 + 11.66/3600, -(6 + 14.0/60 + 58.54/3600), 336.60))
    private fun angle(a: Double, b: Double) = abs(((a - b + 540) % 360) - 180)
    private fun direction(heading: Double): String? = when {
        angle(heading, 95.0) <= 20 -> "eastbound"
        angle(heading, 275.0) <= 20 -> "westbound"
        angle(heading, 156.6) <= 15 -> "southeastbound"
        angle(heading, 336.6) <= 15 -> "northwestbound"
        else -> null
    }
    fun observe(previous: RunwayEvidence?, p: Aircraft, now: Long): RunwayEvidence? {
        val altitude = p.altitudeFeet ?: return previous
        val heading = p.track?.takeIf { it.isFinite() } ?: return previous
        val rate = p.verticalRate ?: return previous
        if (altitude !in 350..6500 || !p.lat.isFinite() || !p.lon.isFinite()) return previous
        val operation = when { rate > 150 -> "departure"; rate < -150 -> "arrival"; else -> return previous }
        val candidates = ends.mapNotNull { end ->
            if (angle(heading, end.heading) > 15) return@mapNotNull null
            val x = (p.lon - end.lon) * 111.32 * cos(Math.toRadians(end.lat))
            val y = (p.lat - end.lat) * 111.32
            val h = Math.toRadians(end.heading)
            val along = x * sin(h) + y * cos(h)
            val cross = abs(x * cos(h) - y * sin(h))
            val inCorridor = if (operation == "arrival") along in -18.0..0.5 else along in -0.5..16.0
            if (cross <= .35 && inCorridor) end to cross else null
        }.sortedBy { it.second }
        val best = candidates.firstOrNull() ?: return previous
        if (candidates.size > 1 && candidates[1].second - best.second < .25) return previous
        val e = previous ?: RunwayEvidence(firstAt = now)
        val key = "${best.first.name}|$operation"
        return e.copy(votes = e.votes + (key to ((e.votes[key] ?: 0) + 1)), lastAt = now)
    }
    fun assess(p: Passage): RunwayAssessment {
        val e = p.runwayEvidence
        if (e != null && e.lastAt - e.firstAt >= 10000) {
            val best = e.votes.maxByOrNull { it.value }
            if (best != null && best.value >= 3 && best.value.toDouble() / e.votes.values.sum() >= .8) {
                val (name, op) = best.key.split('|')
                val end = ends.first { it.name == name }
                return RunwayAssessment(op, direction(end.heading), name, "Likely $name $op", "position-supported",
                    "Repeated low-altitude ${if (op == "arrival") "descent" else "climb"} aligned with the published $name centre line. Runway use is inferred, not confirmed.")
            }
        }
        val altitude = p.altitudeFeet ?: return RunwayAssessment()
        val heading = p.track?.takeIf { it.isFinite() } ?: return RunwayAssessment()
        val d = direction(heading) ?: return RunwayAssessment()
        val rate = p.verticalRate ?: return RunwayAssessment()
        val op = when { rate > 200 -> "departure"; rate < -200 -> "arrival"; else -> return RunwayAssessment() }
        if (altitude !in 350..8000) return RunwayAssessment()
        return RunwayAssessment(op, d, null, "${d.replaceFirstChar { it.uppercase() }} $op · runway uncertain", "direction-only",
            "Heading and vertical rate at closest approach support direction only; sufficient centre-line position evidence was not retained.")
    }
    fun timeline(rows: List<Passage>, asOf: Long): RunwayTimeline {
        val result = mutableListOf<RunwayPeriod>()
        for (op in listOf("arrival", "departure", "flow")) {
            var current: RunwayPeriod? = null
            val pending = mutableListOf<Pair<Passage, RunwayAssessment>>()
            val observations = rows.filter { it.lastSeenAt <= asOf }.sortedBy { it.closestAt }.map { it to assess(it) }
                .filter { (op == "flow" && it.second.operation in setOf("arrival", "departure") || it.second.operation == op) && it.second.direction != null }
                .map { if (op == "flow") it.first to it.second.copy(operation = "flow", runway = null, confidence = "direction-only") else it }
            for ((p, a) in observations) {
                val key = a.runway ?: a.direction!!
                val activeKey = current?.let { it.runway ?: it.direction }
                if (current != null && key == activeKey && p.closestAt - current.lastEvidenceAt <= 30 * 60_000) {
                    current = current.copy(lastEvidenceAt = p.closestAt, movements = current.movements + 1)
                    result[result.lastIndex] = current
                    pending.clear(); continue
                }
                if (pending.isNotEmpty()) {
                    val prev = pending.last()
                    if ((prev.second.runway ?: prev.second.direction) != key || p.closestAt - prev.first.closestAt > 30 * 60_000) pending.clear()
                }
                pending.add(p to a)
                if (pending.size >= 3 && p.closestAt - pending.first().first.closestAt <= 45 * 60_000) {
                    val first = pending.first().first.closestAt
                    val prev = current
                    current = RunwayPeriod(op, a.direction!!, a.runway,
                        if (op == "flow") "${a.direction.replaceFirstChar { it.uppercase() }} local traffic pattern · inferred" else if (a.runway != null) "Likely ${a.runway} ${op}s" else "${a.direction.replaceFirstChar { it.uppercase() }} ${op}s · runway uncertain",
                        a.confidence, first, p.closestAt, p.closestAt, pending.size,
                        prev?.lastEvidenceAt, if (prev != null) first else null,
                        prev != null && first - prev.lastEvidenceAt > 30 * 60_000)
                    result.add(current); pending.clear()
                }
            }
        }
        val sorted = result.sortedBy { it.firstEvidenceAt }
        fun recent(op: String) = sorted.lastOrNull { it.operation == op && asOf - it.lastEvidenceAt in 0..20 * 60_000L }
        return RunwayTimeline(asOf, recent("arrival"), recent("departure"), sorted.filter { it.operation != "flow" }.takeLast(200), sorted.filter { it.operation == "flow" }.takeLast(200))
    }
}
