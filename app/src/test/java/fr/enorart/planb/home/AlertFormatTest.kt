package fr.enorart.planb.home

import fr.enorart.planb.core.model.Disruption.Period
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class AlertFormatTest {

    private val now = Instant.parse("2026-11-14T15:14:00Z")   // samedi 16:14 à Paris
    private fun at(iso: String) = Instant.parse(iso)

    @Test
    fun `en cours aujourd'hui - jusqu'a l'heure`() {
        assertEquals("jusqu'à 16:30", periodsText(listOf(Period(at("2026-11-14T13:51:55Z"), at("2026-11-14T15:30:00Z"))), now))
    }

    @Test
    fun `une plage future - date et heure`() {
        assertEquals("16/11 23:35 → 17/11 04:35", periodsText(listOf(Period(at("2026-11-16T22:35:00Z"), at("2026-11-17T03:35:00Z"))), now))
    }

    @Test
    fun `nuits repetees - du au, memes heures`() {
        // Cas réel : H interrompu Épinay / Ermont, 6 nuits (plages données dans le désordre).
        val nights = (16..21).reversed().map { d ->
            Period(at("2026-11-${d}T22:35:00Z"), at("2026-11-${d + 1}T03:35:00Z"))
        }
        assertEquals("du 16/11 au 21/11, 23:35 → 04:35", periodsText(nights, now))
    }

    @Test
    fun `plages passees ignorees, heures differentes - nombre de plages`() {
        val periods = listOf(
            Period(at("2026-11-13T08:00:00Z"), at("2026-11-13T09:00:00Z")),   // passée
            Period(at("2026-11-16T09:10:00Z"), at("2026-11-16T13:20:00Z")),
            Period(at("2026-11-17T22:00:00Z"), at("2026-11-18T03:00:00Z")),
        )
        assertEquals("du 16/11 au 17/11 (2 plages)", periodsText(periods, now))
        assertEquals("", periodsText(periods.take(1), now))
    }

    @Test
    fun `lignes et options concernees`() {
        assertEquals("H · H + RER D, H + H", concernedText(listOf("H"), listOf("H + RER D", "H + H")))
    }

    @Test
    fun `titre sans le nom de ligne remplace par le logo`() {
        assertEquals("Stade de France <> Creil interrompu du 05 au 06/12.",
            titleWithoutLine("RER D : Stade de France <> Creil interrompu du 05 au 06/12.", listOf("RER D")))
        assertEquals("Trafic ralenti", titleWithoutLine("Ligne H : Trafic ralenti", listOf("H")))
        // Ne commence pas par la ligne : inchangé (le logo s'ajoute simplement devant).
        assertEquals("Travaux à Épinay", titleWithoutLine("Travaux à Épinay", listOf("H")))
        assertEquals("H", titleWithoutLine("H", listOf("H")))
    }
}
