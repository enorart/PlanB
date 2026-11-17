package com.example.planb.home

import com.example.core.model.Journey
import com.example.core.model.OptionPlan
import com.example.core.model.RouteOption
import com.example.core.model.Segment
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration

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

    private val impossible = OptionPlan(journey.options.single(), emptyList(), listOf("Aucun départ H trouvé à Taverny vers Épinay après 23:15."))

    @Test
    fun `option impossible sous un bandeau d'info trafic - raison masquee (doublon)`() {
        assertEquals(emptyList<String>(), shownProblems(impossible, hasAlertBanner = true, errors = emptyMap()))
        assertEquals(impossible.problems, shownProblems(impossible, hasAlertBanner = false, errors = emptyMap()))
    }

    @Test
    fun `gare de l'option en erreur - raison gardee meme sous un bandeau`() {
        val plan = impossible.copy(problems = listOf("Données indisponibles pour Taverny."))
        assertEquals(plan.problems, shownProblems(plan, hasAlertBanner = true, errors = mapOf("S:Taverny" to offline)))
    }

    @Test
    fun `aucune erreur - rien a afficher`() {
        assertEquals(emptyList<String>(), stopErrorMessages(journey, emptyMap()))
    }
}
