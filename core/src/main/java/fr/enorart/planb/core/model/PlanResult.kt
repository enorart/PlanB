package fr.enorart.planb.core.model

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

    val duration: Duration get() = Duration.between(start, end)

    data class WalkLeg(val segment: Segment.Walk, override val start: Instant, override val end: Instant) : Leg

    /**
     * Un trajet en transport. Chronologie : arrivée du segment précédent → [transfer] (marge de
     * correspondance) → [readyAt] sur le quai → [wait] → [departure] → trajet → [arrival].
     */
    data class RideLeg(
        val segment: Segment.Ride,
        val journeyRef: String?,
        val destinationName: String?,
        /** Heure à laquelle on est prêt sur le quai (arrivée précédente + marge de correspondance). */
        val readyAt: Instant,
        val departure: Instant,
        val arrival: Instant,
        val arrivalSource: ArrivalSource,
        /** Marge de correspondance appliquée avant ce trajet (zéro si le segment précédent n'est pas un trajet). */
        val transfer: Duration = Duration.ZERO,
        /** Départ estimé d'après la fréquence de la ligne (pas de passage temps réel connu). */
        val departureEstimated: Boolean = false,
        /** Si [departureEstimated] : fréquence utilisée (mesurée sur les passages connus, sinon valeur par défaut). */
        val estimatedHeadway: Duration? = null,
        /** Voie de départ annoncée, si connue. */
        val platform: String? = null,
        /**
         * On reste dans le même train que le trajet précédent (il dessert aussi cet arrêt) :
         * pas de correspondance, [wait] = temps d'arrêt du train en gare.
         */
        val staysOnBoard: Boolean = false,
        /**
         * Plan B (tout trajet, premier compris, hors « rester à bord ») : départ suivant de la même ligne vers le même
         * arrêt de descente, si l'on rate celui-ci. Null si aucun n'est connu (ou sans objet).
         */
        val next: NextDeparture? = null,
    ) : Leg {
        override val start: Instant get() = departure
        override val end: Instant get() = arrival

        /** Attente sur le quai, une fois la correspondance faite. */
        val wait: Duration get() = Duration.between(readyAt, departure)

        /** Temps passé dans le véhicule. */
        val rideDuration: Duration get() = Duration.between(departure, arrival)
    }
}

/**
 * Un itinéraire concret : partir à [leaveAt], arriver à [arrival].
 * Décomposition : [walkTime] + [transferTime] + [waitTime] + [rideTime] = [duration].
 */
data class Itinerary(
    val leaveAt: Instant,
    val arrival: Instant,
    val legs: List<Leg>,
) {
    val duration: Duration get() = Duration.between(leaveAt, arrival)
    val isEstimated: Boolean
        get() = legs.any { it is Leg.RideLeg && (it.arrivalSource == ArrivalSource.ESTIMATED || it.departureEstimated) }

    val rideLegs: List<Leg.RideLeg> get() = legs.filterIsInstance<Leg.RideLeg>()

    /** Nombre de changements de véhicule (rester à bord n'en est pas un). */
    val changeCount: Int get() = rideLegs.drop(1).count { !it.staysOnBoard }

    val walkTime: Duration get() = legs.filterIsInstance<Leg.WalkLeg>().sumDurations { it.duration }
    val rideTime: Duration get() = rideLegs.sumDurations { it.rideDuration }
    val transferTime: Duration get() = rideLegs.sumDurations { it.transfer }
    val waitTime: Duration get() = rideLegs.sumDurations { it.wait }
}

private inline fun <T> List<T>.sumDurations(selector: (T) -> Duration): Duration =
    fold(Duration.ZERO) { acc, item -> acc + selector(item) }

/** Résultat du calcul pour une option : itinéraires possibles (triés par départ) et problèmes rencontrés. */
data class OptionPlan(
    val option: RouteOption,
    val itineraries: List<Itinerary>,
    /** Raisons de l'absence d'itinéraire (vide s'il y en a un). */
    val problems: List<PlanProblem>,
) {
    val status: PlanStatus
        get() = when {
            itineraries.isEmpty() -> PlanStatus.IMPOSSIBLE
            itineraries.first().isEstimated -> PlanStatus.DEGRADED
            else -> PlanStatus.OK
        }
}

/** Départ suivant, si l'on rate un train (premier train ou correspondance). [estimated] : d'après la fréquence (« au plus tard »). */
data class NextDeparture(val departure: Instant, val estimated: Boolean)
