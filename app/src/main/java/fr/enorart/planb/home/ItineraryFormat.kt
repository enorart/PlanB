package fr.enorart.planb.home

import fr.enorart.planb.core.model.ArrivalSource
import fr.enorart.planb.core.model.Itinerary
import fr.enorart.planb.core.model.Leg
import fr.enorart.planb.ui.clockDuration
import fr.enorart.planb.ui.hhmm
import fr.enorart.planb.ui.pretty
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

/**
 * Train raté (premier train ou correspondance) : « Suivant à 08:46 (+10 min) ». Permet de juger la prise de
 * risque d'une marge courte. Départ estimé par fréquence : « au plus tard ».
 */
internal fun Leg.RideLeg.missedText(): String = if (next == null) planBText() else "Plan B : ${planBText()}"

/** Texte du Plan B sans le préfixe (l'écran le précède du badge « Plan B ») : « Suivant à 08:46 (+10 min) ». */
internal fun Leg.RideLeg.planBText(): String {
    val next = next ?: return "Aucun autre départ connu"
    val gap = clockDuration(departure, next.departure).pretty()
    val at = if (next.estimated) "au plus tard à" else "à"
    return "Suivant $at ${next.departure.hhmm()} (+$gap)"
}

// Chronologie : une ligne par étape (marche, correspondance attente comprise, attente avant le premier train, trajet).

internal enum class StepKind { WALK, TRANSFER, WAIT, RIDE, ARRIVAL }

internal data class TimelineStep(
    val time: Instant,
    val kind: StepKind,
    val title: String,
    val duration: Duration?,
    val detail: String?,
    /** Trajet en train : identifiant PRIM de la ligne, pour afficher son logo à la place de [title]. */
    val lineRef: String? = null,
    /** Train : départ suivant si on rate celui-ci (« Suivant à 08:46 (+10 min) »), affiché avec le badge « Plan B ». */
    val planB: String? = null,
)

/** [planB] : afficher « Plan B : Suivant à … » sous ce train (le suivi le masque pour un train déjà parti). */
internal fun Itinerary.timeline(planB: (Leg.RideLeg) -> Boolean = { true }): List<TimelineStep> = buildList {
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
                } else if (!leg.transfer.isZero) {
                    // Correspondance sur une seule ligne : marche et marge, puis attente sur le quai (comprise dans la
                    // durée, précisée dans le détail). Moins d'une minute d'horloge d'attente : rien à préciser.
                    val toQuay = leg.platform?.let { "$station → voie $it" } ?: station
                    val wait = leg.shownWait.takeUnless { it.isZero }?.let {
                        " · dont ${it.pretty()} d'attente" + if (leg.departureEstimated) " (au plus)" else ""
                    }.orEmpty()
                    add(
                        TimelineStep(
                            leg.readyAt - leg.transfer, StepKind.TRANSFER, "Correspondance",
                            leg.shownTransfer + leg.shownWait, toQuay + wait,
                        ),
                    )
                } else if (!leg.shownWait.isZero) {
                    // Premier train (après une marche) : seulement l'attente sur le quai.
                    val title = if (leg.departureEstimated) "Attente (au plus)" else "Attente"
                    add(TimelineStep(leg.readyAt, StepKind.WAIT, title, leg.shownWait, "$quay, $station"))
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
                val fallback = if (!leg.staysOnBoard && planB(leg)) leg.planBText() else null
                add(TimelineStep(leg.departure, StepKind.RIDE, leg.segment.lineLabel, leg.shown, detail, leg.segment.lineRef, fallback))
            }
        }
    }
    add(TimelineStep(arrival, StepKind.ARRIVAL, "Arrivée", null, null))
}
