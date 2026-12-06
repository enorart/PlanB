package fr.enorart.planb.core.engine

import fr.enorart.planb.core.model.Journey
import fr.enorart.planb.core.model.OptionPlan
import fr.enorart.planb.core.source.DisruptionsSnapshot
import fr.enorart.planb.core.source.PassagesSnapshot
import java.time.Instant

/** Conseil pour un déplacement : options classées, meilleure option et info trafic qui le concerne. */
data class Advice(
    /** Options classées de la meilleure à la moins bonne (impossibles en dernier). */
    val plans: List<OptionPlan>,
    /** Meilleure option et itinéraire à suivre ; null si aucune option n'est possible. */
    val recommendation: Recommendation?,
    val alerts: JourneyAlerts,
)

/**
 * « Quand partir, et par quelle option ? » pour un déplacement : moteur, choix de la meilleure option et filtre de
 * l'info trafic, à partir de données déjà reçues. Fonction pure, partagée par l'accueil et le widget.
 */
class DepartureAdvisor(
    private val planner: RoutePlanner,
    private val selector: OptionSelector,
    private val alertFilter: AlertFilter,
) {
    /** [maxItineraries] : itinéraires calculés par option (l'accueil et le widget n'affichent que le prochain). */
    fun advise(
        journey: Journey,
        passages: PassagesSnapshot,
        disruptions: DisruptionsSnapshot?,
        now: Instant,
        maxItineraries: Int = 1,
    ): Advice {
        val plans = journey.options.map { planner.plan(it, passages.visitsByStop, now, maxItineraries) }
        return Advice(
            plans = selector.rank(plans, now),
            recommendation = selector.best(plans, now),
            alerts = disruptions?.let { alertFilter.filter(journey, it, now) } ?: JourneyAlerts(),
        )
    }
}
