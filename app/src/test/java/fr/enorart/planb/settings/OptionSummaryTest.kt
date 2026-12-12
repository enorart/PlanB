package fr.enorart.planb.settings

import fr.enorart.planb.core.model.RouteOption
import fr.enorart.planb.core.model.Segment
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration

class OptionSummaryTest {

    private fun min(m: Long) = Duration.ofMinutes(m)
    private fun walk(m: Long) = Segment.Walk(min(m), "marche")
    private fun ride(line: String, from: String, to: String, fromRef: String = from, toRef: String = to) =
        Segment.Ride("L:$line", line, "S:$fromRef", "S:$toRef", from, to, min(10))

    @Test
    fun `gares de correspondance et nombre de changements`() {
        val option = RouteOption(
            "c", "H + RER C + M14",
            listOf(
                walk(8),
                ride("H", "Taverny", "Ermont - Eaubonne"),
                ride("RER C", "Ermont - Eaubonne", "Saint-Ouen"),
                ride("M14", "Saint-Ouen", "Saint-Denis - Pleyel", fromRef = "Saint-Ouen-M14"),
                walk(5),
            ),
        )
        assertEquals("Taverny → Ermont - Eaubonne → Saint-Ouen → Saint-Denis - Pleyel", option.stationChain())
        assertEquals("marche 13 min · 2 correspondances", option.summary())
        assertEquals("5 gares à interroger", option.stopCountText())
    }

    @Test
    fun `deux H + H se distinguent par leur gare de changement`() {
        val viaEpinay = RouteOption("a", "H + H", listOf(ride("H", "Taverny", "Épinay - Villetaneuse"), ride("H", "Épinay - Villetaneuse", "Saint-Denis")))
        val viaErmont = RouteOption("b", "H + H", listOf(ride("H", "Taverny", "Ermont - Eaubonne"), ride("H", "Ermont - Eaubonne", "Saint-Denis")))
        assertEquals("Taverny → Épinay - Villetaneuse → Saint-Denis", viaEpinay.stationChain())
        assertEquals("Taverny → Ermont - Eaubonne → Saint-Denis", viaErmont.stationChain())
    }

    @Test
    fun `correspondance nommee par la gare de descente, trajet direct, sans marche`() {
        // Le RER B descend à « Châtelet - Les Halles », le M14 part de « Châtelet » : un seul nom, celui de la descente.
        val change = RouteOption(
            "x", "H + RER B + M14",
            listOf(
                ride("H", "Taverny", "Gare du Nord"),
                ride("RER B", "Gare du Nord", "Châtelet - Les Halles"),
                ride("M14", "Châtelet", "Saint-Denis - Pleyel"),
            ),
        )
        assertEquals("Taverny → Gare du Nord → Châtelet - Les Halles → Saint-Denis - Pleyel", change.stationChain())
        val direct = RouteOption("d", "H", listOf(walk(10), ride("H", "Taverny", "Paris Nord")))
        assertEquals("marche 10 min · direct", direct.summary())
        assertEquals("1 correspondance", RouteOption("e", "H + D", listOf(ride("H", "A", "B"), ride("D", "B", "C"))).summary())
        assertEquals("1 gare à interroger", RouteOption("f", "?", listOf(ride("X", "A", "A"))).stopCountText())
    }
}
