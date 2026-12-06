package fr.enorart.planb.core.engine

import fr.enorart.planb.core.model.Itinerary
import fr.enorart.planb.core.model.OptionPlan
import java.time.Duration
import java.time.Instant

/** Critère de choix de la meilleure option. */
enum class SelectionCriterion {
    /** Arriver le plus tôt possible (défaut, voir CLAUDE.md). */
    EARLIEST_ARRIVAL,

    /** Passer le moins de temps en trajet (on attend plutôt chez soi). */
    SHORTEST_DURATION,
}

/** L'option recommandée et l'itinéraire à suivre. */
data class Recommendation(val plan: OptionPlan, val itinerary: Itinerary)

/**
 * Choisit la meilleure option parmi les résultats du [RoutePlanner]. Fonction pure.
 *
 * Pour chaque option, seul le premier itinéraire dont le départ est >= now est candidat.
 * Le meilleur selon [criterion] est retenu ; les candidats à moins de [tieTolerance] de lui sont
 * départagés par : moins de correspondances, puis temps réel plutôt qu'estimé, puis critère,
 * puis arrivée la plus tôt.
 */
class OptionSelector(
    private val criterion: SelectionCriterion = SelectionCriterion.EARLIEST_ARRIVAL,
    private val tieTolerance: Duration = Duration.ofMinutes(1),
) {
    fun best(plans: List<OptionPlan>, now: Instant): Recommendation? {
        val candidates = plans.mapNotNull { plan ->
            plan.itineraries.firstOrNull { it.leaveAt >= now }?.let { Recommendation(plan, it) }
        }
        if (candidates.isEmpty()) return null

        val best = candidates.minOf { score(it.itinerary) }
        return candidates
            .filter { Duration.ofSeconds(score(it.itinerary) - best) <= tieTolerance }
            .minWith(
                compareBy<Recommendation>(
                    { it.itinerary.changeCount },
                    { it.itinerary.isEstimated },
                    { score(it.itinerary) },
                    { it.itinerary.arrival },
                ),
            )
    }

    /** Classe les options de la meilleure à la moins bonne (les options impossibles en dernier). */
    fun rank(plans: List<OptionPlan>, now: Instant): List<OptionPlan> {
        val best = best(plans, now)?.plan
        return plans.sortedWith(
            compareBy<OptionPlan>(
                { it != best },
                { p -> p.itineraries.firstOrNull { it.leaveAt >= now }?.let(::score) ?: Long.MAX_VALUE },
            ),
        )
    }

    /** Valeur à minimiser, en secondes. */
    private fun score(it: Itinerary): Long = when (criterion) {
        SelectionCriterion.EARLIEST_ARRIVAL -> it.arrival.epochSecond
        SelectionCriterion.SHORTEST_DURATION -> it.duration.seconds
    }
}
