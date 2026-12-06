package fr.enorart.planb.home

import fr.enorart.planb.core.model.Journey
import fr.enorart.planb.core.model.OptionPlan
import fr.enorart.planb.core.model.PlanProblem
import fr.enorart.planb.core.model.RouteOption
import fr.enorart.planb.core.model.Segment
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration
import java.time.Instant

class StopErrorsTest {

    private fun ride(from: String, to: String) =
        Segment.Ride("L:H", "H", "S:$from", "S:$to", from, to, Duration.ofMinutes(10))

    private val journey = Journey(
        "aller", "Aller",
        listOf(RouteOption("a", "H + H", listOf(ride("Taverny", "Épinay"), ride("Épinay", "Saint-Denis")))),
    )
    private val offline = "Pas de connexion internet."

    @Test
    fun `toutes les gares en echec pour la meme raison - un seul message, sans nom de gare`() {
        val errors = journey.stopRefs.associateWith { offline }
        assertEquals(listOf(offline), stopErrorMessages(journey, errors))
    }

    @Test
    fun `une partie des gares en echec - noms des gares, jamais l'identifiant PRIM`() {
        val errors = mapOf("S:Taverny" to offline, "S:Épinay" to offline, "S:Saint-Denis" to "Quota PRIM atteint")
        assertEquals(
            listOf("Taverny, Épinay : $offline", "Saint-Denis : Quota PRIM atteint"),
            stopErrorMessages(journey, errors),
        )
        assertEquals(listOf("Taverny : $offline"), stopErrorMessages(journey, mapOf("S:Taverny" to offline)))
    }

    private val firstRide = journey.options.single().segments.first() as Segment.Ride
    private val impossible = OptionPlan(
        journey.options.single(), emptyList(),
        listOf(PlanProblem.NoDeparture(firstRide, Instant.parse("2026-11-09T22:15:00Z"))),
    )

    @Test
    fun `option impossible sous un bandeau d'info trafic - raison masquee (doublon)`() {
        assertEquals(emptyList<String>(), shownProblems(impossible, hasAlertBanner = true))
        assertEquals(listOf("Aucun départ H à Taverny vers Épinay après 23:15."), shownProblems(impossible, hasAlertBanner = false))
    }

    @Test
    fun `gare de l'option en erreur - raison gardee meme sous un bandeau`() {
        val plan = impossible.copy(problems = listOf(PlanProblem.DataUnavailable(listOf("Taverny"))))
        assertEquals(listOf("Données indisponibles pour Taverny."), shownProblems(plan, hasAlertBanner = true))
    }

    @Test
    fun `aucune erreur - rien a afficher`() {
        assertEquals(emptyList<String>(), stopErrorMessages(journey, emptyMap()))
    }
}
