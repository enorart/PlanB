package fr.enorart.planb.tracking

import fr.enorart.planb.core.engine.TripPhase
import fr.enorart.planb.core.engine.TripStatus
import fr.enorart.planb.core.model.ChangeReason
import fr.enorart.planb.core.model.EarlierTrain
import fr.enorart.planb.core.model.Leg
import fr.enorart.planb.core.model.Segment
import fr.enorart.planb.core.model.TrackedTrip
import fr.enorart.planb.core.model.TripChange
import fr.enorart.planb.home.StepKind
import fr.enorart.planb.home.TimelineStep
import fr.enorart.planb.home.timeline
import fr.enorart.planb.ui.clockDuration
import fr.enorart.planb.ui.hhmm
import fr.enorart.planb.ui.pretty
import fr.enorart.planb.ui.text
import java.time.Duration
import java.time.Instant

// ---------------------------------------------------------------------------------------------
// Textes du suivi d'un trajet, partagés par l'écran « Trajet en cours » et la notification.
// Toutes les durées sont des minutes d'horloge entre heures affichées (comme sur l'accueil).
// ---------------------------------------------------------------------------------------------

/** « à l'heure », « +3 min », « 2 min d'avance » (écart en minutes d'horloge). */
internal fun delayText(planned: Instant, actual: Instant): String {
    val late = !actual.isBefore(planned)
    val gap = if (late) clockDuration(planned, actual) else clockDuration(actual, planned)
    return when {
        gap.isZero -> "à l'heure"
        late -> "+${gap.pretty()}"
        else -> "${gap.pretty()} d'avance"
    }
}

internal val TripStatus.arrivalDelayText: String get() = delayText(trip.plannedArrival, itinerary.arrival)

/**
 * Prochain train à prendre (celui que l'on peut avoir « raté ») : null dans un train (on ne rate pas la suite
 * avant d'être descendu) ou à l'arrivée.
 */
internal fun TripStatus.upcomingRide(): Leg.RideLeg? {
    val from = when (phase) {
        TripPhase.NOT_LEFT -> 0
        TripPhase.WALKING, TripPhase.TRANSFER, TripPhase.WAITING -> currentLegIndex ?: return null
        TripPhase.ON_BOARD, TripPhase.ARRIVED -> return null
    }
    return itinerary.legs.drop(from).filterIsInstance<Leg.RideLeg>().firstOrNull()
}

/** Index du segment du prochain train à prendre (pour « J'ai raté ce train »), null s'il n'y en a pas. */
internal fun TripStatus.upcomingRideIndex(): Int? = upcomingRide()?.let { ride -> itinerary.legs.indexOf(ride) }

/** Un train qui vient de partir peut encore être signalé raté pendant ce délai (on le voit souvent partir). */
internal val MISSED_GRACE: Duration = Duration.ofMinutes(2)

/**
 * Boutons « J'ai raté le H de 18:02 », une fois en route : le prochain train à prendre, et tout train parti depuis
 * moins de [MISSED_GRACE] (l'heure de départ passée fait croire qu'on est à bord). Plusieurs boutons possibles, chacun
 * nommé par sa ligne et son heure. Jamais pour un train où l'on reste à bord, ni pour un train d'avant déjà indiqué.
 */
internal fun TripStatus.missableRides(now: Instant): List<Pair<Int, String>> {
    if (phase == TripPhase.NOT_LEFT || phase == TripPhase.ARRIVED) return emptyList()
    val upcoming = upcomingRideIndex()
    return itinerary.legs.mapIndexedNotNull { index, leg ->
        val ride = leg as? Leg.RideLeg ?: return@mapIndexedNotNull null
        // On reste dans le train : rien à rater (c'est celui dans lequel on est déjà).
        if (ride.staysOnBoard) return@mapIndexedNotNull null
        val justLeft = !ride.departure.isAfter(now) && now < ride.departure + MISSED_GRACE
        if (index != upcoming && !justLeft) return@mapIndexedNotNull null
        if (trip.ride(index)?.takenByUser == true) return@mapIndexedNotNull null
        index to "J'ai raté le ${ride.segment.lineLabel} de ${ride.departure.hhmm()}"
    }
}

/** En-tête du suivi : ce qu'il faut faire maintenant ([title], en gros) et sa précision ([detail]). */
internal data class Headline(val title: String, val detail: String?)

/**
 * En-tête selon la phase : « Pars dans 10 min », « Prends le H de 18:02 », « Descends à Gare de Lyon »,
 * « Tu es arrivé ». L'arrivée et le retard sont affichés à part.
 */
