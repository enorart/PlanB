package fr.enorart.planb.prim

import fr.enorart.planb.core.engine.RoutePlanner
import fr.enorart.planb.core.model.PlanStatus
import fr.enorart.planb.core.model.RouteOption
import fr.enorart.planb.core.model.Segment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

/**
 * Non-régression sur de vraies réponses du samedi 07/11/2026 à 23:02 (22:02 UTC).
 * Le dernier H de Taverny vers Paris est parti à 23:00:50 (vérifié dans le GTFS) : Taverny ne liste plus que
 * des trains vers Persan-Beaumont. Bug corrigé : celui de 00:18 était proposé vers Gare du Nord en « arrivée
 * estimée », car il dépassait l'horizon des arrivées connues à Gare du Nord.
 */
class NightDirectionPlanTest {

    private fun min(m: Long) = Duration.ofMinutes(m)
    private val now = Instant.parse("2026-11-07T22:02:00Z")

    private val snapshot = mapOf(
        Stops.TAVERNY to StopMonitoringParser.parse(Fixtures.read("stop-monitoring_taverny_2026-11-07T2202Z.json"), Stops.TAVERNY),
        Stops.GARE_DU_NORD to StopMonitoringParser.parse(Fixtures.read("stop-monitoring_gare-du-nord_2026-11-07T2202Z.json"), Stops.GARE_DU_NORD),
    )

    private val tavernyToParis = RouteOption(
        "a", "H",
        listOf(
            Segment.Walk(min(8), "Domicile → gare"),
            Segment.Ride(Lines.H, "H", Stops.TAVERNY, Stops.GARE_DU_NORD, "Taverny", "Gare du Nord", min(31)),
        ),
    )

    @Test
    fun `apres le dernier train vers Paris - aucun train propose`() {
        val visits = snapshot.getValue(Stops.TAVERNY)
        assertTrue(visits.isNotEmpty())
        assertTrue(visits.all { it.destinationName == "Persan - Beaumont" })

        val plan = RoutePlanner().plan(tavernyToParis, snapshot, now)
        assertEquals(PlanStatus.IMPOSSIBLE, plan.status)
        assertEquals(emptyList<Any>(), plan.itineraries)
    }

    @Test
    fun `sens Gare du Nord vers Taverny - seul le Persan passant par Taverny est propose`() {
        // GTFS du samedi : derniers Gare du Nord → Taverny à 22:56:40 puis 23:26:40 (heure de Paris).
        // Les Persan-Beaumont de 23:34, 00:04 et 00:49 passent par Montsoult, pas par Taverny.
        // Celui de 23:34 est couvert par l'horizon de Taverny et absent : la destination « Persan - Beaumont »
        // est réfutée, donc celui de 00:49 (au-delà de l'horizon) n'est plus supposé passer par Taverny.
        val retour = RouteOption(
            "r", "H",
            listOf(Segment.Ride(Lines.H, "H", Stops.GARE_DU_NORD, Stops.TAVERNY, "Gare du Nord", "Taverny", min(31))),
        )
        val plan = RoutePlanner().plan(retour, snapshot, now)
        assertEquals(PlanStatus.OK, plan.status)
        val legs = plan.itineraries.map { it.rideLegs.single() }
        assertEquals(listOf(Instant.parse("2026-11-07T22:26:40Z")), legs.map { it.departure })   // 23:26:40 à Paris
        assertEquals(Instant.parse("2026-11-07T22:57:40Z"), legs.single().arrival)              // temps réel Taverny
    }
}
