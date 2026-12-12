package fr.enorart.planb.core.engine

import fr.enorart.planb.core.model.ArrivalSource
import fr.enorart.planb.core.model.ChangeReason
import fr.enorart.planb.core.model.EarlierTrain
import fr.enorart.planb.core.model.Itinerary
import fr.enorart.planb.core.model.Leg
import fr.enorart.planb.core.model.NextDeparture
import fr.enorart.planb.core.model.PlanProblem
import fr.enorart.planb.core.model.RideChoice
import fr.enorart.planb.core.model.RouteOption
import fr.enorart.planb.core.model.Segment
import fr.enorart.planb.core.model.TrackedRide
import fr.enorart.planb.core.model.TrackedTrip
import fr.enorart.planb.core.model.TripChange
import fr.enorart.planb.core.model.Visit
import java.time.Duration
import java.time.Instant

/** Où en est-on du trajet suivi (déduit de l'heure, sans localisation). */
enum class TripPhase {
    /** Pas encore parti du point A. */
    NOT_LEFT,
    WALKING,

    /** Correspondance (marche entre deux trains, marge). */
    TRANSFER,

    /** Sur le quai, en attendant le train. */
    WAITING,
    ON_BOARD,
    ARRIVED,
}

/** Résultat d'un calcul de suivi. */
data class TripStatus(
    /** Suivi mis à jour (trains choisis, dernières valeurs connues) : à enregistrer. */
    val trip: TrackedTrip,
    /** Itinéraire à jour ; partiel (s'arrête avant le train manquant) si [problem] n'est pas null. */
    val itinerary: Itinerary,
    val phase: TripPhase,
    /** Index (dans [Itinerary.legs], égal à celui du segment) de l'étape en cours ; null avant le départ ou à l'arrivée. */
    val currentLegIndex: Int?,
    /** Problème bloquant ou alerte sur un train à bord (« aucun train », « arrêt supprimé »). */
    val problem: PlanProblem?,
    /** Le suivi peut s'arrêter (arrivée dépassée de [TripTracker.finishedAfter]). */
    val finished: Boolean,
) {
    /** Retard à l'arrivée par rapport à l'heure prévue au moment du clic (négatif = en avance). */
    val arrivalDelay: Duration get() = Duration.between(trip.plannedArrival, itinerary.arrival)
}

/**
 * Suivi d'un trajet commencé (fonction pure : aucune I/O, le temps courant est passé en paramètre).
 *
 * Contrairement à [RoutePlanner.plan], qui cherche le prochain départ depuis maintenant, le suivi garde les trains
 * choisis au clic. Chaque segment a un état ([RideChoice]) qui décide de sa règle :
 * - [RideChoice.Train] : gardé tant qu'il reste valable (mêmes règles que le moteur : non supprimé, dessert la descente,
 *   part après l'heure où l'on est prêt), sinon remplacé par le premier train suivant ([TripChange]) ; une fois parti,
 *   figé, son arrivée lue à la gare de descente (dernière valeur connue s'il n'y est plus listé) ;
 * - [RideChoice.Estimated] : rechoisi à chaque calcul, figé une fois l'heure passée ;
 * - [RideChoice.Advance] : avancé si une correspondance plus tôt est possible (train d'avant pris avant) ;
 * - [RideChoice.ToChoose] : premier train valable (« J'ai raté ce train »).
 * Données d'une gare indisponibles (réseau) : les dernières valeurs connues sont gardées, rien n'est remplacé.
 */
