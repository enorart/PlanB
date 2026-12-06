package fr.enorart.planb.home

import fr.enorart.planb.core.model.Disruption
import fr.enorart.planb.ui.PARIS
import java.time.Instant
import java.time.format.DateTimeFormatter

private val DAY = DateTimeFormatter.ofPattern("dd/MM").withZone(PARIS)
private val TIME = DateTimeFormatter.ofPattern("HH:mm").withZone(PARIS)

/**
 * Plages d'une perturbation, en une ligne courte, à partir de [now] :
 * « jusqu'à 16:30 », « 16/11 23:35 → 17/11 04:35 », « du 16/11 au 21/11, 23:35 → 04:35 ».
 */
internal fun periodsText(periods: List<Disruption.Period>, now: Instant): String {
    val left = periods.filter { it.end > now }.sortedBy { it.begin }
    if (left.isEmpty()) return ""
    fun at(t: Instant) = if (DAY.format(t) == DAY.format(now)) TIME.format(t) else "${DAY.format(t)} ${TIME.format(t)}"
    val single = left.singleOrNull()
    if (single != null) {
        return if (single.begin <= now) "jusqu'à ${at(single.end)}" else "${at(single.begin)} → ${at(single.end)}"
    }
    val first = left.first()
    val last = left.last()
    // Travaux de nuit répétés : mêmes heures chaque jour.
    val sameHours = left.all { TIME.format(it.begin) == TIME.format(first.begin) && TIME.format(it.end) == TIME.format(first.end) }
    val days = "du ${DAY.format(first.begin)} au ${DAY.format(last.begin)}"
    return if (sameHours) "$days, ${TIME.format(first.begin)} → ${TIME.format(first.end)}" else "$days (${left.size} plages)"
}

/** Lignes et options concernées : « H · H + RER D, H + H ». */
internal fun concernedText(lineLabels: List<String>, optionNames: List<String>): String =
    listOf(lineLabels.joinToString(", "), optionNames.joinToString(", ")).filter { it.isNotBlank() }.joinToString(" · ")

/**
 * Titre sans le nom de ligne qui le précède quand un logo l'affiche déjà : « RER D : Stade de France <> Creil
 * interrompu » → « Stade de France <> Creil interrompu » ; « Ligne H : Trafic ralenti » → « Trafic ralenti ».
 * Titre inchangé s'il ne commence pas par l'une des [lineLabels].
 */
internal fun titleWithoutLine(title: String, lineLabels: List<String>): String {
    for (label in lineLabels.sortedByDescending { it.length }) {
        val prefix = Regex("^\\s*(ligne\\s+)?" + Regex.escape(label) + "\\s*:\\s*", RegexOption.IGNORE_CASE)
        val stripped = title.replaceFirst(prefix, "")
        if (stripped != title && stripped.isNotBlank()) return stripped.replaceFirstChar(Char::uppercase)
    }
    return title
}

