package com.example.planb.home

import com.example.core.model.ArrivalSource
import com.example.core.model.Itinerary
import com.example.core.model.Leg
import com.example.planb.ui.clockDuration
import com.example.planb.ui.pretty
import java.time.Duration
import java.time.Instant

// ---------------------------------------------------------------------------------------------
// Présentation d'un itinéraire, séparée de l'affichage pour être réutilisée (widget) et testée.
//
// Toutes les durées affichées sont des minutes d'horloge entre les heures affichées (clockDuration) :
// « 08:05 → 08:33 » donne toujours 28 min, et le détail (marche, transport, correspondance, attente)
// a toujours pour somme la durée totale affichée.
// ---------------------------------------------------------------------------------------------

/** Durée totale affichée : de « Partir à » à « Arrivée ». */
internal val Itinerary.shownDuration: Duration get() = clockDuration(leaveAt, arrival)

private val Leg.shown: Duration get() = clockDuration(start, end)
private val Leg.RideLeg.shownTransfer: Duration get() = clockDuration(readyAt - transfer, readyAt)
private val Leg.RideLeg.shownWait: Duration get() = clockDuration(readyAt, departure)

/** Récapitulatif des temps. walk + ride + transfer + wait = [Itinerary.shownDuration]. */
internal data class ShownBreakdown(val walk: Duration, val ride: Duration, val transfer: Duration, val wait: Duration) {
    val total: Duration get() = walk + ride + transfer + wait
}

internal fun Itinerary.shownBreakdown(): ShownBreakdown {
    fun <T : Leg> List<T>.sum(part: (T) -> Duration) = fold(Duration.ZERO) { acc, leg -> acc + part(leg) }
    return ShownBreakdown(
        walk = legs.filterIsInstance<Leg.WalkLeg>().sum { it.shown },
        ride = rideLegs.sum { it.shown },
        transfer = rideLegs.sum { it.shownTransfer },
        wait = rideLegs.sum { it.shownWait },
    )
}

// Chronologie : une ligne par étape (marche, correspondance, attente, trajet).

internal enum class StepKind { WALK, TRANSFER, WAIT, RIDE, ARRIVAL }

internal data class TimelineStep(
    val time: Instant,
    val kind: StepKind,
    val title: String,
    val duration: Duration?,
    val detail: String?,
)

internal fun Itinerary.timeline(): List<TimelineStep> = buildList {
    for (leg in legs) {
        when (leg) {
            is Leg.WalkLeg -> add(TimelineStep(leg.start, StepKind.WALK, "Marche", leg.shown, leg.segment.label))
            is Leg.RideLeg -> {
                val station = leg.segment.boardLabel
                val quay = leg.platform?.let { "Voie $it" } ?: "Quai ${leg.segment.lineLabel}"
                if (leg.staysOnBoard) {
                    add(
                        TimelineStep(
                            leg.readyAt, StepKind.TRANSFER, "Rester dans le train", null,
                            "Ne pas descendre à $station : ce train s'arrête à ${leg.segment.alightLabel}",
                        ),
                    )
                } else {
                    if (!leg.transfer.isZero) {
                        val detail = if (leg.platform != null) "$station, vers voie ${leg.platform}" else station
                        add(TimelineStep(leg.readyAt - leg.transfer, StepKind.TRANSFER, "Correspondance", leg.shownTransfer, detail))
                    }
                    // Moins d'une minute d'horloge (prêt à 08:07:00, départ 08:07:30) : rien à afficher.
                    if (!leg.shownWait.isZero) {
                        val title = if (leg.departureEstimated) "Attente (au plus)" else "Attente"
                        add(TimelineStep(leg.readyAt, StepKind.WAIT, title, leg.shownWait, "$quay, $station"))
                    }
                }
                val detail = buildString {
                    append("${leg.segment.boardLabel} → ${leg.segment.alightLabel}")
                    if (!leg.staysOnBoard) leg.platform?.let { append(" · voie $it") }
                    leg.destinationName?.let { append("\nDirection $it") }
                    if (leg.departureEstimated) {
                        val headway = leg.estimatedHeadway?.let { " (au pire 1 passage toutes les ${it.pretty()})" }.orEmpty()
                        append("\nDépart estimé, pas encore de temps réel$headway")
                    } else if (leg.arrivalSource == ArrivalSource.ESTIMATED) {
                        append("\nArrivée estimée (hors temps réel)")
                    }
                }
                add(TimelineStep(leg.departure, StepKind.RIDE, leg.segment.lineLabel, leg.shown, detail))
            }
        }
    }
    add(TimelineStep(arrival, StepKind.ARRIVAL, "Arrivée", null, null))
}
