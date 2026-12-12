package fr.enorart.planb.core.engine

import fr.enorart.planb.core.config.JourneyRole
import fr.enorart.planb.core.config.WidgetConfig
import fr.enorart.planb.core.config.WidgetJourney
import fr.enorart.planb.core.config.byRole
import fr.enorart.planb.core.model.Journey
import fr.enorart.planb.core.source.lineRefs
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Coût d'un rafraîchissement automatique : appels par jour (prochains passages, info trafic). */
data class DailyCalls(val passages: Int, val traffic: Int) {
    operator fun plus(other: DailyCalls) = DailyCalls(passages + other.passages, traffic + other.traffic)

    companion object {
        val ZERO = DailyCalls(0, 0)
    }
}

/**
 * Règles horaires des widgets (fonctions pures, heure locale de [zone]) : déplacement affiché, plages de
 * rafraîchissement automatique, prochain réveil, coût. Sans widget ou sans plage : aucun réveil.
 *
 * Dans une plage, les rafraîchissements tombent à `début, début + fréquence, …` (avant la fin).
 */
class WidgetSchedule(private val zone: ZoneId = ZoneId.of("Europe/Paris")) {

    /** Déplacement affiché par le widget à [now] (mode automatique : Retour à partir de [WidgetConfig.switchAt]). */
    fun roleAt(config: WidgetConfig, now: Instant): JourneyRole = roleAt(config, now.atZone(zone).toLocalTime())

    private fun roleAt(config: WidgetConfig, time: LocalTime): JourneyRole = when (config.journey) {
        WidgetJourney.OUTBOUND -> JourneyRole.OUTBOUND
        WidgetJourney.RETURN -> JourneyRole.RETURN
        WidgetJourney.AUTO -> if (time < config.switchAt) JourneyRole.OUTBOUND else JourneyRole.RETURN
    }

    /** Le widget est-il dans une de ses plages de rafraîchissement automatique à [now] ? */
    fun isActive(config: WidgetConfig, now: Instant): Boolean {
        val local = now.atZone(zone)
        val plan = config.refresh
        return plan.auto && local.dayOfWeek in plan.days &&
            plan.windows.any { local.toLocalTime() >= it.start && local.toLocalTime() < it.end }
    }

    /** Prochain rafraîchissement automatique (strictement après [now]) parmi [configs] ; null : aucun. */
    fun nextRefresh(configs: List<WidgetConfig>, now: Instant): Instant? =
        configs.mapNotNull { nextRefresh(it, now) }.minOrNull()

    private fun nextRefresh(config: WidgetConfig, now: Instant): Instant? {
        val plan = config.refresh
        if (!plan.auto || plan.days.isEmpty() || plan.windows.isEmpty()) return null
        val today = now.atZone(zone).toLocalDate()
        // Une semaine plus un jour suffit à trouver le prochain jour actif.
        for (offset in 0L..7L) {
            val day = today.plusDays(offset)
            if (day.dayOfWeek !in plan.days) continue
            slots(config, day).firstOrNull { it > now }?.let { return it }
        }
        return null
    }

    /** Heures de rafraîchissement d'un jour donné, dans l'ordre. */
    private fun slots(config: WidgetConfig, day: LocalDate): List<Instant> =
        config.refresh.windows.flatMap { localSlots(config, it.start, it.end) }
            .sorted()
            .map { day.atTime(it).atZone(zone).toInstant() }

    private fun localSlots(config: WidgetConfig, start: LocalTime, end: LocalTime): List<LocalTime> =
        generateSequence(start) { it.plus(config.refresh.every) }
            .takeWhile { it < end && it >= start } // >= start : pas de retour à minuit
            .toList()

    /**
     * Appels par jour du rafraîchissement automatique de [configs] pour le jour le plus chargé. Plusieurs widgets
     * rafraîchis à la même heure se partagent les appels (une gare n'est interrogée qu'une fois).
     */
    fun dailyCalls(configs: List<WidgetConfig>, journeys: List<Journey>): DailyCalls =
        DayOfWeek.entries.map { day ->
            val bySlot = configs.filter { it.refresh.auto && day in it.refresh.days }
                .flatMap { config ->
                    config.refresh.windows.flatMap { w -> localSlots(config, w.start, w.end) }.distinct().mapNotNull { slot ->
                        journeys.byRole(roleAt(config, slot))?.let { slot to it }
                    }
                }
                .groupBy({ it.first }, { it.second })
            bySlot.values.fold(DailyCalls.ZERO) { acc, js ->
                acc + DailyCalls(js.flatMap { it.stopRefs }.toSet().size, js.flatMap { it.lineRefs }.toSet().size)
            }
        }.maxByOrNull { it.passages + it.traffic } ?: DailyCalls.ZERO
}
