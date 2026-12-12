package fr.enorart.planb.widget

import fr.enorart.planb.core.config.WidgetConfig
import fr.enorart.planb.core.config.byRole
import fr.enorart.planb.core.engine.Advice
import fr.enorart.planb.core.engine.DepartureAdvisor
import fr.enorart.planb.core.engine.TripStatus
import fr.enorart.planb.core.engine.WidgetSchedule
import fr.enorart.planb.core.model.Journey
import fr.enorart.planb.core.source.LatestData
import fr.enorart.planb.core.source.lineRefs
import java.time.Duration
import java.time.Instant

/** Gares et lignes à interroger pour un rafraîchissement des widgets. */
internal data class FetchRequest(val stopRefs: Set<String>, val lineRefs: Set<String>)

/** Contenu de chaque widget (null : garder l'affichage précédent) et conseils calculés (pour le rattrapage). */
internal data class Rendered(val contents: Map<Int, WidgetContent?>, val advices: Map<Journey, Advice>)

/**
 * Décisions des widgets, sans Android : quoi interroger, quoi afficher. Testé sans émulateur ; l'enregistrement et
 * l'affichage sont faits par [WidgetRefresher].
 */
internal class WidgetLogic(private val advisor: DepartureAdvisor, private val schedule: WidgetSchedule) {

    /** Le widget est dans une plage de rafraîchissement automatique. */
    fun isActive(config: WidgetConfig, now: Instant): Boolean = schedule.isActive(config, now)

    /** Déplacement affiché par chaque widget à [now] (null : ce déplacement n'est pas paramétré). */
    fun journeysOf(configs: List<WidgetConfig>, journeys: List<Journey>, now: Instant): Map<Int, Journey?> =
        configs.associate { it.widgetId to journeys.byRole(schedule.roleAt(it, now)) }

    /**
     * Gares et lignes à interroger pour [configs], dédoublonnées entre widgets (Aller et Retour partagent leurs gares).
     * Null : rien à interroger, les dernières données ont moins de [maxAge] et couvrent tous les déplacements.
     */
    fun fetchNeeded(configs: List<WidgetConfig>, journeys: List<Journey>, latest: LatestData, now: Instant, maxAge: Duration): FetchRequest? {
        val targets = journeysOf(configs, journeys, now).values.filterNotNull().distinctBy { it.id }
        if (targets.isEmpty()) return null
        val fresh = targets.all { latest.passagesFor(it, now, maxAge) != null && latest.disruptionsFor(it, now, maxAge) != null }
        if (fresh) return null
        return FetchRequest(targets.flatMap { it.stopRefs }.toSet(), targets.flatMap { it.lineRefs }.toSet())
    }

    /** Contenu de chaque widget à partir des dernières données (aucun appel). */
    fun render(
        configs: List<WidgetConfig>,
        journeys: List<Journey>,
        hasKey: Boolean,
        tracking: TripStatus?,
        latest: LatestData,
        now: Instant,
    ): Rendered {
        if (tracking != null) {
            val content = trackingContent(tracking, now)
            return Rendered(configs.associate { it.widgetId to content }, emptyMap())
        }
        if (!hasKey) return Rendered(configs.associate { it.widgetId to noKeyContent() }, emptyMap())
        val advices = mutableMapOf<Journey, Advice>()
        val contents = journeysOf(configs, journeys, now).mapValues { (widgetId, journey) ->
            if (journey == null) {
                val label = schedule.roleAt(configs.first { it.widgetId == widgetId }, now).label
                return@mapValues noJourneyContent(label)
            }
            // Pas de données pour ce déplacement : on garde l'affichage précédent.
            val passages = latest.passages?.takeIf { it.covers(journey) } ?: return@mapValues null
            val advice = advices.getOrPut(journey) { advisor.advise(journey, passages, latest.disruptions, now) }
            departureContent(journey, advice, passages, now)
        }
        return Rendered(contents, advices)
    }
}
