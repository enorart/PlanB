package fr.enorart.planb.home

import fr.enorart.planb.core.model.Journey
import fr.enorart.planb.core.model.OptionPlan
import fr.enorart.planb.core.model.PlanProblem
import fr.enorart.planb.core.model.Segment
import fr.enorart.planb.ui.text

/**
 * Messages d'erreur des gares interrogées, à afficher sur l'accueil.
 * Une même erreur (ex. pas de réseau) n'est affichée qu'une fois ; si toutes les gares ont échoué de la même façon,
 * le message est seul. Sinon, il est précédé des noms des gares concernées (jamais de l'identifiant PRIM).
 */
fun stopErrorMessages(journey: Journey, errors: Map<String, String>): List<String> {
    if (errors.isEmpty()) return emptyList()
    val groups = errors.entries.groupBy({ it.value }, { it.key })
    if (groups.size == 1 && errors.keys.containsAll(journey.stopRefs)) return listOf(groups.keys.single())
    val labels = stopLabels(journey)
    return groups.map { (message, refs) ->
        val names = refs.map { labels[it] ?: it }.distinct().joinToString(", ")
        "$names : $message"
    }
}

/** Nom affiché de chaque gare du trajet, d'après les options (premier libellé trouvé). */
private fun stopLabels(journey: Journey): Map<String, String> {
    val labels = mutableMapOf<String, String>()
    journey.options.flatMap { it.segments }.filterIsInstance<Segment.Ride>().forEach {
        labels.putIfAbsent(it.boardStopRef, it.boardLabel)
        labels.putIfAbsent(it.alightStopRef, it.alightLabel)
    }
    return labels
}

/**
 * Raisons d'échec d'une option à afficher sous sa carte. Si un bandeau d'info trafic l'explique déjà
 * ([hasAlertBanner], ex. « H interrompu Épinay / Ermont »), « Aucun départ … » ferait doublon : masqué.
 * Des données indisponibles (erreur réseau) restent affichées : l'info trafic n'en est pas la cause.
 */
fun shownProblems(plan: OptionPlan, hasAlertBanner: Boolean): List<String> =
    plan.problems.filter { !hasAlertBanner || it is PlanProblem.DataUnavailable }.map { it.text() }
