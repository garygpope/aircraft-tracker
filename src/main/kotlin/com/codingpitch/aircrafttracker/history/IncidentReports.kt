package com.codingpitch.aircrafttracker.history

import com.codingpitch.aircrafttracker.model.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.w3c.dom.Element
import java.io.StringReader
import java.nio.file.*
import java.time.*
import java.time.format.DateTimeFormatter
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import org.xml.sax.InputSource

@Serializable data class IncidentReport(
    val date: String, val registration: String, val flight: String, val title: String,
    val sourceUrl: String, val publishedAt: Long, val reason: String = "Diversion to Dublin reported.", val manual: Boolean = false, val hex: String? = null
)

/** Public report metadata only. No passenger details or article bodies are retained. */
class IncidentReports(private val file: Path? = null, private val clock: () -> Long = System::currentTimeMillis) {
    private val json = Json { ignoreUnknownKeys = true }
    private var reports = emptyList<IncidentReport>()
    private var writable = true
    private var storeHealthy = true
    @Volatile var status: String = "waiting"; private set
    init {
        if (file != null && Files.exists(file)) try {
            require(Files.size(file) <= 1_048_576)
            reports = json.decodeFromString<List<IncidentReport>>(Files.readString(file)).filter(::valid).take(256)
            status = "cached"
        } catch (_: Exception) { writable = false; storeHealthy = false; status = "unavailable" }
    }
    private fun valid(r: IncidentReport): Boolean = runCatching {
        LocalDate.parse(r.date)
        r.registration.matches(Regex("[A-Z0-9][A-Z0-9-]{1,19}")) && r.flight.matches(Regex("[A-Z0-9]{3,8}")) &&
            r.title.length <= 240 && r.reason.length <= 400 && r.sourceUrl.length <= 500 &&
            java.net.URI(r.sourceUrl).let { it.scheme == "https" && !it.host.isNullOrBlank() && it.userInfo == null }
    }.getOrDefault(false)
    @Synchronized fun merge(incoming: List<IncidentReport>) {
        val cutoff = clock() - 30 * 86_400_000L
        val combined = (reports + incoming.filter(::valid)).filter { it.publishedAt >= cutoff && it.publishedAt <= clock() + 300_000 }
            .distinctBy { listOf(it.date, it.registration, it.flight, it.sourceUrl) }.takeLast(256)
        if (combined == reports) return
        reports = combined
        if (file != null && writable) try {
            Files.createDirectories(file.toAbsolutePath().parent)
            val temp = file.resolveSibling(file.fileName.toString() + ".tmp")
            Files.writeString(temp, json.encodeToString(reports))
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: Exception) { storeHealthy = false; status = "unavailable" }
    }
    fun feedSucceeded(xml: String) { merge(parseFeed(xml)); status = if (storeHealthy) "live" else "unavailable" }
    fun feedFailed() { status = if (synchronized(this) { reports.isNotEmpty() }) "cached" else "unavailable" }
    @Synchronized fun priorityHexes(): Set<String> = reports.mapNotNull { it.hex?.uppercase() }.toSet()
    @Synchronized fun priorityRegistrations(): Set<String> = reports.map { it.registration }.toSet()
    private fun aliases(p: Passage): Set<String> {
        val callsign = p.flight?.trim()?.uppercase().orEmpty()
        val suffix = callsign.drop(3).takeIf { it.matches(Regex("[0-9]{1,4}")) }
        return listOfNotNull(callsign, p.reportedFlightNumber, p.reportedRoute?.flightNumber,
            if (suffix != null && p.airlineIata != null) p.airlineIata + suffix else null).filter { it.isNotBlank() }.toSet()
    }
    @Synchronized fun events(p: Passage, asOf: Long = clock()): List<FlightEvent> {
        val events = mutableListOf<FlightEvent>()
        val oldCode = p.squawk?.takeIf { it in setOf("7500", "7600", "7700") }
        val oldStatus = p.emergency?.lowercase()?.takeIf { it in setOf("general", "lifeguard", "minfuel", "nordo", "unlawful", "downed", "medical") }
        val signals = p.signals.merge(if (oldCode != null || oldStatus != null)
            FlightSignals(p.closestAt, p.closestAt, listOfNotNull(oldCode), listOfNotNull(oldStatus)) else FlightSignals())
        signals.emergencyFirstAt?.let { at ->
            if (at <= asOf) events.add(FlightEvent("emergency", "Emergency signal observed",
                "Receiver observed ${ (signals.codes + signals.statuses).joinToString(", ") }. This records a signal, not the cause or a continuing emergency.",
                at, signals.emergencyLastAt ?: at))
        }
        p.signals.possibleDiversionAt?.let { at ->
            if (at <= asOf) events.add(FlightEvent("possible-diversion", "Possible diversion", p.signals.diversionBasis ?: "Approach and reported route conflict; not confirmed.", at, at))
        }
        val day = Instant.ofEpochMilli(p.closestAt).atZone(Logbook.zone).toLocalDate().toString()
        for (r in reports) {
            if (r.publishedAt > asOf || r.date != day || !r.registration.equals(p.registration, true) || r.flight !in aliases(p)) continue
            if (p.closestAt !in (r.publishedAt - 24 * 3_600_000L)..(r.publishedAt + 12 * 3_600_000L)) continue
            val departing = MovementClassifier.assess(p).kind in setOf("departure", "likely-departure")
            events.add(FlightEvent("reported-diversion", if (departing) "Departure after reported diversion" else "Reported diversion",
                r.reason + if (departing) " This record is the onward departure, not the earlier approach." else "",
                p.firstSeenAt, p.lastSeenAt, r.title, r.sourceUrl, r.publishedAt))
        }
        return events.distinctBy { it.kind to it.sourceUrl }
    }
    companion object {
        fun parseFeed(xml: String): List<IncidentReport> {
            require(xml.toByteArray().size <= 1_048_576)
            val factory = DocumentBuilderFactory.newInstance()
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false)
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "")
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "")
            factory.isXIncludeAware = false; factory.isExpandEntityReferences = false
            val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(xml)))
            val nodes = doc.getElementsByTagName("item")
            val result = mutableListOf<IncidentReport>()
            for (i in 0 until minOf(nodes.length, 40)) {
                val item = nodes.item(i) as Element
                fun text(name: String) = item.getElementsByTagName(name).item(0)?.textContent.orEmpty()
                val title = text("title").take(240)
                val body = (title + " " + text("description") + " " + text("content:encoded")).replace(Regex("<[^>]*>"), " ")
                if (!Regex("\\bDublin\\b", RegexOption.IGNORE_CASE).containsMatchIn(body) ||
                    !Regex("\\bdiver(?:ted|sion|ting)\\b", RegexOption.IGNORE_CASE).containsMatchIn(body)) continue
                val published = runCatching { ZonedDateTime.parse(text("pubDate"), DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }.getOrNull() ?: continue
                val flights = Regex("\\b[A-Z]{2,3}[0-9]{1,4}\\b").findAll(title.uppercase()).map { it.value }.distinct().take(4).toList()
                val registrations = Regex("\\b(?:N[1-9][0-9]{0,4}[A-Z]{0,2}|[A-Z0-9]{1,2}-[A-Z0-9]{3,6})\\b").findAll(body.uppercase()).map { it.value }.distinct().take(4).toList()
                val reason = if (Regex("medical emergency", RegexOption.IGNORE_CASE).containsMatchIn(body))
                    "A medical diversion to Dublin was reported by AIRLIVE; the reason comes from the report, not receiver inference."
                    else "A diversion to Dublin was reported by AIRLIVE; the receiver does not establish the reason."
                for (flight in flights) for (registration in registrations) result.add(IncidentReport(
                    Instant.ofEpochMilli(published).atZone(Logbook.zone).toLocalDate().toString(), registration, flight,
                    title, text("link").trim(), published, reason))
            }
            return result
        }
    }
}
