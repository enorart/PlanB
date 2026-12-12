package fr.enorart.planb.core.model

import java.time.Instant

/** Un passage d'un véhicule à un arrêt, issu de l'API temps réel. */
data class Visit(
    /** Arrêt interrogé (MonitoringRef de la requête). */
    val stopRef: String,
    val lineRef: String,
    /** DatedVehicleJourneyRef : identique pour un même train dans toutes les gares (vérifié le 07/11/2026). */
    val journeyRef: String?,
    val destinationName: String?,
    val aimedDeparture: Instant?,
    val expectedDeparture: Instant?,
    val aimedArrival: Instant?,
    val expectedArrival: Instant?,
    val cancelled: Boolean,
    /** Voie / quai annoncé (ex. "2", "4"), si connu. */
    val platform: String? = null,
) {
    /** Heure de départ de l'arrêt : temps réel, sinon théorique. Null si le train ne fait que terminer ici. */
    val departureTime: Instant? get() = expectedDeparture ?: aimedDeparture

    /** Heure d'arrivée à l'arrêt : temps réel, sinon théorique. Null si le train part de cet arrêt (origine). */
    val arrivalTime: Instant? get() = expectedArrival ?: aimedArrival
}
