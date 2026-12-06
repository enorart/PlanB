package fr.enorart.planb.ui

import fr.enorart.planb.core.config.JourneyRole
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

// Formats et libellés partagés par tous les écrans.

val PARIS: ZoneId = ZoneId.of("Europe/Paris")
private val HHMM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm").withZone(PARIS)

/** Heure de Paris : "08:05". Les secondes sont tronquées (08:05:59 → "08:05"), jamais arrondies. */
fun Instant.hhmm(): String = HHMM.format(this)

/**
 * Durée entre deux heures **telles qu'elles sont affichées** par [hhmm] : 08:05:59 → 08:33:01 = 28 min, comme
 * « 08:05 → 08:33 ». À utiliser pour toute durée affichée à côté de ses heures de début et de fin.
 * Des durées affichées bout à bout s'additionnent donc exactement (08:05 → 08:20 → 08:33 : 15 + 13 = 28 min).
 */
fun clockDuration(from: Instant, to: Instant): Duration =
    Duration.between(from.truncatedTo(ChronoUnit.MINUTES), to.truncatedTo(ChronoUnit.MINUTES))

/**
 * Durée arrondie à la minute la plus proche : "6 min", "1 h 12 min". Pour une durée entre deux heures affichées,
 * passer par [clockDuration] (sinon « 08:05 → 08:33 · 27 min » est possible).
 */
fun Duration.pretty(): String {
    val minutes = (seconds + 30) / 60
    return if (minutes < 60) "$minutes min" else "${minutes / 60} h %02d min".format(minutes % 60)
}

/** Minutes arrondies au supérieur (les durées éditées sont toujours des minutes entières). */
fun Duration.minutesCeil(): Long = (seconds + 59) / 60

/** [word] au pluriel si [n] > 1 : plural(2, "gare") = "gares". */
fun plural(n: Int, word: String): String = if (n > 1) "${word}s" else word

/** Nombre suivi du mot accordé : count(1, "appel") = "1 appel", count(3, "appel") = "3 appels". */
fun count(n: Int, word: String): String = "$n ${plural(n, word)}"

/** « Créer l'aller », « Créer le retour ». */
val JourneyRole.createLabel: String
    get() = if (this == JourneyRole.OUTBOUND) "Créer l'aller" else "Créer le retour"
