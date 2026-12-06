package fr.enorart.planb.widget

import fr.enorart.planb.core.config.RefreshPlan
import fr.enorart.planb.core.config.TimeWindow
import fr.enorart.planb.core.config.WidgetConfig
import fr.enorart.planb.core.config.WidgetJourney
import fr.enorart.planb.core.engine.DailyCalls
import java.time.DayOfWeek
import java.time.LocalTime

// Textes et modifications des réglages d'un widget (écran de configuration, section « Widgets » des Paramètres). Fonctions pures.

/** « lun. », « mar. »… dans l'ordre de la semaine. */
internal val DayOfWeek.shortLabel: String
    get() = when (this) {
        DayOfWeek.MONDAY -> "lun."
        DayOfWeek.TUESDAY -> "mar."
        DayOfWeek.WEDNESDAY -> "mer."
        DayOfWeek.THURSDAY -> "jeu."
        DayOfWeek.FRIDAY -> "ven."
        DayOfWeek.SATURDAY -> "sam."
        DayOfWeek.SUNDAY -> "dim."
    }

internal fun LocalTime.hhmm(): String = "%02d:%02d".format(hour, minute)

/** « Aller », « Retour », « Aller, puis Retour dès 13:00 ». */
internal fun WidgetConfig.journeyText(): String = when (journey) {
    WidgetJourney.OUTBOUND -> "Aller"
    WidgetJourney.RETURN -> "Retour"
    WidgetJourney.AUTO -> "Aller, puis Retour dès ${switchAt.hhmm()}"
}

/** « lun.–ven. », « tous les jours », « lun., mar., jeu. », « aucun jour ». */
internal fun Set<DayOfWeek>.daysText(): String = when {
    isEmpty() -> "aucun jour"
    size == 7 -> "tous les jours"
    this == RefreshPlan.WEEKDAYS -> "lun.–ven."
    else -> sorted().joinToString(", ") { it.shortLabel }
}

/** « manuel », « 07:00–09:00, 17:00–19:30 · lun.–ven. · toutes les 10 min ». */
internal fun RefreshPlan.text(): String =
    if (!auto) "manuel"
    else "${windows.joinToString(", ") { "${it.start.hhmm()}–${it.end.hhmm()}" }} · ${days.daysText()} · toutes les ${every.toMinutes()} min"

/**
 * Résumé court d'un widget (section « Widgets » des Paramètres) : « Retour · auto · 2 plages · lun.–ven. · 10 min »,
 * « Aller · manuel ». Le détail est dans les réglages du widget.
 */
internal fun WidgetConfig.summary(): String {
    if (!refresh.auto) return "${journeyText()} · manuel"
    val windows = refresh.windows.singleOrNull()?.let { "${it.start.hhmm()}–${it.end.hhmm()}" } ?: "${refresh.windows.size} plages"
    val days = with(refresh.days) { if (size in 1..6 && this != RefreshPlan.WEEKDAYS) "$size jours" else daysText() }
    return "${journeyText()} · auto · $windows · $days · ${refresh.every.toMinutes()} min"
}

/** « ≈ 108 appels/jour (prochains passages) · 48 appels/jour (info trafic) » ; « aucun appel automatique ». */
internal fun DailyCalls.text(): String =
    if (passages == 0 && traffic == 0) "aucun appel automatique"
    else "≈ $passages appels/jour (prochains passages) · $traffic appels/jour (info trafic)"

/** Active ou désactive un jour (ex. jours de télétravail). */
internal fun RefreshPlan.toggled(day: DayOfWeek): RefreshPlan = copy(days = if (day in days) days - day else days + day)

/** Ajoute une seconde plage (soir par défaut, ou après la première). */
internal fun RefreshPlan.withAddedWindow(): RefreshPlan {
    if (windows.size >= RefreshPlan.MAX_WINDOWS) return this
    val first = windows.firstOrNull()
    val added = when {
        first == null -> RefreshPlan.MORNING
        first.end <= RefreshPlan.EVENING.start -> RefreshPlan.EVENING
        else -> RefreshPlan.MORNING
    }
    return copy(windows = (windows + added).sortedBy { it.start })
}

internal fun RefreshPlan.withoutWindow(index: Int): RefreshPlan =
    if (windows.size <= 1) this else copy(windows = windows.filterIndexed { i, _ -> i != index })

/** Nouvelle heure de début ou de fin d'une plage ; null si la plage serait vide (début après la fin). */
internal fun RefreshPlan.withWindowTime(index: Int, start: LocalTime? = null, end: LocalTime? = null): RefreshPlan? {
    val current = windows.getOrNull(index) ?: return null
    val newStart = start ?: current.start
    val newEnd = end ?: current.end
    if (newStart >= newEnd) return null
    return copy(windows = windows.toMutableList().also { it[index] = TimeWindow(newStart, newEnd) }.sortedBy { it.start })
}
