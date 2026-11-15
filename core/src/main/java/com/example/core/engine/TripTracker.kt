package com.example.core.engine

import com.example.core.model.ArrivalSource
import com.example.core.model.ChangeReason
import com.example.core.model.Itinerary
import com.example.core.model.Leg
import com.example.core.model.RouteOption
import com.example.core.model.Segment
import com.example.core.model.TrackedRide
import com.example.core.model.TrackedTrip
import com.example.core.model.TripChange
import com.example.core.model.Visit
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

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
    /** Problème bloquant ou alerte sur un train à bord (« plus de correspondance », « arrêt supprimé »). */
    val problem: String?,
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
 * choisis au clic (par `journeyRef`) :
 * - train déjà parti : figé ; arrivée = temps réel à la descente, sinon dernière valeur connue (un train arrivé
 *   disparaît des données) ;
 * - train pas encore pris : gardé tant qu'il reste valable (même règles que le moteur : non supprimé, dessert la
 *   descente, part après l'heure où l'on est prêt) ; sinon remplacé par le premier train suivant ([TripChange]).
 * Données d'une gare indisponibles (réseau) : les dernières valeurs connues sont gardées, rien n'est remplacé.
 */
class TripTracker(
    private val planner: RoutePlanner,
    /** Le suivi se termine ce délai après l'arrivée. */
    val finishedAfter: Duration = Duration.ofMinutes(10),
    zone: ZoneId = ZoneId.of("Europe/Paris"),
) {
    private val hhmm = DateTimeFormatter.ofPattern("HH:mm").withZone(zone)

    /** Commence le suivi de [itinerary] (calculé par [RoutePlanner.plan] pour [option]). */
    fun start(journeyId: String, option: RouteOption, itinerary: Itinerary, now: Instant): TrackedTrip {
        val rides = itinerary.legs.mapIndexedNotNull { index, leg ->
            (leg as? Leg.RideLeg)?.let {
                TrackedRide(
                    segmentIndex = index,
                    journeyRef = it.journeyRef,
                    plannedDeparture = it.departure,
                    plannedArrival = it.arrival,
                    departure = it.departure,
                    arrival = it.arrival,
                    departureEstimated = it.departureEstimated,
                    arrivalEstimated = it.arrivalSource == ArrivalSource.ESTIMATED,
                    platform = it.platform,
                    staysOnBoard = it.staysOnBoard,
                )
            }
        }
        return TrackedTrip(journeyId, option, now, itinerary.leaveAt, itinerary.arrival, rides)
    }

    /** « J'ai raté ce train » : un autre train sera cherché à partir de maintenant au prochain calcul. */
    fun markMissed(trip: TrackedTrip, segmentIndex: Int, now: Instant): TrackedTrip = trip.copy(
        rides = trip.rides.map {
            if (it.segmentIndex != segmentIndex) it
            else it.copy(journeyRef = null, staysOnBoard = false, notBefore = now, pendingChange = ChangeReason.MISSED_BY_USER)
        },
    )

    fun track(trip: TrackedTrip, visitsByStop: Map<String, List<Visit>>, now: Instant): TripStatus {
        val segments = trip.option.segments
        val firstRideIndex = segments.indexOfFirst { it is Segment.Ride }
        val walkBefore = segments.take(maxOf(firstRideIndex, 0)).filterIsInstance<Segment.Walk>()
            .fold(Duration.ZERO) { acc, w -> acc + w.duration }
        val notLeft = now < trip.leaveAt

        val rides = trip.rides.associateBy { it.segmentIndex }.toMutableMap()
        val changes = trip.changes.toMutableList()
        val legs = mutableListOf<Leg>()
        var problem: String? = null
        var leaveAt = trip.leaveAt

        // Pas encore parti : le premier train décide de l'heure de départ (un train en retard laisse partir plus tard).
        var t = if (notLeft) now else trip.leaveAt
        var previousRide: Leg.RideLeg? = null

        for ((i, seg) in segments.withIndex()) {
            when (seg) {
                is Segment.Walk -> {
                    // Les marches avant le premier train sont recalées une fois l'heure de départ connue.
                    if (i < firstRideIndex) { t += seg.duration; continue }
                    legs += Leg.WalkLeg(seg, t, t + seg.duration)
                    t += seg.duration
                    previousRide = null
                }
                is Segment.Ride -> {
                    val tracked = rides[i] ?: return broken(trip, legs, leaveAt, "Suivi incomplet.", now)
                    val readyAt = if (previousRide != null) planner.readyAfterTransfer(t, seg.transferMargin) else t
                    val transfer = Duration.between(t, readyAt)
                    val resolved = resolveRide(seg, tracked, previousRide, readyAt, transfer, visitsByStop, now)
                    if (resolved.change != null) changes += resolved.change
                    rides[i] = resolved.tracked
                    if (resolved.problem != null) problem = resolved.problem
                    val leg = resolved.leg ?: break

                    if (i == firstRideIndex) {
                        // Sur le quai pile au départ (temps réel) ou à readyAt (départ estimé, attente « au plus »).
                        val onPlatform = if (leg.departureEstimated) leg.readyAt else leg.departure
                        if (notLeft) leaveAt = maxOf(now, onPlatform - walkBefore)
                        var w = leaveAt
                        for (walk in segments.take(firstRideIndex).filterIsInstance<Segment.Walk>()) {
                            legs += Leg.WalkLeg(walk, w, w + walk.duration)
                            w += walk.duration
                        }
                        legs += leg.copy(readyAt = minOf(w, leg.departure))
                    } else {
                        legs += leg
                    }
                    t = leg.arrival
                    previousRide = leg
                }
            }
        }

        val updated = trip.copy(leaveAt = leaveAt, rides = trip.rides.map { rides[it.segmentIndex] ?: it }, changes = changes)
        val complete = legs.size == segments.size
        val itinerary = Itinerary(leaveAt, if (complete) t else legs.lastOrNull()?.end ?: leaveAt, legs)
        val (phase, current) = phaseOf(itinerary, now)
        return TripStatus(
            trip = updated,
            itinerary = itinerary,
            phase = phase,
            currentLegIndex = current,
            problem = problem ?: if (!complete) "Suite du trajet introuvable." else null,
            finished = complete && now >= itinerary.arrival + finishedAfter,
        )
    }

    /** Gares à interroger pour la suite du trajet : celles des trains pas encore arrivés (montée seulement si pas encore parti). */
    fun remainingStopRefs(trip: TrackedTrip, now: Instant): Set<String> = remainingRides(trip, now)
        .flatMap { (seg, ride) -> if (now >= ride.departure) listOf(seg.alightStopRef) else listOf(seg.boardStopRef, seg.alightStopRef) }
        .toSet()

    /** Lignes encore à emprunter (ou en cours), pour l'info trafic. */
    fun remainingLineRefs(trip: TrackedTrip, now: Instant): Set<String> =
        remainingRides(trip, now).map { (seg, _) -> seg.lineRef }.toSet()

    private fun remainingRides(trip: TrackedTrip, now: Instant): List<Pair<Segment.Ride, TrackedRide>> =
        trip.rides.mapNotNull { ride ->
            val seg = trip.option.segments.getOrNull(ride.segmentIndex) as? Segment.Ride ?: return@mapNotNull null
            (seg to ride).takeIf { now < ride.arrival }
        }

    private class Resolved(
        val leg: Leg.RideLeg?,
        val tracked: TrackedRide,
        val change: TripChange? = null,
        val problem: String? = null,
    )

    private fun resolveRide(
        seg: Segment.Ride,
        tracked: TrackedRide,
        previousRide: Leg.RideLeg?,
        correspondenceReadyAt: Instant,
        correspondenceTransfer: Duration,
        visitsByStop: Map<String, List<Visit>>,
        now: Instant,
    ): Resolved {
        val data = planner.RideData(seg, visitsByStop)
        val ref = tracked.journeyRef
        val boardKnown = seg.boardStopRef in visitsByStop
        val alightKnown = seg.alightStopRef in visitsByStop
        // Rester à bord du même train : pas de correspondance, on est « prêt » dès l'arrivée en gare.
        val staying = ref != null && tracked.staysOnBoard && previousRide?.journeyRef == ref
        val readyAt = if (staying) previousRide!!.arrival else correspondenceReadyAt
        val transfer = if (staying) Duration.ZERO else correspondenceTransfer

        if (ref != null && tracked.pendingChange == null) {
            val board = data.boardVisit(ref)
            val alight = data.alightVisit(ref)
            val departure = board?.departureTime ?: tracked.departure
            val boarded = now >= departure

            if (boarded) {
                // Train pris : il n'est plus remplacé. Arrivée temps réel si le train est encore listé à la descente.
                val arrival = alight?.arrivalTime ?: tracked.arrival
                val estimated = alight?.arrivalTime == null && tracked.arrivalEstimated
                val leg = Leg.RideLeg(
                    seg, ref, board?.destinationName, minOf(readyAt, departure), departure, arrival,
                    if (estimated) ArrivalSource.ESTIMATED else ArrivalSource.REAL_TIME, transfer,
                    departureEstimated = false, platform = board?.platform ?: tracked.platform,
                    staysOnBoard = tracked.staysOnBoard,
                )
                val problem = if (alight?.cancelled == true) {
                    "Le ${seg.lineLabel} ne dessert plus ${seg.alightLabel} : arrêt supprimé."
                } else null
                return Resolved(leg, tracked.updatedWith(leg), problem = problem)
            }

            // Pas encore pris : le train choisi reste-t-il valable ?
            val stay = if (tracked.staysOnBoard) previousRide?.let { planner.stayOnBoardLeg(data, it) } else null
            val candidate = stay?.takeIf { it.journeyRef == ref }
                ?: data.candidateLegs(readyAt, transfer).firstOrNull { it.journeyRef == ref }
            if (candidate != null) {
                val leg = candidate.withNext(data, readyAt, transfer, previousRide)
                return Resolved(leg, tracked.updatedWith(leg))
            }
            val missed = departure < readyAt
            // Supprimé, ou toujours listé à la montée mais ne desservant plus la descente (données des deux gares lues).
            val cancelled = board?.cancelled == true || alight?.cancelled == true ||
                (!missed && board != null && alightKnown)
            // Sans les données de la gare de montée, impossible de vérifier ni de trouver un autre train : on attend.
            if (!boardKnown || (!cancelled && !missed)) {
                // Pas de preuve qu'il faut changer (gare indisponible, train plus listé) : dernières valeurs connues.
                val leg = tracked.toLeg(seg, readyAt, transfer, departure)
                return Resolved(leg, tracked.copy(departure = departure))
            }
            return replace(seg, tracked, previousRide, readyAt, transfer, data, now,
                if (cancelled) ChangeReason.CANCELLED else ChangeReason.MISSED_CONNECTION)
        }

        // Départ estimé (métro hors temps réel) déjà passé : on considère le train pris, heures estimées figées.
        if (ref == null && tracked.pendingChange == null && now >= tracked.departure) {
            val leg = tracked.toLeg(seg, minOf(readyAt, tracked.departure), transfer, tracked.departure)
            return Resolved(leg, tracked)
        }
        // Départ estimé à venir sans données de la gare (réseau) : dernières valeurs connues.
        if (tracked.pendingChange == null && !boardKnown) {
            return Resolved(tracked.toLeg(seg, readyAt, transfer, tracked.departure), tracked)
        }
        // Départ estimé à venir, ou train à choisir à nouveau.
        return replace(seg, tracked, previousRide, readyAt, transfer, data, now, tracked.pendingChange)
    }

    /** Premier train valable à partir de [readyAt] (mêmes règles que [RoutePlanner]). */
    private fun replace(
        seg: Segment.Ride,
        tracked: TrackedRide,
        previousRide: Leg.RideLeg?,
        readyAt: Instant,
        transfer: Duration,
        data: RoutePlanner.RideData,
        now: Instant,
        reason: ChangeReason?,
    ): Resolved {
        val from = maxOf(readyAt, tracked.notBefore ?: readyAt)
        val stay = if (tracked.notBefore == null) previousRide?.let { planner.stayOnBoardLeg(data, it) } else null
        val change = data.candidateLegs(from, transfer).firstOrNull()
        val leg = listOfNotNull(stay, change).minByOrNull { it.arrival }
            ?.let { if (it.staysOnBoard) it else it.withNext(data, from, transfer, previousRide) }
        val record = reason?.let {
            TripChange(now, tracked.segmentIndex, seg.lineLabel, it, tracked.departure, leg?.departure)
        }
        if (leg == null) {
            return Resolved(
                null, tracked.copy(pendingChange = null), record,
                "Aucun ${seg.lineLabel} à ${seg.boardLabel} vers ${seg.alightLabel} après ${hhmm.format(from)}.",
            )
        }
        return Resolved(leg, tracked.updatedWith(leg).copy(pendingChange = null), record)
    }

    private fun Leg.RideLeg.withNext(
        data: RoutePlanner.RideData,
        readyAt: Instant,
        transfer: Duration,
        previousRide: Leg.RideLeg?,
    ): Leg.RideLeg = if (previousRide == null || staysOnBoard) this
    else with(planner) { withNextFrom(data.candidateLegs(readyAt, transfer)) }

    private fun TrackedRide.updatedWith(leg: Leg.RideLeg) = copy(
        journeyRef = leg.journeyRef,
        departure = leg.departure,
        arrival = leg.arrival,
        departureEstimated = leg.departureEstimated,
        arrivalEstimated = leg.arrivalSource == ArrivalSource.ESTIMATED,
        platform = leg.platform ?: platform,
        staysOnBoard = leg.staysOnBoard,
    )

    private fun TrackedRide.toLeg(seg: Segment.Ride, readyAt: Instant, transfer: Duration, departure: Instant) = Leg.RideLeg(
        seg, journeyRef, null, minOf(readyAt, departure), departure, maxOf(arrival, departure),
        if (arrivalEstimated) ArrivalSource.ESTIMATED else ArrivalSource.REAL_TIME, transfer,
        departureEstimated = departureEstimated, platform = platform, staysOnBoard = staysOnBoard,
    )

    private fun broken(trip: TrackedTrip, legs: List<Leg>, leaveAt: Instant, problem: String, now: Instant): TripStatus {
        val itinerary = Itinerary(leaveAt, legs.lastOrNull()?.end ?: leaveAt, legs)
        val (phase, current) = phaseOf(itinerary, now)
        return TripStatus(trip, itinerary, phase, current, problem, finished = false)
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
