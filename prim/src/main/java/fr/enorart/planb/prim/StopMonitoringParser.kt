package fr.enorart.planb.prim

import fr.enorart.planb.core.model.Visit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import java.time.OffsetDateTime

/** Transforme une réponse stop-monitoring (SIRI Lite JSON) en [Visit] du modèle :core. */
object StopMonitoringParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    /**
     * @param requestedStopRef MonitoringRef de la requête : c'est la clé utilisée par le moteur
     *   (la réponse peut contenir un identifiant de quai différent).
     */
    fun parse(body: String, requestedStopRef: String): List<Visit> {
        val response = json.decodeFromString(SiriResponseDto.serializer(), body)
        return response.siri?.serviceDelivery?.stopMonitoringDelivery.orEmpty()
            .flatMap { it.monitoredStopVisit }
            .mapNotNull { it.toVisit(requestedStopRef) }
            // L'API renvoie parfois deux fois le même passage (même train, mêmes horaires).
            .distinctBy { listOf(it.lineRef, it.journeyRef, it.aimedDeparture, it.aimedArrival) }
    }

    private fun MonitoredStopVisitDto.toVisit(stopRef: String): Visit? {
        val journey = monitoredVehicleJourney ?: return null
        val lineRef = journey.lineRef.text() ?: return null
        val call = journey.monitoredCall ?: return null
        return Visit(
            stopRef = stopRef,
            lineRef = lineRef,
            journeyRef = journey.framedVehicleJourneyRef?.datedVehicleJourneyRef,
            destinationName = journey.destinationName.text(),
            aimedDeparture = call.aimedDepartureTime.toInstant(),
            expectedDeparture = call.expectedDepartureTime.toInstant(),
            aimedArrival = call.aimedArrivalTime.toInstant(),
            expectedArrival = call.expectedArrivalTime.toInstant(),
            cancelled = call.departureStatus.isCancelled() || call.arrivalStatus.isCancelled(),
            platform = (call.departurePlatformName.text() ?: call.arrivalPlatformName.text())
                ?.takeUnless { it.isBlank() || it.equals("unknown", ignoreCase = true) },
        )
    }

    private fun String?.isCancelled() = this.equals("cancelled", ignoreCase = true)

    private fun String?.toInstant(): Instant? = this?.let {
        runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull()
    }

    /** Extrait un texte de "x", {"value":"x"} ou [{"value":"x"}, ...]. */
    internal fun JsonElement?.text(): String? = when (this) {
        is JsonPrimitive -> if (isString) content else null
        is JsonObject -> this["value"].text()
        is JsonArray -> firstOrNull().text()
        else -> null
    }
}
