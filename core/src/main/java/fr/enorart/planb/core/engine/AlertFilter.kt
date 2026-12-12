package fr.enorart.planb.core.engine

import fr.enorart.planb.core.model.Disruption
import fr.enorart.planb.core.model.Disruption.Impact
import fr.enorart.planb.core.model.DisruptionEffect
import fr.enorart.planb.core.model.Journey
import fr.enorart.planb.core.model.Segment
import fr.enorart.planb.core.source.DisruptionsSnapshot
import java.time.Duration
import java.time.Instant

/** Une perturbation retenue pour le déplacement affiché. */
data class Alert(
    val disruption: Disruption,
    /** Lignes concernées parmi celles du déplacement, ex. ["H"]. */
    val lineLabels: List<String>,
    /** Options touchées, dans l'ordre du déplacement. */
    val optionIds: List<String>,
    /** Identifiants PRIM des lignes concernées, dans le même ordre que [lineLabels] (pour leurs logos). */
    val lineRefs: List<String> = emptyList(),
)

/**
 * Type d'une info trafic, pour la regrouper à l'écran (croix, point d'exclamation, plot). Classement officiel d'IDFM,
 * dans cet ordre (choix de l'utilisatrice du 05/12/2026) : des travaux restent des travaux même s'ils interrompent la
 * ligne (les vrais « RER D … interrompu » ont la cause « travaux » et la gravité « perturbée ») ; « bloquante »
 * (`NO_SERVICE`, ex. arrêts fermés du métro 14) = interruption ; le reste = perturbation.
 */
enum class AlertKind { INTERRUPTION, DISRUPTION, WORKS }

val Disruption.kind: AlertKind
    get() = when {
        isWorks -> AlertKind.WORKS
        effect == DisruptionEffect.NO_SERVICE -> AlertKind.INTERRUPTION
        else -> AlertKind.DISRUPTION
    }

val Alert.kind: AlertKind get() = disruption.kind

/** Info trafic du déplacement, regroupée pour ne pas surcharger l'écran. */
data class JourneyAlerts(
    /** Perturbations actuelles qui touchent un train de l'option (id d'option → alertes, les plus graves d'abord). */
    val byOption: Map<String, List<Alert>> = emptyMap(),
    /** Perturbations actuelles sur une ligne empruntée, sans preuve qu'elles touchent le trajet. */
    val onLines: List<Alert> = emptyList(),
    /** Travaux des 7 prochains jours qui touchent un train d'une option. */
    val upcomingWorks: List<Alert> = emptyList(),
    /** Lignes dont l'info trafic n'a pas pu être lue. */
    val failedLines: List<String> = emptyList(),
) {
    val isEmpty: Boolean get() = byOption.isEmpty() && onLines.isEmpty() && upcomingWorks.isEmpty() && failedLines.isEmpty()

    /**
     * Toute l'info trafic du déplacement, une seule fois chacune (bouton « Info trafic ») : d'abord ce qui touche le
     * trajet (en cours, puis travaux à venir), puis le reste des lignes.
     */
    val all: List<Alert> get() = (byOption.values.flatten() + upcomingWorks + onLines).distinctBy { it.disruption.id }

    /** Perturbations (ids) qui touchent le parcours d'une option : marquées « Sur ton trajet ». */
    val onRouteIds: Set<String> get() = (byOption.values.flatten() + upcomingWorks).map { it.disruption.id }.toSet()
}

/** Portée d'une perturbation pour un trajet. */
internal enum class AlertScope { NONE, ON_LINE, ON_ROUTE }

/**
 * Ne garde que l'info trafic qui concerne le déplacement. Fonction pure.
 *
 * - Masqué : pannes d'ascenseur ou d'escalier, perturbations passées, lignes non empruntées, sections hors du trajet.
 * - « Actuelle » : une plage en cours ou qui commence dans [currentLookahead] (le temps de partir).
 * - « Travaux à venir » : travaux dont une plage commence dans [upcomingWindow], seulement s'ils touchent le trajet.
 * - Un trajet est touché si la section traverse ses gares (gares connues grâce à [Segment.Ride.via]). Si la section ne
 *   fait que partir de sa première ou dernière gare, elle peut suivre une autre branche : « sur tes lignes ».
 */
