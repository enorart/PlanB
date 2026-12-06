package fr.enorart.planb.core.model

import java.time.Instant

/**
 * Raison pour laquelle un trajet n'a pas pu être calculé ([OptionPlan.problems]) ou une alerte du suivi d'un trajet.
 * Le moteur ne produit que ces données ; le texte affiché (langue, format des heures) est construit par l'application.
 */
sealed interface PlanProblem {
    /** L'option ne contient aucun trajet en transport (que de la marche). */
    data object NoRide : PlanProblem

    /** Données indisponibles (appel en échec) pour ces gares, dans l'ordre du trajet. */
    data class DataUnavailable(val stopLabels: List<String>) : PlanProblem

    /** Aucun départ de [ride] (bon sens, desservant la descente) à partir de [after]. */
    data class NoDeparture(val ride: Segment.Ride, val after: Instant) : PlanProblem

    /** En partant avec le premier train de [firstDeparture] : aucune correspondance [ride] à partir de [after]. */
    data class NoConnection(val firstDeparture: Instant, val ride: Segment.Ride, val after: Instant) : PlanProblem

    /** Suivi : l'arrêt de descente du train à bord ([ride]) est supprimé. */
    data class AlightCancelled(val ride: Segment.Ride) : PlanProblem

    /** Suivi : la suite du trajet est introuvable (suivi enregistré incomplet). */
    data object TripIncomplete : PlanProblem
}
