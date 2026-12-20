package com.codingpitch.aircrafttracker.aircraft

import com.codingpitch.aircrafttracker.model.Aircraft
import com.codingpitch.aircrafttracker.model.LatLng
import com.codingpitch.aircrafttracker.routes.RouteLookupService
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import kotlinx.serialization.json.intOrNull

class AircraftService(
    private val dataClient: HttpClient,
    private val routeLookup: RouteLookupService,
    private val typeLookup: AircraftTypeLookup? = null,
    private val observer: com.codingpitch.aircrafttracker.history.LocalFlightObserver = com.codingpitch.aircrafttracker.history.LocalFlightObserver(com.codingpitch.aircrafttracker.history.IncidentReports())
) {
    private val here = LatLng(53.417032269941224, -6.14787466897715)

    suspend fun getAircraftData(): List<Aircraft> {
        val response: AircraftResponse = dataClient.get("/skyaware/data/aircraft.json").body()
        val results = mutableListOf<Aircraft>()
        response.aircraft.forEach { sourceAircraft ->
            if (sourceAircraft.lat != null &&
                sourceAircraft.lon != null &&
                (sourceAircraft.seen ?: 0.0) <= 30.0 &&
                (sourceAircraft.seen_pos ?: 0.0) <= 30.0) {
                val distanceInKm = here.distanceKmTo(LatLng(sourceAircraft.lat, sourceAircraft.lon))
                val military = MilitaryIdentity.classify(sourceAircraft.hex, sourceAircraft.flight, sourceAircraft.dbFlags)
                results.add(
                    Aircraft(
                        hex = sourceAircraft.hex,
                        militaryStatus = military.status,
                        militaryBasis = military.basis,
                        flight = sourceAircraft.flight?.trim(),
                        origin = "",
                        destination = "",
                        track = sourceAircraft.track,
                        mag_heading = sourceAircraft.mag_heading,
                        squawk = sourceAircraft.squawk,
                        emergency = sourceAircraft.emergency,
                        category = sourceAircraft.category,
                        lat = sourceAircraft.lat,
                        lon = sourceAircraft.lon,
                        distanceKm = kotlin.math.round(distanceInKm * 100) / 100,
                        distanceNm =
                            kotlin.math.round(distanceInKm * NAUTICAL_MILES_PER_KM * 100) / 100,
                        isWithinRange = distanceInKm <= HOME_RADIUS_KM,
                        altitudeFeet = sourceAircraft.alt_baro?.intOrNull,
                        verticalRate = sourceAircraft.baro_rate,
                        groundSpeedKnots = sourceAircraft.gs?.takeIf { it.isFinite() && it >= 0 },
                        indicatedAirspeedKnots = sourceAircraft.ias?.takeIf { it.isFinite() && it >= 0 },
                        seenSeconds = sourceAircraft.seen))
            }
        }
        // Enrich traffic in the 10 km zone; prefetch the nearest eight within 30 km.
        val sorted = results.sortedBy { it.distanceKm }
        return sorted.mapIndexed { index, aircraft ->
            if ((index >= 8 && !aircraft.isWithinRange && !(aircraft.altitudeFeet != null && aircraft.altitudeFeet <= 8000 && (aircraft.verticalRate ?: 0) < -200) && aircraft.squawk !in setOf("7500", "7600", "7700")) ||
                index >= 32 ||
                aircraft.distanceKm > 30.0)
                aircraft
            else {
                val type = typeLookup?.typeFor(aircraft.hex)
                val route = routeLookup.routeFor(aircraft.flight, aircraft)
                val status = route.statusFor(aircraft)
                val usable = status == "found"
                aircraft.copy(
                    origin = if (usable) route.origin?.label() else null,
                    destination = if (usable) route.destination?.label() else null,
                    originCode = if (usable) route.origin?.icao_code else null,
                    destinationCode = if (usable) route.destination?.icao_code else null,
                    routeStatus = status,
                    routeSource = if (usable) route.source else null,
                    airlineName = if (aircraft.flight?.startsWith("EAI") == true) "Aer Lingus Regional (Emerald Airlines)" else route.airline?.name,
                    airlineIcao = route.airline?.icao,
                    airlineIata = route.airline?.iata,
                    reportedFlightNumber = if (usable) route.reportedFlightNumber else null,
                    aircraftType = type?.label, aircraftTypeCode = type?.code, aircraftTypeSource = type?.source, registration = type?.registration,
                    registrationSource = if (type?.registration != null) type.registrationSource ?: type.source else null,
                    registrationCheckedAt = if (type?.registration != null) type.checkedAt else null,
                    reportedRoute = route.reported())
            }
        }.map(observer::observe)
    }

    companion object {
        const val HOME_RADIUS_KM = 10.0
        private const val NAUTICAL_MILES_PER_KM = 0.539956803
    }
}
