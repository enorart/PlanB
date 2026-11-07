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
    /** Fenêtre d'exploration des départs du premier train (pour trouver le départ le plus tardif utile). */
    private val searchWindow: Duration = Duration.ofMinutes(90),
    /** Durée couverte par la série de départs estimés (repli par fréquence). */
    private val fallbackSpan: Duration = Duration.ofMinutes(120),
) {
    private val hhmm = DateTimeFormatter.ofPattern("HH:mm").withZone(zone)

    /**
     * @param visitsByStop passages par arrêt interrogé (clé = MonitoringRef).
     * @param maxItineraries nombre d'itinéraires à produire, triés par heure de départ. Seuls les itinéraires
     *   non dominés sont gardés : pour une même arrivée, on part le plus tard possible.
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

        // Seul l'échec du premier départ est retenu : les départs suivants échouent pour la même raison
        // (ex. plus de correspondance ce soir) et répéter le message n'apporte rien.
        var firstProblem: String? = null
        val itineraries = mutableListOf<Itinerary>()

        val earliestBoarding = now + walkBefore
        val firstLegs = candidateLegs(firstRide, visitsByStop, readyAt = earliestBoarding)
            .takeWhile { it.departure <= earliestBoarding + searchWindow }
        for (firstLeg in firstLegs) {
            when (val r = continueFrom(option, firstRideIndex, firstLeg, walkBefore, visitsByStop)) {
                is Step.Done -> addIfNotDominated(itineraries, r.itinerary)
                is Step.Failed -> if (firstProblem == null) firstProblem = r.reason
            }
        }
        if (itineraries.isNotEmpty()) {
            // Les échecs de départs écartés n'intéressent pas l'utilisateur s'il existe un itinéraire.
            return OptionPlan(option, itineraries.sortedBy { it.leaveAt }.take(maxItineraries), emptyList())
        }
        val problem = firstProblem
            ?: ("Aucun départ ${firstRide.lineLabel} trouvé à ${firstRide.boardLabel} " +
                "vers ${firstRide.alightLabel} après ${hhmm.format(now + walkBefore)}.")
        return OptionPlan(option, emptyList(), listOf(problem))
    }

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
        // Départ temps réel : on arrive sur le quai pile au départ, sans attente.
        // Départ estimé (fréquence) : il faut être sur le quai à readyAt, l'attente est « au plus » une fréquence.
        val onPlatform = if (firstLeg.departureEstimated) firstLeg.readyAt else firstLeg.departure
        val leaveAt = onPlatform - walkBefore
        val legs = mutableListOf<Leg>()

        // Marches avant le premier train, recalées pour arriver sur le quai à l'heure.
        var t = leaveAt
        for (seg in option.segments.take(firstRideIndex)) {
            if (seg is Segment.Walk) {
                legs += Leg.WalkLeg(seg, t, t + seg.duration)
                t += seg.duration
            }
        }
        legs += firstLeg.copy(readyAt = onPlatform)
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

        // Destinations des trains CONFIRMÉS dans le bon sens (retrouvés à la descente, arrivée après le départ).
        // Au-delà de l'horizon, seul un train de même destination est accepté : sinon un train en sens
        // inverse (ex. le soir à Taverny, uniquement des H vers Persan-Beaumont) passerait pour un train
        // « pas encore visible » à la descente.
        // Tous les passages listés servent de preuve, y compris ceux déjà partis.
        val lineVisits = visitsByStop[ride.boardStopRef].orEmpty().filter { it.lineRef == ride.lineRef && it.departureTime != null }
        val confirmedDestinations = lineVisits.filter { board ->
            val arrival = board.journeyRef?.let { alightByJourney[it] }?.arrivalTime
            arrival != null && arrival > board.departureTime!!
        }.map { it.destinationName }.toSet()
        // Destinations RÉFUTÉES : un train vers cette destination, couvert par l'horizon de la descente, n'y passe
        // pas. La destination a donc plusieurs itinéraires (ex. H Gare du Nord → Persan-Beaumont via Taverny OU via
        // Montsoult) et ne prouve plus rien au-delà de l'horizon.
        val refutedDestinations = lineVisits.filter { board ->
            !board.cancelled && (board.journeyRef == null || board.journeyRef !in alightByJourney) &&
                alightHorizon != null && alightHorizon >= board.departureTime!! + ride.typicalRide + horizonSlack
        }.map { it.destinationName }.toSet()
        val provenDestinations = confirmedDestinations - refutedDestinations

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
                // Sens non vérifiable : accepté seulement via le filtre de direction de l'option (déjà appliqué
                // à la montée) ou une destination confirmée dans le bon sens et jamais réfutée.
                if (ride.directionFilter == null && board.destinationName !in provenDestinations) return@mapNotNull null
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
        // Série de départs estimés, un par fréquence : « sur le quai à X → parti au plus tard à X + fréquence ».
        // La série permet aussi de partir plus tard (voir la dominance dans plan()). Bornée à fallbackSpan.
        val start = maxOf(readyAt, knownDepartures.lastOrNull() ?: readyAt)
        val fallbackLegs = generateSequence(start) { it + headway }
            .takeWhile { it < start + fallbackSpan }
            .mapIndexed { k, onPlatform ->
                val departure = onPlatform + headway
                Leg.RideLeg(
                    segment = ride,
                    journeyRef = null,
                    destinationName = null,
                    // k = 0 : l'heure où l'on est réellement prêt ; ensuite, l'heure où il faut être sur le quai.
                    readyAt = if (k == 0) readyAt else onPlatform,
                    departure = departure,
                    arrival = departure + ride.typicalRide,
                    arrivalSource = ArrivalSource.ESTIMATED,
                    transfer = transfer,
                    departureEstimated = true,
                    estimatedHeadway = headway,
                )
            }
        return realLegs + fallbackLegs
    }

    /**
     * Fréquence observée : le plus grand écart entre deux départs consécutifs connus (hypothèse prudente,
     * qui s'adapte à l'heure et aux perturbations). Null s'il y a moins de 2 départs pour la mesurer.
     */
    private fun observedWorstHeadway(sortedDepartures: List<Instant>): Duration? =
        sortedDepartures.zipWithNext { a, b -> Duration.between(a, b) }.maxOrNull()

    private fun String?.matches(filter: String): Boolean = this?.contains(filter, ignoreCase = true) == true
}
