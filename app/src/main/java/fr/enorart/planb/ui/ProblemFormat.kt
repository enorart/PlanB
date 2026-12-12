package fr.enorart.planb.ui

import fr.enorart.planb.core.model.PlanProblem
import fr.enorart.planb.core.model.Segment

/** Texte affiché d'un problème du moteur (accueil, écran de suivi, notification). Heures de Paris. */
fun PlanProblem.text(): String = when (this) {
    PlanProblem.NoRide -> "L'option ne contient aucun trajet en transport."
    is PlanProblem.DataUnavailable -> "Données indisponibles pour ${stopLabels.joinToString(", ")}."
    is PlanProblem.NoDeparture -> "Aucun départ ${ride.route()} après ${after.hhmm()}."
    is PlanProblem.NoConnection ->
        "Départ de ${firstDeparture.hhmm()} : aucune correspondance ${ride.route()} après ${after.hhmm()}."
    is PlanProblem.AlightCancelled -> "Le ${ride.lineLabel} ne dessert plus ${ride.alightLabel} : arrêt supprimé."
    PlanProblem.TripIncomplete -> "Suite du trajet introuvable."
}

/** « RER D à Gare du Nord vers Stade de France ». */
private fun Segment.Ride.route(): String = "$lineLabel à $boardLabel vers $alightLabel"