class TripTracker(
    private val planner: RoutePlanner,
    /** Le suivi se termine ce délai après l'arrivée (à l'heure d'arrivée par défaut, choix de l'utilisatrice). */
    val finishedAfter: Duration = Duration.ZERO,
    /**
     * Une fois parti du point A (ou en rattrapage), le premier train choisi reste suivi s'il part jusqu'à ce délai plus
     * tôt que l'heure où l'on devait être sur le quai. Sans localisation, cette heure n'est qu'une estimation figée au
     * départ (heure de départ conseillée + marche) : un train qui rattrape quelques secondes ou une minute de retard ne
     * doit pas passer pour raté (constaté le 07/12/2026 : H de 08:05 remplacé par celui de 08:20). Au-delà, il est
     * remplacé comme avant.
     */
    val firstTrainAdvanceTolerance: Duration = Duration.ofMinutes(2),
) {

    /** Commence le suivi de [itinerary] (calculé par [RoutePlanner.plan] pour [option]). */
    fun start(journeyId: String, option: RouteOption, itinerary: Itinerary, now: Instant): TrackedTrip {
        val rides = itinerary.legs.mapIndexedNotNull { index, leg ->
            (leg as? Leg.RideLeg)?.let {
                TrackedRide(
                    segmentIndex = index,
                    choice = choiceOf(it),
                    plannedDeparture = it.departure,
                    plannedArrival = it.arrival,
                    departure = it.departure,
                    arrival = it.arrival,
                    departureEstimated = it.departureEstimated,
                    arrivalEstimated = it.arrivalSource == ArrivalSource.ESTIMATED,
                    platform = it.platform,
                    staysOnBoard = it.staysOnBoard,
                    nextDeparture = it.next?.departure,
                    nextEstimated = it.next?.estimated ?: false,
                )
            }
        }
        return TrackedTrip(journeyId, option, now, itinerary.leaveAt, itinerary.arrival, rides)
    }

    /**
     * « J'ai raté ce train » : au prochain calcul, le premier train qui part après le train raté (et pas avant
     * maintenant). Sans effet si un train est déjà à choisir pour ce segment (calcul pas encore fait) : un double appui
     * ne note pas deux changements.
     */
    fun markMissed(trip: TrackedTrip, segmentIndex: Int, now: Instant): TrackedTrip = trip.copy(
        rides = trip.rides.map {
            if (it.segmentIndex != segmentIndex || it.choice is RideChoice.ToChoose) it
            else it.copy(
                choice = RideChoice.ToChoose(ChangeReason.MISSED_BY_USER, notBefore = now),
                missedDeparture = it.departure,
                staysOnBoard = false, earlier = emptyList(), nextDeparture = null, nextEstimated = false,
            )
        },
    )

    /**
     * « J'ai pris le train d'avant » : le train [journeyRef] (un des [TrackedRide.earlier] du segment [segmentIndex])
     * remplace le train choisi. Les trains suivants pas encore pris sont à avancer ([RideChoice.Advance]) : la
     * correspondance peut être plus tôt, en chaîne. Sans effet si le train est inconnu.
     */
    fun markTakenEarlier(trip: TrackedTrip, segmentIndex: Int, journeyRef: String, now: Instant): TrackedTrip {
        val ride = trip.ride(segmentIndex) ?: return trip
        val train = ride.earlier.firstOrNull { it.journeyRef == journeyRef } ?: return trip
        val seg = trip.option.segments[segmentIndex] as Segment.Ride
        val change = TripChange(now, segmentIndex, seg.lineLabel, ChangeReason.TAKEN_EARLIER, ride.departure, train.departure)
        val taken = ride.copy(
            choice = RideChoice.Train(train.journeyRef, takenByUser = true),
            departure = train.departure,
            arrival = train.arrival,
            departureEstimated = false,
            arrivalEstimated = train.arrivalEstimated,
            platform = train.platform ?: ride.platform,
            staysOnBoard = false,
            earlier = emptyList(),
            // Le train prévu devient le Plan B du train d'avant.
            nextDeparture = ride.departure,
            nextEstimated = ride.departureEstimated,
        )
        return trip.copy(
            rides = trip.rides.map {
                val choice = it.choice
                when {
                    it.segmentIndex == segmentIndex -> taken
                    it.segmentIndex > segmentIndex && now < it.departure && choice is RideChoice.Train && !choice.takenByUser ->
                        it.copy(choice = RideChoice.Advance(choice.journeyRef))
                    else -> it
                }
            },
            changes = trip.changes + change,
        )
    }

    fun track(trip: TrackedTrip, visitsByStop: Map<String, List<Visit>>, now: Instant): TripStatus {
        val option = trip.option
        val firstRideIndex = option.firstRideIndex
        val notLeft = now < trip.leaveAt

        val rides = trip.rides.associateBy { it.segmentIndex }.toMutableMap()
        val changes = trip.changes.toMutableList()
        val legs = mutableListOf<Leg>()
        var problem: PlanProblem? = null
        var leaveAt = trip.leaveAt

        // Pas encore parti : le premier train décide de l'heure de départ (un train en retard laisse partir plus tard).
        var t = if (notLeft) now + option.walkBeforeFirstRide else trip.leaveAt + option.walkBeforeFirstRide
        var previousRide: Leg.RideLeg? = null

        for ((i, seg) in option.segments.withIndex()) {
            // Les marches avant le premier train sont ajoutées avec lui, une fois l'heure de départ connue.
            if (i < firstRideIndex) continue
            when (seg) {
                is Segment.Walk -> {
                    legs += Leg.WalkLeg(seg, t, t + seg.duration)
                    t += seg.duration
                    previousRide = null
                }
                is Segment.Ride -> {
                    val tracked = rides[i] ?: return broken(trip, legs, leaveAt, now)
                    val readyAt = readyAt(seg, tracked, t, previousRide)
                    // Premier train, déjà parti du point A : tolérance si le train avance son départ (voir le constructeur).
                    val tolerance = if (i == firstRideIndex && !notLeft) firstTrainAdvanceTolerance else Duration.ZERO
                    val resolved = RideStep(seg, tracked, previousRide, readyAt, Duration.between(t, readyAt), visitsByStop, now, tolerance)
                        .resolve()
                    if (resolved.change != null) changes += resolved.change
                    rides[i] = resolved.tracked
                    if (resolved.problem != null) problem = resolved.problem
                    val leg = resolved.leg ?: break

                    if (i == firstRideIndex) {
                        if (notLeft) leaveAt = maxOf(now, leg.onPlatform - option.walkBeforeFirstRide)
                        val walks = walksFrom(leaveAt, option.walksBeforeFirstRide)
                        legs += walks
                        legs += leg.copy(readyAt = minOf(walks.lastOrNull()?.end ?: leaveAt, leg.departure))
                    } else {
                        legs += leg
                    }
                    t = leg.arrival
                    previousRide = leg
                }
            }
        }

        val updated = trip.copy(leaveAt = leaveAt, rides = trip.rides.map { rides[it.segmentIndex] ?: it }, changes = changes)
        val complete = legs.size == option.segments.size
        val itinerary = Itinerary(leaveAt, if (complete) t else legs.lastOrNull()?.end ?: leaveAt, legs)
        val (phase, current) = phaseOf(itinerary, now)
        return TripStatus(
            trip = updated,
            itinerary = itinerary,
            phase = phase,
            currentLegIndex = current,
            problem = problem ?: if (!complete) PlanProblem.TripIncomplete else null,
            finished = complete && now >= itinerary.arrival + finishedAfter,
        )
    }

    /**
     * Gares à interroger pour la suite du trajet : celles des trains pas encore arrivés ; la montée seulement si le train
     * n'est pas encore parti, ou s'il reste à choisir (« J'ai raté », éventuellement après l'heure de départ prévue).
     */
    fun remainingStopRefs(trip: TrackedTrip, now: Instant): Set<String> = remainingRides(trip, now)
        .flatMap { (seg, ride) ->
            val boarded = now >= ride.departure && ride.choice !is RideChoice.ToChoose
            if (boarded) listOf(seg.alightStopRef) else listOf(seg.boardStopRef, seg.alightStopRef)
        }
        .toSet()

    /** Lignes encore à emprunter (ou en cours), pour l'info trafic. */
    fun remainingLineRefs(trip: TrackedTrip, now: Instant): Set<String> =
        remainingRides(trip, now).map { (seg, _) -> seg.lineRef }.toSet()

    private fun remainingRides(trip: TrackedTrip, now: Instant): List<Pair<Segment.Ride, TrackedRide>> =
        trip.rides.mapNotNull { ride ->
            val seg = trip.option.segments.getOrNull(ride.segmentIndex) as? Segment.Ride ?: return@mapNotNull null
            (seg to ride).takeIf { now < ride.arrival }
        }

    /**
     * Heure où l'on est prêt sur le quai de [seg], arrivé à [t] : marge de correspondance après un train. Train d'avant
     * pris par l'utilisatrice : la correspondance a été plus rapide que la marge, prêt au plus tard à son départ.
     */
    private fun readyAt(seg: Segment.Ride, tracked: TrackedRide, t: Instant, previousRide: Leg.RideLeg?): Instant {
        if (previousRide == null) return t
        val withMargin = planner.readyAfterTransfer(t, seg.transferMargin)
        return if (tracked.takenByUser) maxOf(t, minOf(withMargin, tracked.departure)) else withMargin
    }

    /** Résultat d'un segment : trajet calculé (null si aucun train), suivi mis à jour, changement noté, problème. */
    private data class Resolved(
        val leg: Leg.RideLeg?,
        val tracked: TrackedRide,
        val change: TripChange? = null,
        val problem: PlanProblem? = null,
    )

    /**
     * Calcul d'un segment Ride : applique la règle de son état ([RideChoice]), puis met à jour les trains d'avant.
     * [readyAt] / [transfer] : heure où l'on est prêt sur le quai et correspondance qui y mène.
     */
    private inner class RideStep(
        private val seg: Segment.Ride,
        private val tracked: TrackedRide,
        private val previousRide: Leg.RideLeg?,
        private val readyAt: Instant,
        private val transfer: Duration,
        visitsByStop: Map<String, List<Visit>>,
        private val now: Instant,
        /** Avance tolérée du train choisi ([firstTrainAdvanceTolerance] pour le premier train une fois parti, sinon 0). */
        private val advanceTolerance: Duration = Duration.ZERO,
    ) {
        private val departures = planner.departures(seg, visitsByStop)
        private val boardKnown = seg.boardStopRef in visitsByStop
        private val alightKnown = seg.alightStopRef in visitsByStop

        fun resolve(): Resolved = when (val choice = tracked.choice) {
            is RideChoice.Train -> follow(choice)
            is RideChoice.Advance -> advance(choice)
            RideChoice.Estimated -> estimated()
            is RideChoice.ToChoose -> choose(choice)
        }.withEarlierTrains()

        /** Train identifié : figé une fois parti, gardé tant qu'il reste valable, sinon remplacé. */
        private fun follow(choice: RideChoice.Train): Resolved {
            val ref = choice.journeyRef
            // Rester à bord du même train : pas de correspondance, on est « prêt » dès l'arrivée en gare.
            val staying = tracked.staysOnBoard && previousRide?.journeyRef == ref
            // Heure à partir de laquelle le train choisi reste attrapable (avance tolérée : voir [advanceTolerance]).
            val readyAt = if (staying) previousRide!!.arrival else readyAt - advanceTolerance
            val transfer = if (staying) Duration.ZERO else transfer
            val board = departures.boardVisit(ref)
            val alight = departures.alightVisit(ref)
            val departure = board?.departureTime ?: tracked.departure

            if (now >= departure) {
                // Train pris : il n'est plus remplacé. Arrivée temps réel si le train est encore listé à la descente.
                val leg = Leg.RideLeg(
                    seg, ref, board?.destinationName, minOf(readyAt, departure), departure,
                    arrival = alight?.arrivalTime ?: tracked.arrival,
                    arrivalSource = if (alight?.arrivalTime == null && tracked.arrivalEstimated) ArrivalSource.ESTIMATED else ArrivalSource.REAL_TIME,
                    transfer = transfer,
                    platform = board?.platform ?: tracked.platform,
                    staysOnBoard = tracked.staysOnBoard,
                )
                val problem = if (alight?.cancelled == true) PlanProblem.AlightCancelled(seg) else null
                return Resolved(leg, tracked.updatedWith(leg, choice.takenByUser), problem = problem)
            }

            // Pas encore pris : le train choisi reste-t-il valable ?
            val stay = if (tracked.staysOnBoard) previousRide?.let { departures.stayOnBoard(it) } else null
            val candidate = stay?.takeIf { it.journeyRef == ref }
                ?: departures.candidateLegs(readyAt, transfer).firstOrNull { it.journeyRef == ref }
            if (candidate != null) {
                val leg = departures.withNext(candidate, readyAt, transfer)
                return Resolved(leg, tracked.updatedWith(leg, choice.takenByUser))
            }
            val missed = departure < readyAt
            // Supprimé, ou toujours listé à la montée mais ne desservant plus la descente (données des deux gares lues).
            val cancelled = board?.cancelled == true || alight?.cancelled == true || (!missed && board != null && alightKnown)
            if (!boardKnown || (!cancelled && !missed)) {
                // Pas de preuve qu'il faut changer (gare indisponible, train plus listé) : dernières valeurs connues.
                return Resolved(tracked.toLeg(seg, readyAt, transfer, departure), tracked.copy(departure = departure))
            }
            return pick(if (cancelled) ChangeReason.CANCELLED else ChangeReason.MISSED_CONNECTION, readyAt, transfer)
        }

        /** Train à avancer : le premier train valable depuis la nouvelle arrivée, sinon le train suivi. */
        private fun advance(choice: RideChoice.Advance): Resolved {
            val train = RideChoice.Train(choice.journeyRef)
            // Déjà parti (données en retard) : plus rien à avancer.
            if (now >= tracked.departure) return follow(train).withChoice(train)
            // Sans les données de la gare de montée, impossible de chercher plus tôt : train actuel gardé, on attend.
            if (!boardKnown) return Resolved(tracked.toLeg(seg, readyAt, transfer, tracked.departure), tracked)
            val leg = departures.nextLeg(readyAt, transfer, previousRide) ?: return follow(train).withChoice(train)
            val change = if (leg.journeyRef == choice.journeyRef) null
            else TripChange(now, tracked.segmentIndex, seg.lineLabel, ChangeReason.EARLIER_CONNECTION, tracked.departure, leg.departure)
            return Resolved(leg, tracked.updatedWith(leg), change)
        }

        /** Départ estimé (métro hors temps réel) : figé une fois l'heure passée, sinon rechoisi. */
        private fun estimated(): Resolved = when {
            now >= tracked.departure || !boardKnown -> Resolved(tracked.toLeg(seg, readyAt, transfer, tracked.departure), tracked)
            else -> pick(reason = null, from = readyAt, transfer = transfer)
        }

        /**
         * Train à choisir (« J'ai raté ce train ») : premier train valable à partir de [RideChoice.ToChoose.notBefore],
         * partant après le train raté ([TrackedRide.missedDeparture], appliqué par [pick]).
         */
        private fun choose(choice: RideChoice.ToChoose): Resolved {
            if (!boardKnown) return Resolved(null, tracked, problem = PlanProblem.DataUnavailable(listOf(seg.boardLabel)))
            val from = maxOf(readyAt, choice.notBefore ?: readyAt)
            return pick(choice.reason, from, transfer, allowStay = choice.notBefore == null, notBefore = choice.notBefore)
        }

        /**
         * Premier train valable à partir de [from] ; [reason] : changement à noter. Aucun train : le segment reste à
         * choisir (nouvel essai au prochain calcul), le changement n'est noté qu'une fois.
         */
        private fun pick(
            reason: ChangeReason?,
            from: Instant,
            transfer: Duration,
            allowStay: Boolean = true,
            notBefore: Instant? = null,
        ): Resolved {
            // Jamais le train raté (ni un train parti avant lui) : vaut pour tout choix de ce segment.
            val leg = departures.nextLeg(from, transfer, previousRide, allowStay, after = tracked.missedDeparture)
            val change = reason?.let { TripChange(now, tracked.segmentIndex, seg.lineLabel, it, tracked.departure, leg?.departure) }
            if (leg == null) {
                return Resolved(null, tracked.copy(choice = RideChoice.ToChoose(null, notBefore)), change, PlanProblem.NoDeparture(seg, from))
            }
            return Resolved(leg, tracked.updatedWith(leg), change)
        }

        /** Le suivi garde [choice] tant qu'aucun autre choix n'a été fait (dernières valeurs connues). */
        private fun Resolved.withChoice(choice: RideChoice): Resolved =
            if (this.tracked.choice is RideChoice.Advance) copy(tracked = this.tracked.copy(choice = choice)) else this

        /**
         * Trains d'avant (correspondance seulement) : relus tant que le train choisi n'est pas parti et que la gare de
         * montée a répondu. Un train d'avant déjà parti n'est plus listé : il reste proposé (on est peut-être dedans).
         */
        private fun Resolved.withEarlierTrains(): Resolved {
            val leg = leg ?: return this
            if (previousRide == null || leg.staysOnBoard || this.tracked.takenByUser) return this
            if (!boardKnown || now >= leg.departure) return this
            val listed = departures.realLegs(readyAt = previousRide.arrival, transfer = Duration.ZERO)
                .filter { it.journeyRef != null && it.journeyRef != leg.journeyRef && it.departure < leg.departure }
                .map { EarlierTrain(it.journeyRef!!, it.departure, it.arrival, it.arrivalSource == ArrivalSource.ESTIMATED, it.platform) }
                .toList()
            val listedRefs = listed.map { it.journeyRef }.toSet()
            val gone = this.tracked.earlier.filter { it.journeyRef !in listedRefs && it.departure <= now }
            val earlier = (listed + gone).filter { it.departure < leg.departure }.sortedByDescending { it.departure }
            return copy(tracked = this.tracked.copy(earlier = earlier))
        }
    }

    /** Choix correspondant à un trajet calculé : train identifié, ou départ sans identifiant (estimé). */
    private fun choiceOf(leg: Leg.RideLeg, takenByUser: Boolean = false): RideChoice =
        leg.journeyRef?.let { RideChoice.Train(it, takenByUser) } ?: RideChoice.Estimated

    private fun TrackedRide.updatedWith(leg: Leg.RideLeg, takenByUser: Boolean = false) = copy(
        choice = choiceOf(leg, takenByUser),
        departure = leg.departure,
        arrival = leg.arrival,
        departureEstimated = leg.departureEstimated,
        arrivalEstimated = leg.arrivalSource == ArrivalSource.ESTIMATED,
        platform = leg.platform ?: platform,
        staysOnBoard = leg.staysOnBoard,
        nextDeparture = leg.next?.departure,
        nextEstimated = leg.next?.estimated ?: false,
    )

    /** Trajet reconstruit à partir des dernières valeurs connues (pas de données pour le recalculer). */
    private fun TrackedRide.toLeg(seg: Segment.Ride, readyAt: Instant, transfer: Duration, departure: Instant) = Leg.RideLeg(
        seg, journeyRef, null, minOf(readyAt, departure), departure, maxOf(arrival, departure),
        if (arrivalEstimated) ArrivalSource.ESTIMATED else ArrivalSource.REAL_TIME, transfer,
        departureEstimated = departureEstimated, platform = platform, staysOnBoard = staysOnBoard,
        next = nextDeparture?.takeIf { !staysOnBoard }?.let { NextDeparture(it, nextEstimated) },
    )

    private fun broken(trip: TrackedTrip, legs: List<Leg>, leaveAt: Instant, now: Instant): TripStatus {
        val itinerary = Itinerary(leaveAt, legs.lastOrNull()?.end ?: leaveAt, legs)
        val (phase, current) = phaseOf(itinerary, now)
        return TripStatus(trip, itinerary, phase, current, PlanProblem.TripIncomplete, finished = false)
    }

    private fun phaseOf(itinerary: Itinerary, now: Instant): Pair<TripPhase, Int?> {
        if (now < itinerary.leaveAt) return TripPhase.NOT_LEFT to null
        for ((index, leg) in itinerary.legs.withIndex()) {
            when (leg) {
                is Leg.WalkLeg -> if (now < leg.end) return TripPhase.WALKING to index
                is Leg.RideLeg -> when {
                    now < leg.readyAt -> return TripPhase.TRANSFER to index
                    now < leg.departure -> return TripPhase.WAITING to index
                    now < leg.arrival -> return TripPhase.ON_BOARD to index
                }
            }
        }
        return TripPhase.ARRIVED to null
    }
}
