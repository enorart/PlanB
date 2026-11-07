package com.example.core.engine

import com.example.core.model.ArrivalSource
import com.example.core.model.Itinerary
import com.example.core.model.Leg
import com.example.core.model.OptionPlan
import com.example.core.model.RouteOption
import com.example.core.model.Segment
import com.example.core.model.Visit
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * Moteur d'enchaînement des segments. Fonction pure : aucune I/O, le temps courant est passé en paramètre.
 *
 * Pour une option, on prend les premiers départs possibles du premier train, puis on enchaîne
 * chaque segment (marche, train + marge de correspondance) jusqu'à l'arrivée.
 */
class RoutePlanner(
    private val zone: ZoneId = ZoneId.of("Europe/Paris"),
    /**
     * Un train absent de l'arrêt de descente est considéré comme « ne le desservant pas »
     * si l'horizon des données de cet arrêt dépasse son arrivée estimée d'au moins cette marge.
     */
    private val horizonSlack: Duration = Duration.ofMinutes(15),
    /** Arrondir l'heure d'arrivée à la minute inférieure avant d'ajouter la marge de correspondance. */
    private val roundArrivalToMinute: Boolean = true,
) {
    private val hhmm = DateTimeFormatter.ofPattern("HH:mm").withZone(zone)

    /**
     * @param visitsByStop passages par arrêt interrogé (clé = MonitoringRef).
     * @param maxItineraries nombre d'itinéraires (départs successifs du premier train) à produire.
     */
    fun plan(
        option: RouteOption,
        visitsByStop: Map<String, List<Visit>>,
        now: Instant,
        maxItineraries: Int = 3,
    ): OptionPlan {
        val firstRideIndex = option.segments.indexOfFirst { it is Segment.Ride }
        if (firstRideIndex < 0) {
            return OptionPlan(option, emptyList(), listOf("L'option ne contient aucun trajet en transport."))
        }
        val firstRide = option.segments[firstRideIndex] as Segment.Ride
        val walkBefore = option.segments.take(firstRideIndex)
            .filterIsInstance<Segment.Walk>()
            .fold(Duration.ZERO) { acc, w -> acc + w.duration }

        val problems = linkedSetOf<String>()
        val itineraries = mutableListOf<Itinerary>()

        val firstLegs = candidateLegs(firstRide, visitsByStop, readyAt = now + walkBefore)
        for (firstLeg in firstLegs) {
            if (itineraries.size >= maxItineraries) break
            when (val r = continueFrom(option, firstRideIndex, firstLeg, walkBefore, visitsByStop)) {
                is Step.Done -> itineraries += r.itinerary
                is Step.Failed -> problems += r.reason
            }
        }
        if (itineraries.isEmpty() && problems.isEmpty()) {
            problems += "Aucun départ ${firstRide.lineLabel} trouvé à ${firstRide.boardLabel} " +
                "vers ${firstRide.alightLabel} après ${hhmm.format(now + walkBefore)}."
        }
        return OptionPlan(option, itineraries, problems.toList())
    }

    private sealed interface Step {
        data class Done(val itinerary: Itinerary) : Step
        data class Failed(val reason: String) : Step
    }

    /** Construit l'itinéraire complet à partir d'un départ donné du premier train. */
    private fun continueFrom(
        option: RouteOption,
        firstRideIndex: Int,
        firstLeg: Leg.RideLeg,
        walkBefore: Duration,
        visitsByStop: Map<String, List<Visit>>,
    ): Step {
        val leaveAt = firstLeg.departure - walkBefore
        val legs = mutableListOf<Leg>()

        // Marches avant le premier train, recalées pour arriver pile au départ.
        var t = leaveAt
        for (seg in option.segments.take(firstRideIndex)) {
            if (seg is Segment.Walk) {
                legs += Leg.WalkLeg(seg, t, t + seg.duration)
                t += seg.duration
            }
        }
        // On part de chez soi pour arriver pile au départ : pas d'attente avant le premier train.
        legs += firstLeg.copy(readyAt = firstLeg.departure)
        t = firstLeg.arrival
        var previousWasRide = true

        for (seg in option.segments.drop(firstRideIndex + 1)) {
            when (seg) {
                is Segment.Walk -> {
                    legs += Leg.WalkLeg(seg, t, t + seg.duration)
                    t += seg.duration
                    previousWasRide = false
                }
                is Segment.Ride -> {
                    val readyAt = if (previousWasRide) readyAfterTransfer(t, seg.transferMargin) else t
                    // Temps de correspondance effectif (peut être un peu inférieur à la marge à cause de l'arrondi).
                    val transfer = Duration.between(t, readyAt)
                    val changeLeg = candidateLegs(seg, visitsByStop, readyAt, transfer).firstOrNull()
                    val previousRide = if (previousWasRide) legs.last() as Leg.RideLeg else null
                    val stayLeg = previousRide?.let { stayOnBoardLeg(seg, it, visitsByStop) }
                    // Rester à bord si le train actuel dessert aussi cet arrêt et n'arrive pas plus tard.
                    val leg = listOfNotNull(stayLeg, changeLeg).minByOrNull { it.arrival }
                        ?: return Step.Failed(
                            "Départ de ${hhmm.format(firstLeg.departure)} : aucune correspondance " +
                                "${seg.lineLabel} à ${seg.boardLabel} vers ${seg.alightLabel} " +
                                "après ${hhmm.format(readyAt)}."
                        )
                    legs += leg
                    t = leg.arrival
                    previousWasRide = true
                }
            }
        }
        return Step.Done(Itinerary(leaveAt = leaveAt, arrival = t, legs = legs))
    }

    /**
     * Le train du trajet [previous] continue-t-il vers l'arrêt de descente de [ride] ? Si oui, trajet
     * « rester à bord » : pas de marge de correspondance, l'attente est le temps d'arrêt en gare.
     * Ex. : le samedi, le H de Taverny s'arrête aussi à Saint-Denis → inutile de changer à Épinay.
     */
    private fun stayOnBoardLeg(
        ride: Segment.Ride,
        previous: Leg.RideLeg,
        visitsByStop: Map<String, List<Visit>>,
    ): Leg.RideLeg? {
        val journeyRef = previous.journeyRef ?: return null
        // Uniquement si l'arrêt est CONFIRMÉ en temps réel : rester à bord d'un train qui, finalement,
        // ne s'arrête pas (ex. H de Taverny en semaine à Saint-Denis) ferait rater la destination.
        return candidateLegs(ride, visitsByStop, readyAt = previous.arrival)
            .firstOrNull { it.journeyRef == journeyRef }
            ?.takeIf { it.arrivalSource == ArrivalSource.REAL_TIME }
            ?.copy(staysOnBoard = true)
    }

    /**
     * Heure à laquelle on est prêt sur le quai suivant après une correspondance.
     * Si [roundArrivalToMinute], l'heure d'arrivée est d'abord arrondie à la minute inférieure :
     * une marge de 5 min signifie « 5 minutes d'horloge » (arrivée 18:02:10 → prêt à 18:07:00),
     * cohérent avec l'affichage HH:mm. La marge étant volontairement large, ces secondes sont absorbées.
     */
    private fun readyAfterTransfer(arrival: Instant, margin: Duration): Instant {
        val base = if (roundArrivalToMinute) arrival.truncatedTo(ChronoUnit.MINUTES) else arrival
        return maxOf(arrival, base + margin) // jamais prêt avant d'être arrivé
    }

    /**
     * Départs possibles du segment [ride] à partir de [readyAt], triés, ne gardant que les trains
     * qui desservent l'arrêt de descente dans le bon sens.
     */
    private fun candidateLegs(
        ride: Segment.Ride,
        visitsByStop: Map<String, List<Visit>>,
        readyAt: Instant,
        transfer: Duration = Duration.ZERO,
    ): Sequence<Leg.RideLeg> {
        val boardVisits = visitsByStop[ride.boardStopRef].orEmpty()
            .asSequence()
            .filter { it.lineRef == ride.lineRef && !it.cancelled }
            .filter { v -> v.departureTime?.let { it >= readyAt } == true }
            .filter { v -> ride.directionFilter == null || v.destinationName.matches(ride.directionFilter) }
            .distinctBy { it.journeyRef ?: it }
            .sortedBy { it.departureTime }

        val alightVisits = visitsByStop[ride.alightStopRef].orEmpty().filter { it.lineRef == ride.lineRef }
        val alightByJourney = alightVisits.filter { it.journeyRef != null }.associateBy { it.journeyRef }
        // Horizon calculé sur les ARRIVÉES uniquement : à un terminus (ex. M14 à Pleyel), les départs
        // listés ne disent rien des trains qui arrivent.
        val alightHorizon = alightVisits.mapNotNull { it.arrivalTime }.maxOrNull()

        val realLegs = boardVisits.mapNotNull { board ->
            val departure = board.departureTime!!
            val match = board.journeyRef?.let { alightByJourney[it] }
            if (match != null) {
                // Même train trouvé à l'arrêt de descente : il doit y ARRIVER, et après être parti d'ici
                // (sinon c'est le sens inverse, ou une gare d'origine).
                val arrival = match.arrivalTime
                if (match.cancelled || arrival == null || arrival <= departure) return@mapNotNull null
                Leg.RideLeg(ride, board.journeyRef, board.destinationName, readyAt, departure, arrival, ArrivalSource.REAL_TIME, transfer, platform = board.platform)
            } else {
                // Absent de l'arrêt de descente : soit au-delà de l'horizon des données, soit ne le dessert pas.
                val estimated = departure + ride.typicalRide
                val withinHorizon = alightHorizon != null && alightHorizon >= estimated + horizonSlack
                if (withinHorizon) return@mapNotNull null
                // Sans données à la descente ni filtre de direction, impossible de vérifier le sens.
                if (alightHorizon == null && ride.directionFilter == null) return@mapNotNull null
                Leg.RideLeg(ride, board.journeyRef, board.destinationName, readyAt, departure, estimated, ArrivalSource.ESTIMATED, transfer, platform = board.platform)
            }
        }

        // Repli par fréquence (métro, tram…) : quand les passages connus sont épuisés — typiquement
        // parce que le temps réel ne couvre que ~10 min — on suppose un départ au pire une fréquence
        // après le dernier passage connu (ou après readyAt).
        val defaultHeadway = ride.fallbackHeadway ?: return realLegs
        val knownDepartures = visitsByStop[ride.boardStopRef].orEmpty()
            .filter { it.lineRef == ride.lineRef && !it.cancelled }
            .filter { v -> ride.directionFilter == null || v.destinationName.matches(ride.directionFilter) }
            .mapNotNull { it.departureTime }
            .distinct()
            .sorted()
        val headway = observedWorstHeadway(knownDepartures) ?: defaultHeadway
        val estimatedDeparture = maxOf(readyAt, knownDepartures.lastOrNull() ?: readyAt) + headway
        val fallbackLeg = Leg.RideLeg(
            segment = ride,
            journeyRef = null,
            destinationName = null,
            readyAt = readyAt,
            departure = estimatedDeparture,
            arrival = estimatedDeparture + ride.typicalRide,
            arrivalSource = ArrivalSource.ESTIMATED,
            transfer = transfer,
            departureEstimated = true,
            estimatedHeadway = headway,
        )
        return realLegs + sequenceOf(fallbackLeg)
    }

    /**
     * Fréquence observée : le plus grand écart entre deux départs consécutifs connus (hypothèse prudente,
     * qui s'adapte à l'heure et aux perturbations). Null s'il y a moins de 2 départs pour la mesurer.
     */
    private fun observedWorstHeadway(sortedDepartures: List<Instant>): Duration? =
        sortedDepartures.zipWithNext { a, b -> Duration.between(a, b) }.maxOrNull()

    private fun String?.matches(filter: String): Boolean = this?.contains(filter, ignoreCase = true) == true
}
