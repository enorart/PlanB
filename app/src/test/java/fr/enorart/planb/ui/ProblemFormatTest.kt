package fr.enorart.planb.ui

import fr.enorart.planb.core.model.PlanProblem
import fr.enorart.planb.core.model.Segment
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration
import java.time.Instant

class ProblemFormatTest {

    private fun t(hhmm: String): Instant = Instant.parse("2026-11-09T$hhmm:00Z")   // novembre : Paris = UTC + 1

    private val rerD = Segment.Ride("L:D", "RER D", "S:GDN", "S:SDF", "Gare du Nord", "Stade de France", Duration.ofMinutes(5))

    @Test
    fun `un texte par probleme, heures de Paris`() {
        assertEquals("L'option ne contient aucun trajet en transport.", PlanProblem.NoRide.text())
        assertEquals("Données indisponibles pour Taverny, Gare du Nord.",
            PlanProblem.DataUnavailable(listOf("Taverny", "Gare du Nord")).text())
        assertEquals("Aucun départ RER D à Gare du Nord vers Stade de France après 23:15.",
            PlanProblem.NoDeparture(rerD, t("22:15")).text())
        assertEquals("Départ de 09:00 : aucune correspondance RER D à Gare du Nord vers Stade de France après 09:35.",
            PlanProblem.NoConnection(t("08:00"), rerD, t("08:35")).text())
        assertEquals("Le RER D ne dessert plus Stade de France : arrêt supprimé.", PlanProblem.AlightCancelled(rerD).text())
        assertEquals("Suite du trajet introuvable.", PlanProblem.TripIncomplete.text())
    }
}