internal fun TripStatus.headline(now: Instant): Headline {
    val current = currentLegIndex?.let { itinerary.legs[it] }
    return when (phase) {
        TripPhase.NOT_LEFT -> {
            val wait = clockDuration(now, itinerary.leaveAt)
            Headline(if (wait.isZero) "Pars maintenant" else "Pars dans ${wait.pretty()}", "à ${itinerary.leaveAt.hhmm()}")
        }
        TripPhase.WALKING, TripPhase.WAITING, TripPhase.TRANSFER -> {
            val ride = (current as? Leg.RideLeg) ?: upcomingRide()
            when {
                ride == null -> Headline("En route", null)
                ride.staysOnBoard -> Headline("Reste dans le train", "à ${ride.segment.boardLabel} : il continue jusqu'à ${ride.segment.alightLabel}")
                else -> takeHeadline(ride, now)
            }
        }
        TripPhase.ON_BOARD -> {
            val ride = current as Leg.RideLeg
            val next = itinerary.legs.drop(currentLegIndex!! + 1).filterIsInstance<Leg.RideLeg>().firstOrNull()
            if (next?.staysOnBoard == true) {
                Headline("Reste à bord", "jusqu'à ${next.segment.alightLabel}, arrivée ${next.arrival.hhmm()}")
            } else {
                val then = next?.let { " · puis ${it.departureText()}" }.orEmpty()
                Headline("Descends à ${ride.segment.alightLabel}", "à ${ride.arrival.hhmm()}$then")
            }
        }
        TripPhase.ARRIVED -> Headline("Tu es arrivé", "à ${itinerary.arrival.hhmm()}")
    }
}

/** « Prends le RER D de 18:36 » · « à Gare du Nord · voie 44 · dans 3 min ». */
private fun takeHeadline(ride: Leg.RideLeg, now: Instant): Headline {
    val wait = clockDuration(now, ride.departure)
    val detail = listOfNotNull(
        "à ${ride.segment.boardLabel}",
        ride.platform?.let { "voie $it" },
        if (wait.isZero) "départ imminent" else "dans ${wait.pretty()}" + if (ride.departureEstimated) " (estimé)" else "",
    ).joinToString(" · ")
    return Headline("Prends le ${ride.segment.lineLabel} de ${ride.departure.hhmm()}", detail)
}

/** « Mis à jour à l'instant » / « Mis à jour il y a 3 min » (minutes d'horloge entières écoulées). */
internal fun updatedText(fetchedAt: Instant, now: Instant): String {
    val minutes = Duration.between(fetchedAt, now).toMinutes()
    return if (minutes < 1) "Mis à jour à l'instant" else "Mis à jour il y a $minutes min"
}

/** Trains d'avant proposés pour le segment [segmentIndex] (« J'ai pris le train d'avant »), du plus proche au plus ancien. */
internal data class EarlierChoice(val segmentIndex: Int, val lineLabel: String, val trains: List<EarlierTrain>)

/**
 * « J'ai pris le train d'avant » : proposé pendant la correspondance, sur le quai ou à bord du train choisi (on ne
 * regarde pas toujours son téléphone avant de monter), tant que le train d'avant n'est pas arrivé. Jamais pour le
 * premier train ni après l'avoir déjà indiqué.
 */
internal fun TripStatus.earlierChoice(now: Instant): EarlierChoice? {
    val index = currentLegIndex ?: return null
    if (phase !in setOf(TripPhase.TRANSFER, TripPhase.WAITING, TripPhase.ON_BOARD)) return null
    val leg = itinerary.legs.getOrNull(index) as? Leg.RideLeg ?: return null
    val ride = trip.ride(index)?.takeUnless { it.takenByUser } ?: return null
    val trains = ride.earlier.filter { it.arrival > now }
    return if (trains.isEmpty()) null else EarlierChoice(index, leg.segment.lineLabel, trains)
}

/** Bouton : « J'ai pris le RER C de 08:19 ». */
internal fun EarlierChoice.buttonLabel(): String = "J'ai pris le $lineLabel de ${trains.first().departure.hhmm()}"

/** Ligne de la liste : « RER C 08:19 → arrivée 08:35 · voie 2 ». */
internal fun EarlierTrain.line(lineLabel: String): String = buildString {
    append("$lineLabel ${departure.hhmm()} → arrivée ${arrival.hhmm()}")
    if (arrivalEstimated) append(" (estimée)")
    platform?.let { append(" · voie $it") }
}

/** « RER D 18:13 voie 2 » (prochain train, partagé avec le widget). */
internal fun Leg.RideLeg.departureText(): String = buildString {
    append("${segment.lineLabel} ${departure.hhmm()}")
    if (departureEstimated) append(" (estimé)")
    platform?.let { append(" voie $it") }
}

/** Où en est-on, en une phrase. */
internal fun TripStatus.phaseText(now: Instant): String {
    val current = currentLegIndex?.let { itinerary.legs[it] }
    return when (phase) {
        TripPhase.NOT_LEFT -> {
            val wait = clockDuration(now, itinerary.leaveAt)
            if (wait.isZero) "Pars maintenant" else "Pars à ${itinerary.leaveAt.hhmm()} (dans ${wait.pretty()})"
        }
        TripPhase.WALKING -> {
            val next = upcomingRide()
            "Marche${(current as? Leg.WalkLeg)?.segment?.label?.let { " · $it" }.orEmpty()}" +
                next?.let { " · ${it.departureText()}" }.orEmpty()
        }
        TripPhase.TRANSFER -> {
            val ride = current as Leg.RideLeg
            if (ride.staysOnBoard) "Reste dans le train à ${ride.segment.boardLabel}"
            else "Correspondance à ${ride.segment.boardLabel} · ${ride.departureText()}"
        }
        TripPhase.WAITING -> {
            val ride = current as Leg.RideLeg
            if (ride.staysOnBoard) return "Reste dans le train à ${ride.segment.boardLabel}"
            val wait = clockDuration(now, ride.departure)
            ride.departureText() + if (wait.isZero) ", départ imminent" else ", dans ${wait.pretty()}"
        }
        TripPhase.ON_BOARD -> {
            val ride = current as Leg.RideLeg
            "Dans le ${ride.segment.lineLabel} → ${ride.segment.alightLabel}, arrivée ${ride.arrival.hhmm()}"
        }
        TripPhase.ARRIVED -> "Trajet terminé"
    }
}

