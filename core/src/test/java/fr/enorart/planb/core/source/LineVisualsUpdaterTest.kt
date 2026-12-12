package fr.enorart.planb.core.source

import fr.enorart.planb.core.model.IconShape
import fr.enorart.planb.core.model.LineIcon
import fr.enorart.planb.core.model.LineVisuals
import fr.enorart.planb.core.model.TransitLine
import fr.enorart.planb.core.model.TransitMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class LineVisualsUpdaterTest {

    private val h = "STIF:Line::C01737:"
    private val m14 = "STIF:Line::C01384:"
    private fun icon(color: String) = LineIcon(60f, 60f, listOf(IconShape("M0 0", color)))

    /** Source de logos qui note chaque appel ; [fail] : appel en échec (réseau, quota). */
    private class FakeIcons(var result: Map<String, LineIcon>, var fail: Boolean = false) : LineIconSource {
        val calls = mutableListOf<LocalDate?>()
        override suspend fun fetchIcons(since: LocalDate?): Map<String, LineIcon> {
            calls += since
            if (fail) error("réseau")
            return result
        }
    }

    private val navitiaLines = listOf(
        TransitLine("H", TransitMode.TRAIN, setOf(h), "84653D"),
        TransitLine("M14", TransitMode.METRO, setOf(m14), "640082"),
        TransitLine("TER", TransitMode.TRAIN, setOf("STIF:Line::C00001:", "STIF:Line::C00002:"), null),
    )
    private var lineCalls = 0
    private val lines: suspend () -> List<TransitLine> = { lineCalls++; navitiaLines }

    private fun clock(day: String) = Clock.fixed(Instant.parse("${day}T10:00:00Z"), ZoneOffset.UTC)

    @Test
    fun `cache vide - tous les logos et les lignes, une fois`() = runBlocking {
        val icons = FakeIcons(mapOf(h to icon("8D653D"), m14 to icon("65318F")))
        val updater = LineVisualsUpdater(icons, lines, clock("2026-12-05"))

        val first = updater.refresh(LineVisuals())

        assertEquals(listOf<LocalDate?>(null), icons.calls)
        assertEquals(1, lineCalls)
        assertEquals(setOf(h, m14), first.icons.keys)
        assertEquals("2026-12-05", first.iconsFetchedOn)
        assertEquals("84653D", first.color(h))
        assertEquals(TransitMode.METRO, first.mode(m14))
        // Les TER partagent l'entrée « TER ».
        assertEquals("TER", first.lines["STIF:Line::C00002:"]?.label)

        // Relancé le même jour (deuxième démarrage) : aucun appel.
        assertEquals(first, updater.refresh(first))
        assertEquals(1, icons.calls.size)
        assertEquals(1, lineCalls)
    }

    @Test
    fun `une semaine plus tard - seulement les logos modifies depuis le dernier appel`() = runBlocking {
        val current = LineVisuals(
            icons = mapOf(h to icon("000000"), m14 to icon("65318F")),
            iconsFetchedOn = "2026-12-01",
            linesFetchedOn = "2026-11-20",
        )
        val icons = FakeIcons(mapOf(h to icon("8D653D")))

        // 6 jours : rien.
        assertEquals(current, LineVisualsUpdater(icons, lines, clock("2026-12-07")).refresh(current))
        assertTrue(icons.calls.isEmpty())

        // 7 jours : mise à jour depuis le 01/12 ; le logo modifié remplace l'ancien, les autres restent.
        val updated = LineVisualsUpdater(icons, lines, clock("2026-12-08")).refresh(current)
        assertEquals(listOf<LocalDate?>(LocalDate.of(2026, 12, 1)), icons.calls)
        assertEquals("8D653D", updated.icon(h)!!.shapes.first().fill)
        assertEquals("65318F", updated.icon(m14)!!.shapes.first().fill)
        assertEquals("2026-12-08", updated.iconsFetchedOn)
        // Lignes Navitia : moins de 30 jours, pas d'appel.
        assertEquals(0, lineCalls)
    }

    @Test
    fun `echec - rien de perdu, nouvel essai au prochain demarrage`() = runBlocking {
        val icons = FakeIcons(emptyMap(), fail = true)
        val updater = LineVisualsUpdater(icons, { error("réseau") }, clock("2026-12-05"))

        val result = updater.refresh(LineVisuals())

        assertEquals(LineVisuals(), result)
        assertNull(result.iconsFetchedOn)
        updater.refresh(result)
        assertEquals(2, icons.calls.size)
    }
}
