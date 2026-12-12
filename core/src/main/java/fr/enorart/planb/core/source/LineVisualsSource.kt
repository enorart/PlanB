package fr.enorart.planb.core.source

import fr.enorart.planb.core.model.LineIcon
import fr.enorart.planb.core.model.LineInfo
import fr.enorart.planb.core.model.LineVisuals
import fr.enorart.planb.core.model.TransitLine
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Logos officiels des lignes (API IDFM « Signalétique », sans les bus). */
fun interface LineIconSource {
    /**
     * Logos par identifiant PRIM ("STIF:Line::C01737:"). [since] null : tous ; sinon seulement ceux modifiés depuis
     * cette date (mise à jour incrémentale). 1 appel.
     */
    suspend fun fetchIcons(since: LocalDate?): Map<String, LineIcon>
}

/** Visuels des lignes gardés sur le téléphone. */
interface LineVisualsRepository {
    suspend fun load(): LineVisuals
    suspend fun save(visuals: LineVisuals)
}

/**
 * Tient à jour les visuels des lignes, en économisant les appels :
 * - logos : tous au premier appel, puis au plus une fois par [iconsEvery] seulement ceux modifiés depuis le dernier
 *   appel (quota de l'API : 50/jour) ;
 * - couleurs et familles (Navitia `lines`, déjà utilisé par les filtres) : au plus une fois par [linesEvery].
 * Chaque partie échoue seule et sera retentée à l'appel suivant (la date n'avance qu'en cas de succès).
 */
class LineVisualsUpdater(
    private val icons: LineIconSource,
    private val lines: suspend () -> List<TransitLine>,
    private val clock: Clock,
    private val zone: ZoneId = ZoneId.of("Europe/Paris"),
    private val iconsEvery: Long = 7,
    private val linesEvery: Long = 30,
) {
    /** Nouvelle version de [current] (identique si rien n'était à rafraîchir ou si tout a échoué). */
    suspend fun refresh(current: LineVisuals): LineVisuals {
        val today = LocalDate.now(clock.withZone(zone))
        var result = current
        val iconsDay = current.iconsFetchedOn?.let(LocalDate::parse)
        if (iconsDay == null || ChronoUnit.DAYS.between(iconsDay, today) >= iconsEvery) {
            // Depuis le jour du dernier appel (inclus) : un logo modifié ce jour-là n'est pas manqué.
            runCatching { icons.fetchIcons(iconsDay) }.onSuccess { fetched ->
                result = result.copy(icons = result.icons + fetched, iconsFetchedOn = today.toString())
            }
        }
        val linesDay = current.linesFetchedOn?.let(LocalDate::parse)
        if (linesDay == null || ChronoUnit.DAYS.between(linesDay, today) >= linesEvery) {
            runCatching { lines() }.onSuccess { fetched ->
                result = result.copy(lines = lineInfos(fetched), linesFetchedOn = today.toString())
            }
        }
        return result
    }

    /** Une entrée par identifiant (les 10 TER regroupés sous « TER » partagent la même). */
    private fun lineInfos(lines: List<TransitLine>): Map<String, LineInfo> =
        lines.flatMap { line -> line.refs.map { it to LineInfo(line.label, line.mode, line.color) } }.toMap()
}