/** « 18:07 · RER D de 18:13 supprimé → 18:21 ». */
internal fun TripChange.text(): String {
    val what = when (reason) {
        ChangeReason.CANCELLED -> "supprimé"
        ChangeReason.MISSED_CONNECTION -> "raté (correspondance)"
        ChangeReason.MISSED_BY_USER -> "raté"
        ChangeReason.TAKEN_EARLIER -> "remplacé par le train d'avant"
        ChangeReason.EARLIER_CONNECTION -> "avancé"
    }
    val then = newDeparture?.let { "→ ${it.hhmm()}" } ?: "→ aucun autre train"
    return "${at.hhmm()} · $lineLabel de ${previousDeparture.hhmm()} $what $then"
}

/** Message de notification d'alerte pour un changement de train. */
internal fun TripChange.alertText(): String {
    val what = when (reason) {
        ChangeReason.CANCELLED -> "$lineLabel de ${previousDeparture.hhmm()} supprimé"
        ChangeReason.MISSED_CONNECTION -> "Correspondance ratée pour le $lineLabel de ${previousDeparture.hhmm()}"
        ChangeReason.MISSED_BY_USER -> "$lineLabel de ${previousDeparture.hhmm()} raté"
        ChangeReason.TAKEN_EARLIER -> "$lineLabel de ${previousDeparture.hhmm()} remplacé par le train d'avant"
        ChangeReason.EARLIER_CONNECTION -> "Correspondance plus tôt pour le $lineLabel de ${previousDeparture.hhmm()}"
    }
    return what + (newDeparture?.let { " : prends celui de ${it.hhmm()}" } ?: " : aucun autre train trouvé")
}

internal enum class StepState { PAST, CURRENT, UPCOMING }

/** Étape de la chronologie du suivi : état (passée, en cours, à venir) et heure prévue si elle a changé. */
internal data class TrackedStep(val step: TimelineStep, val state: StepState, val plannedTime: Instant?)

/**
 * Chronologie de l'accueil ([timeline]), avec l'étape en cours (d'après l'heure) et, pour chaque train, l'heure
 * prévue au moment du clic quand elle diffère d'au moins une minute d'horloge.
 */
internal fun TripStatus.trackedTimeline(now: Instant): List<TrackedStep> {
    // Un train déjà parti ne peut plus être raté : pas de Plan B sous lui.
    val steps = itinerary.timeline(planB = { now < it.departure })
    val ridePlans = trip.rides.map { it.plannedDeparture }.iterator()
    return steps.mapIndexed { i, step ->
        val end = steps.getOrNull(i + 1)?.time
        val state = when {
            step.kind == StepKind.ARRIVAL -> if (now >= step.time) StepState.CURRENT else StepState.UPCOMING
            end != null && now >= end -> StepState.PAST
            now >= step.time -> StepState.CURRENT
            else -> StepState.UPCOMING
        }
        val planned = if (step.kind == StepKind.RIDE && ridePlans.hasNext()) {
            ridePlans.next().takeIf { it.hhmm() != step.time.hhmm() }
        } else null
        TrackedStep(step, state, planned)
    }
}

/** Titre de la notification : « Arrivée 18:35 · +3 min ». */
internal fun TripStatus.notificationTitle(): String = "Arrivée ${itinerary.arrival.hhmm()} · $arrivalDelayText"

/** Texte de la notification : le problème s'il y en a un, sinon la phase en cours. */
internal fun TripStatus.notificationText(now: Instant): String = problem?.text() ?: phaseText(now)

/** Rattrapage : bouton « Départ de 17:53 ». */
internal fun TrackedTrip.catchUpLabel(): String = "Départ de ${leaveAt.hhmm()}"

/** Rattrapage : ligne de la liste « Autre départ » (« Départ 17:23 · H 17:31 → arrivée 18:15 »). */
internal fun TrackedTrip.catchUpLine(): String {
    val first = rides.firstOrNull()
    val line = first?.let { option.segments.getOrNull(it.segmentIndex) as? Segment.Ride }
    val ride = if (first != null && line != null) " · ${line.lineLabel} ${first.plannedDeparture.hhmm()}" else ""
    return "Départ ${leaveAt.hhmm()}$ride → arrivée ${plannedArrival.hhmm()}"
}