class AlertFilter(
    private val currentLookahead: Duration = Duration.ofHours(2),
    private val upcomingWindow: Duration = Duration.ofDays(7),
) {

    fun filter(journey: Journey, snapshot: DisruptionsSnapshot, now: Instant): JourneyAlerts {
        class Hit(val optionId: String, val lineLabel: String, val scope: AlertScope, val lineRef: String)

        val disruptions = linkedMapOf<String, Disruption>()
        val hits = linkedMapOf<String, MutableList<Hit>>()
        for (option in journey.options) {
            for (ride in option.segments.filterIsInstance<Segment.Ride>()) {
                for (d in snapshot.byLine[ride.lineRef].orEmpty()) {
                    if (d.accessibilityOnly) continue
                    val scope = scopeOf(ride, d)
                    if (scope == AlertScope.NONE) continue
                    disruptions.putIfAbsent(d.id, d)
                    hits.getOrPut(d.id) { mutableListOf() } += Hit(option.id, ride.lineLabel, scope, ride.lineRef)
                }
            }
        }

        val byOption = linkedMapOf<String, MutableList<Alert>>()
        val onLines = mutableListOf<Alert>()
        val upcoming = mutableListOf<Alert>()
        for ((id, d) in disruptions) {
            val all = hits.getValue(id)
            val onRoute = all.filter { it.scope == AlertScope.ON_ROUTE }
            fun alertOf(selected: List<Hit>) = Alert(
                disruption = d,
                lineLabels = selected.map { it.lineLabel }.distinct(),
                optionIds = selected.map { it.optionId }.distinct(),
                lineRefs = selected.distinctBy { it.lineLabel }.map { it.lineRef },
            )
            when {
                d.isCurrent(now) && onRoute.isNotEmpty() -> {
                    val alert = alertOf(onRoute)
                    alert.optionIds.forEach { byOption.getOrPut(it) { mutableListOf() } += alert }
                }
                d.isCurrent(now) -> onLines += alertOf(all)
            }
            // Indépendant de la plage en cours : des travaux de nuit sur plusieurs jours restent dans « Travaux »
            // pendant la première nuit (les nuits suivantes sont encore à venir).
            if (d.isWorks && onRoute.isNotEmpty() && d.isUpcoming(now)) upcoming += alertOf(onRoute)
        }

        val order = compareBy<Alert>({ it.disruption.effect.ordinal }, { it.disruption.nextBegin(now) })
        fun List<Alert>.tidy() = sortedWith(order).distinctBy { it.disruption.title }
        return JourneyAlerts(
            byOption = byOption.mapValues { it.value.tidy() },
            onLines = onLines.tidy(),
            upcomingWorks = upcoming.tidy(),
            failedLines = journey.options
                .flatMap { it.segments.filterIsInstance<Segment.Ride>() }
                .filter { it.lineRef in snapshot.errors }
                .map { it.lineLabel }.distinct(),
        )
    }

    private fun Disruption.isCurrent(now: Instant): Boolean =
        periods.any { it.end > now && it.begin <= now + currentLookahead }

    /** Une plage commence après la fenêtre « actuelle » (déjà affichée en bandeau) et dans [upcomingWindow]. */
    private fun Disruption.isUpcoming(now: Instant): Boolean =
        periods.any { it.begin > now + currentLookahead && it.begin <= now + upcomingWindow }

    /** Début de la plage en cours ou de la prochaine (sert au tri). */
    private fun Disruption.nextBegin(now: Instant): Instant =
        periods.firstOrNull { it.end > now }?.begin ?: Instant.MAX

    internal companion object {
        fun scopeOf(ride: Segment.Ride, d: Disruption): AlertScope =
            d.impacts.maxOfOrNull { scopeOf(ride, it, d) } ?: AlertScope.NONE

        private fun scopeOf(ride: Segment.Ride, impact: Impact, d: Disruption): AlertScope {
            val zones = ride.via.map { it.zone }
            return when (impact) {
                is Impact.WholeLine -> when {
                    impact.lineRef != ride.lineRef -> AlertScope.NONE
                    // Toute la ligne sans précision : seule une interruption touche forcément le trajet.
                    d.effect == DisruptionEffect.NO_SERVICE -> AlertScope.ON_ROUTE
                    else -> AlertScope.ON_LINE
                }
                is Impact.Section -> {
                    if (impact.lineRef != ride.lineRef) return AlertScope.NONE
                    if (zones.isEmpty()) return AlertScope.ON_LINE
                    val a = zones.indexOf(impact.fromZone)
                    val b = zones.indexOf(impact.toZone)
                    val interior = 1 until zones.size - 1
                    when {
                        a >= 0 && b >= 0 -> AlertScope.ON_ROUTE
                        a in interior || b in interior -> AlertScope.ON_ROUTE
                        a >= 0 || b >= 0 -> AlertScope.ON_LINE
                        else -> AlertScope.NONE
                    }
                }
                is Impact.Stop -> {
                    val ends = setOf(ride.boardStopRef, ride.alightStopRef)
                    val endZones = listOfNotNull(zones.firstOrNull(), zones.lastOrNull())
                    val atEnd = (impact.stopRef != null && impact.stopRef in ends) ||
                        (impact.zone != null && impact.zone in endZones)
                    val passed = (impact.zone != null && impact.zone in zones) ||
                        (impact.stopRef != null && ride.via.any { it.stopRef == impact.stopRef })
                    when {
                        // Gare de montée ou de descente : un arrêt non desservi ou fermé change tout.
                        atEnd -> AlertScope.ON_ROUTE
                        // Gare traversée (le train peut passer sans s'arrêter) ou parcours inconnu.
                        passed || zones.isEmpty() -> AlertScope.ON_LINE
                        else -> AlertScope.NONE
                    }
                }
            }
        }
    }
}
