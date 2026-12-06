package fr.enorart.planb.core.config

import fr.enorart.planb.core.model.Journey
import fr.enorart.planb.core.model.JourneyPlace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JourneyRolesTest {

    private val aller = Journey("aller", "Aller", emptyList())
    private val retour = Journey("retour", "Retour", emptyList())

    @Test
    fun `role retrouve par identifiant`() {
        val journeys = listOf(aller, retour)
        assertEquals(aller, journeys.byRole(JourneyRole.OUTBOUND))
        assertEquals(retour, journeys.byRole(JourneyRole.RETURN))
        assertNull(listOf(aller).byRole(JourneyRole.RETURN))
        assertEquals(JourneyRole.RETURN, JourneyRole.of(retour))
        assertEquals(JourneyRole.RETURN, JourneyRole.OUTBOUND.opposite)
        assertEquals(java.time.LocalTime.of(8, 0), JourneyRole.OUTBOUND.usualTime)
        assertEquals(java.time.LocalTime.of(18, 0), JourneyRole.RETURN.usualTime)
    }

    @Test
    fun `ajout du retour apres l'aller`() {
        assertEquals(listOf(aller, retour), listOf(aller).withJourney(retour))
    }

    @Test
    fun `retour seul puis aller - ordre Aller, Retour`() {
        assertEquals(listOf(aller, retour), listOf(retour).withJourney(aller))
    }

    @Test
    fun `role deja present - remplace, jamais plus de deux trajets`() {
        val nouvelAller = aller.copy(destination = JourneyPlace("Travail", 2.35, 48.92))
        val updated = listOf(aller, retour).withJourney(nouvelAller)
        assertEquals(listOf(nouvelAller, retour), updated)
    }
}
