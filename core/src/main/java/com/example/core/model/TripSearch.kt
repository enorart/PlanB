package com.example.core.model

import java.time.Instant

/** Lieu trouvé par la recherche (gare, adresse, point d'intérêt), point de départ ou d'arrivée d'un déplacement. */
data class Place(
    val id: String,
    val name: String,
    val kind: Kind,
    val lon: Double,
    val lat: Double,
) {
    enum class Kind { STOP_AREA, ADDRESS, POI, OTHER }
}

/**
 * Option proposée par le calculateur d'itinéraires, prête à être enregistrée dans un [Journey].
 * [departure], [arrival] et [transfers] décrivent l'itinéraire d'exemple ayant servi à la construire
 * (affichage uniquement : le moteur recalcule tout en temps réel).
 */
data class TripProposal(
    val option: RouteOption,
    val departure: Instant,
    val arrival: Instant,
    val transfers: Int,
)

/** Quota d'appels lu dans les en-têtes de la dernière réponse (null si absent). */
data class ApiQuota(
    val remainingToday: Int?,
    val limitPerDay: Int?,
)
