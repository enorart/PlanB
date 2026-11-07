package com.example.core.model

import java.time.Duration
import java.time.Instant

enum class PlanStatus {
    /** Meilleur itinéraire entièrement en temps réel. */
    OK,

    /** Meilleur itinéraire trouvé, mais au moins une arrivée est estimée (repli typicalRide). */
    DEGRADED,

    /** Aucun itinéraire possible avec les données disponibles. */
    IMPOSSIBLE,
}

enum class ArrivalSource { REAL_TIME, ESTIMATED }

sealed interface Leg {
    val start: Instant
    val end: Instant

    data class WalkLeg(val segment: Segment.Walk, override val start: Instant, override val end: Instant) : Leg

    data class RideLeg(
        val segment: Segment.Ride,
        val journeyRef: String?,
        val destinationName: String?,
        /** Heure à laquelle on est prêt sur le quai (arrivée précédente + marge). */
        val readyAt: Instant,
        val departure: Instant,
        val arrival: Instant,
        val arrivalSource: ArrivalSource,
    ) : Leg {
        override val start: Instant get() = departure
        override val end: Instant get() = arrival
        val wait: Duration get() = Duration.between(readyAt, departure)
    }
}

/** Un itinéraire concret : partir à [leaveAt], arriver à [arrival]. */
data class Itinerary(
    val leaveAt: Instant,
    val arrival: Instant,
    val legs: List<Leg>,
) {
    val duration: Duration get() = Duration.between(leaveAt, arrival)
    val isEstimated: Boolean
        get() = legs.any { it is Leg.RideLeg && it.arrivalSource == ArrivalSource.ESTIMATED }
    val rideCount: Int get() = legs.count { it is Leg.RideLeg }
}

/** Résultat du calcul pour une option : itinéraires possibles (triés par départ) et problèmes rencontrés. */
data class OptionPlan(
    val option: RouteOption,
    val itineraries: List<Itinerary>,
    val problems: List<String>,
) {
    val status: PlanStatus
        get() = when {
            itineraries.isEmpty() -> PlanStatus.IMPOSSIBLE
            itineraries.first().isEstimated -> PlanStatus.DEGRADED
            else -> PlanStatus.OK
        }
}
