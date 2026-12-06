package fr.enorart.planb.core.config

import fr.enorart.planb.core.model.Journey
import fr.enorart.planb.core.model.RouteOption
import fr.enorart.planb.core.model.Segment
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

// Modifications d'options et calculs d'affichage des Paramètres. Fonctions pures, testées dans :core.

/** Nombre d'appels stop-monitoring par rafraîchissement : un par gare, toutes options confondues. */
val Journey.refreshCost: Int get() = stopRefs.size

/**
 * Enchaînement d'une option (ligne, montée, descente de chaque trajet) : deux options de même signature
 * prennent les mêmes trains, quels que soient leurs identifiants, noms, marches ou marges.
 */
val RouteOption.signature: String
    get() = segments.filterIsInstance<Segment.Ride>()
        .joinToString(">") { "${it.lineRef}|${it.boardStopRef}|${it.alightStopRef}" }

/** Identifiant stable dérivé de l'enchaînement : la même option garde le même id d'une recherche à l'autre. */
fun RouteOption.stableId(): String = UUID.nameUUIDFromBytes(signature.toByteArray(Charsets.UTF_8)).toString()

/** Remplace l'option de même identifiant, sinon l'ajoute à la fin. */
fun Journey.withOption(option: RouteOption): Journey =
    if (options.any { it.id == option.id }) copy(options = options.map { if (it.id == option.id) option else it })
    else copy(options = options + option)

fun Journey.withoutOption(optionId: String): Journey = copy(options = options.filter { it.id != optionId })

/** Ajoute à la fin les options dont l'enchaînement n'est pas déjà présent. */
fun Journey.withAddedOptions(added: List<RouteOption>): Journey {
    val known = options.map { it.signature }.toMutableSet()
    return copy(options = options + added.filter { known.add(it.signature) })
}

/** Durée de la marche du segment [index]. */
fun RouteOption.withWalk(index: Int, duration: Duration): RouteOption =
    replace<Segment.Walk>(index) { it.copy(duration = duration.atLeastZero()) }

/** Marge de correspondance avant le trajet du segment [index]. */
fun RouteOption.withTransferMargin(index: Int, margin: Duration): RouteOption =
    replace<Segment.Ride>(index) { it.copy(transferMargin = margin.atLeastZero()) }

/** Fréquence de repli du trajet [index] (au moins 1 min ; null = pas de repli). */
fun RouteOption.withFallbackHeadway(index: Int, headway: Duration?): RouteOption =
    replace<Segment.Ride>(index) { it.copy(fallbackHeadway = headway?.let { h -> maxOf(h, Duration.ofMinutes(1)) }) }

// --- Édition des segments (éditeur d'option) ---------------------------------------------------------------

/** Remplace le segment [index]. */
fun RouteOption.withSegment(index: Int, segment: Segment): RouteOption {
    require(index in segments.indices) { "Segment $index invalide" }
    return copy(segments = segments.toMutableList().also { it[index] = segment })
}

/** Retire le segment [index] (les marches devenues voisines sont fusionnées par [normalized]). */
fun RouteOption.withoutSegment(index: Int): RouteOption {
    require(index in segments.indices) { "Segment $index invalide" }
    return copy(segments = segments.toMutableList().also { it.removeAt(index) })
}

/** Ajoute un trajet en transport à la fin, avant la marche finale. */
fun RouteOption.withRideAdded(ride: Segment.Ride): RouteOption {
    val lastWalk = segments.lastOrNull() as? Segment.Walk
    return copy(segments = if (lastWalk == null) segments + ride else segments.dropLast(1) + ride + lastWalk)
}

/**
 * Forme canonique d'une option éditée à la main : une marche au début et à la fin (0 min possible), jamais deux
 * marches de suite (fusionnées : c'est le cas d'un trajet retiré entre deux marches). Les libellés des marches
 * initiale et finale suivent les gares : « [origin] → Taverny », « Saint-Denis → [destination] ».
 */
fun RouteOption.normalized(origin: String? = null, destination: String? = null): RouteOption {
    val merged = mutableListOf<Segment>()
    for (segment in segments) {
        val previous = merged.lastOrNull()
        if (segment is Segment.Walk && previous is Segment.Walk) {
            merged[merged.lastIndex] = previous.copy(duration = previous.duration + segment.duration)
        } else {
            merged += segment
        }
    }
    if (merged.firstOrNull() !is Segment.Walk) merged.add(0, Segment.Walk(Duration.ZERO, ""))
    if (merged.size == 1 || merged.last() !is Segment.Walk) merged += Segment.Walk(Duration.ZERO, "")
    val rides = merged.filterIsInstance<Segment.Ride>()
    if (rides.isNotEmpty()) {
        val first = merged.first() as Segment.Walk
        merged[0] = first.copy(label = "${origin ?: "Départ"} → ${rides.first().boardLabel}")
        val last = merged.last() as Segment.Walk
        merged[merged.lastIndex] = last.copy(label = "${rides.last().alightLabel} → ${destination ?: "Arrivée"}")
    }
    return copy(segments = merged)
}

/** Nom proposé : les lignes dans l'ordre, « H + H », « H + RER C + M14 ». */
fun RouteOption.autoName(): String =
    segments.filterIsInstance<Segment.Ride>().joinToString(" + ") { it.lineLabel }.ifEmpty { "Option" }

/** Le trajet [index] suit-il directement un autre trajet (donc une correspondance) ? */
fun RouteOption.isTransfer(index: Int): Boolean =
    segments.getOrNull(index) is Segment.Ride && segments.getOrNull(index - 1) is Segment.Ride

private inline fun <reified T : Segment> RouteOption.replace(index: Int, change: (T) -> T): RouteOption {
    val segment = segments.getOrNull(index) as? T ?: throw IllegalArgumentException("Segment $index invalide")
    return copy(segments = segments.toMutableList().also { it[index] = change(segment) })
}

private fun Duration.atLeastZero(): Duration = if (isNegative) Duration.ZERO else this

/**
 * Prochain jour de semaine (lundi à vendredi) à l'heure [time], strictement après [now].
 * Les propositions sont calculées sur un jour ouvré type, avec l'horaire théorique.
 */
fun nextWeekday(time: LocalTime, now: Instant, zone: ZoneId): Instant {
    var candidate = now.atZone(zone).toLocalDate().atTime(time).atZone(zone)
    while (!candidate.toInstant().isAfter(now) || candidate.dayOfWeek in WEEKEND) {
        candidate = candidate.plusDays(1).toLocalDate().atTime(time).atZone(zone)
    }
    return candidate.toInstant()
}

private val WEEKEND = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
