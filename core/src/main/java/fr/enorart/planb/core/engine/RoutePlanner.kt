package fr.enorart.planb.core.engine

import fr.enorart.planb.core.model.Itinerary
import fr.enorart.planb.core.model.Leg
import fr.enorart.planb.core.model.OptionPlan
import fr.enorart.planb.core.model.PlanProblem
import fr.enorart.planb.core.model.RouteOption
import fr.enorart.planb.core.model.Segment
import fr.enorart.planb.core.model.Visit
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * Moteur d'enchaînement des segments. Fonction pure : aucune I/O, le temps courant est passé en paramètre.
 *
 * Pour une option, on prend les premiers départs possibles du premier train, puis on enchaîne
 * chaque segment (marche, train + marge de correspondance) jusqu'à l'arrivée.
 */
class RoutePlanner(
    /**
     * Un train absent de l'arrêt de descente est considéré comme « ne le desservant pas »
     * si l'horizon des données de cet arrêt dépasse son arrivée estimée d'au moins cette marge.
     */
    private val horizonSlack: Duration = Duration.ofMinutes(15),
    /** Arrondir l'heure d'arrivée à la minute inférieure avant d'ajouter la marge de correspondance. */
    private val roundArrivalToMinute: Boolean = true,
    /** Fenêtre d'exploration des départs du premier train (pour trouver le départ le plus tardif utile). */
    private val searchWindow: Duration = Duration.ofMinutes(90),
    /** Durée couverte par la série de départs estimés (repli par fréquence). */
    private val fallbackSpan: Duration = Duration.ofMinutes(120),
) {
    /**
     * @param visitsByStop passages par arrêt interrogé (clé = MonitoringRef). Un arrêt absent est un arrêt dont les
     *   données sont indisponibles (appel en échec) : liste vide = interrogé, aucun passage.
     * @param maxItineraries nombre d'itinéraires à produire, triés par heure de départ. Seuls les itinéraires
     *   non dominés sont gardés : pour une même arrivée, on part le plus tard possible.
     */
    fun plan(
        option: RouteOption,
        visitsByStop: Map<String, List<Visit>>,
        now: Instant,
        maxItineraries: Int = 3,
    ): OptionPlan {
        val firstRideIndex = option.firstRideIndex
        if (firstRideIndex < 0) {
            return OptionPlan(option, emptyList(), listOf(PlanProblem.NoRide))
        }
        val firstRide = option.segments[firstRideIndex] as Segment.Ride
        // Départs de chaque trajet, préparés une fois pour tous les départs explorés.
        val departures = option.segments.map { (it as? Segment.Ride)?.let { ride -> departures(ride, visitsByStop) } }
        val walkBefore = option.walkBeforeFirstRide

        // Seul l'échec du premier départ est retenu : les départs suivants échouent pour la même raison
        // (ex. plus de correspondance ce soir) et répéter le message n'apporte rien.
        var firstProblem: PlanProblem? = null
        val itineraries = mutableListOf<Itinerary>()

        val earliestBoarding = now + walkBefore
        val firstCandidates = departures[firstRideIndex]!!.candidateLegs(readyAt = earliestBoarding)
        val firstLegs = firstCandidates.takeWhile { it.departure <= earliestBoarding + searchWindow }
        for (firstLeg in firstLegs) {
            // Plan B du premier train : le départ suivant, si l'on rate celui-ci (même au-delà de searchWindow).
            val withNext = firstLeg.withNextFrom(firstCandidates)
            when (val r = continueFrom(option, withNext, departures)) {
                is Step.Done -> addIfNotDominated(itineraries, r.itinerary)
                is Step.Failed -> if (firstProblem == null) firstProblem = r.reason
            }
        }
        if (itineraries.isNotEmpty()) {
            // Les échecs de départs écartés n'intéressent pas l'utilisateur s'il existe un itinéraire.
            return OptionPlan(option, itineraries.sortedBy { it.leaveAt }.take(maxItineraries), emptyList())
        }
        // Données manquantes (réseau coupé, erreur PRIM)
        val unavailable = unavailableStops(option, visitsByStop)
        val problem = when {
            unavailable.isNotEmpty() -> PlanProblem.DataUnavailable(unavailable)
            firstProblem != null -> firstProblem
            else -> PlanProblem.NoDeparture(firstRide, earliestBoarding)
        }
        return OptionPlan(option, emptyList(), listOf(problem))
    }

    /** Noms des arrêts de l'option absents de [visitsByStop], dans l'ordre du trajet. */
    private fun unavailableStops(option: RouteOption, visitsByStop: Map<String, List<Visit>>): List<String> =
        option.segments.filterIsInstance<Segment.Ride>()
            .flatMap { listOf(it.boardStopRef to it.boardLabel, it.alightStopRef to it.alightLabel) }
            .filter { (ref, _) -> ref !in visitsByStop }
            .map { (_, label) -> label }
            .distinct()

    /**
     * Dominance : un itinéraire qui part plus tôt (ou en même temps) et arrive plus tard (ou en même temps)
     * qu'un autre est inutile. Mieux vaut attendre chez soi que sur un quai de correspondance.
     */
    private fun addIfNotDominated(kept: MutableList<Itinerary>, candidate: Itinerary) {
        if (kept.any { it.leaveAt >= candidate.leaveAt && it.arrival <= candidate.arrival }) return
        kept.removeAll { it.leaveAt <= candidate.leaveAt && it.arrival >= candidate.arrival }
        kept += candidate
    }

    private sealed interface Step {
        data class Done(val itinerary: Itinerary) : Step
        data class Failed(val reason: PlanProblem) : Step
    }

    /** Construit l'itinéraire complet à partir d'un départ donné du premier train. */
    private fun continueFrom(option: RouteOption, firstLeg: Leg.RideLeg, departures: List<LineDepartures?>): Step {
        // Marches avant le premier train, recalées pour arriver sur le quai à l'heure.
        val onPlatform = firstLeg.onPlatform
        val leaveAt = onPlatform - option.walkBeforeFirstRide
        val legs = mutableListOf<Leg>()
        legs += walksFrom(leaveAt, option.walksBeforeFirstRide)
        legs += firstLeg.copy(readyAt = onPlatform)
        var t = firstLeg.arrival
        var previousWasRide = true

        for (i in option.firstRideIndex + 1 until option.segments.size) {
            when (val seg = option.segments[i]) {
                is Segment.Walk -> {
                    legs += Leg.WalkLeg(seg, t, t + seg.duration)
                    t += seg.duration
                    previousWasRide = false
                }
                is Segment.Ride -> {
                    val readyAt = if (previousWasRide) readyAfterTransfer(t, seg.transferMargin) else t
                    // Temps de correspondance effectif (peut être un peu inférieur à la marge à cause de l'arrondi).
                    val transfer = Duration.between(t, readyAt)
                    val previousRide = if (previousWasRide) legs.last() as Leg.RideLeg else null
                    val leg = departures[i]!!.nextLeg(readyAt, transfer, previousRide)
                        ?: return Step.Failed(PlanProblem.NoConnection(firstLeg.departure, seg, readyAt))
                    legs += leg
                    t = leg.arrival
                    previousWasRide = true
                }
            }
        }
        return Step.Done(Itinerary(leaveAt = leaveAt, arrival = t, legs = legs))
    }

    /** Départs de la ligne de [ride] à partir des passages temps réel, avec les réglages de ce moteur. */
    internal fun departures(ride: Segment.Ride, visitsByStop: Map<String, List<Visit>>) =
        LineDepartures(ride, visitsByStop, horizonSlack, fallbackSpan)

    /**
     * Heure à laquelle on est prêt sur le quai suivant après une correspondance.
     * Si [roundArrivalToMinute], l'heure d'arrivée est d'abord arrondie à la minute inférieure :
     * une marge de 5 min signifie « 5 minutes d'horloge » (arrivée 18:02:10 → prêt à 18:07:00),
     * cohérent avec l'affichage HH:mm. La marge étant volontairement large, ces secondes sont absorbées.
     */
    internal fun readyAfterTransfer(arrival: Instant, margin: Duration): Instant {
        val base = if (roundArrivalToMinute) arrival.truncatedTo(ChronoUnit.MINUTES) else arrival
        return maxOf(arrival, base + margin) // jamais prêt avant d'être arrivé
    }
}

/** Marches [walks] enchaînées à partir de [start] (ex. du point A au premier quai). */
internal fun walksFrom(start: Instant, walks: List<Segment.Walk>): List<Leg.WalkLeg> {
    var t = start
    return walks.map { walk -> Leg.WalkLeg(walk, t, t + walk.duration).also { t += walk.duration } }
}
