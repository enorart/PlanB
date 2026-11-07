package com.example.prim

import com.example.core.config.HardcodedJourneys.Lines
import com.example.core.config.HardcodedJourneys.Stops
import com.example.core.engine.OptionSelector
import com.example.core.engine.RoutePlanner
import com.example.core.model.ArrivalSource
import com.example.core.model.PlanStatus
import com.example.core.model.RouteOption
import com.example.core.model.Segment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

/**
 * Bout en bout sur un instantané réel des 7 arrêts (07/11/2026 16:42 UTC, samedi) :
 * option A (H + RER D) contre option B (H + RER C + M14), puis choix de la meilleure.
 * Options figées ici, indépendantes des réglages personnels de HardcodedJourneys.
 */
class AllerTwoOptionsPlanTest {

    private fun utc(s: String) = Instant.parse("2026-11-07T${s}Z")
    private fun min(m: Long) = Duration.ofMinutes(m)
    private val now = utc("16:42:00")

    private val optionA = RouteOption(
        "a", "H + RER D",
        listOf(
            Segment.Walk(min(8), "Domicile → gare"),
            Segment.Ride(Lines.H, "H", Stops.TAVERNY, Stops.GARE_DU_NORD, "Taverny", "Gare du Nord", min(31)),
            Segment.Ride(
                Lines.RER_D, "RER D", Stops.GARE_DU_NORD, Stops.STADE_DE_FRANCE, "Gare du Nord", "Stade de France",
                typicalRide = min(5), transferMargin = min(4),
            ),
            Segment.Walk(min(15), "Gare → travail"),
        ),
    )

    private val optionB = RouteOption(
        "b", "H + RER C + M14",
        listOf(
            Segment.Walk(min(8), "Domicile → gare"),
            Segment.Ride(Lines.H, "H", Stops.TAVERNY, Stops.ERMONT_EAUBONNE, "Taverny", "Ermont-Eaubonne", min(11)),
            Segment.Ride(
                Lines.RER_C, "RER C", Stops.ERMONT_EAUBONNE, Stops.SAINT_OUEN_RER, "Ermont-Eaubonne", "Saint-Ouen",
                typicalRide = min(15), transferMargin = min(4),
            ),
            Segment.Ride(
                Lines.M14, "M14", Stops.SAINT_OUEN_M14, Stops.SAINT_DENIS_PLEYEL_M14, "Saint-Ouen", "Saint-Denis Pleyel",
                typicalRide = min(4), transferMargin = min(5),
                directionFilter = "Pleyel", fallbackHeadway = min(4),
            ),
            Segment.Walk(min(5), "Pleyel → travail"),
        ),
    )

    private val planner = RoutePlanner()
    private val snapshot = Fixtures.snapshot1642()

    @Test
    fun `option A - H puis RER D en temps reel`() {
        val plan = planner.plan(optionA, snapshot, now, maxItineraries = 1)
        assertEquals(PlanStatus.OK, plan.status)
        val it = plan.itineraries.single()
        val (h, d) = it.rideLegs
        assertEquals(listOf(utc("17:01:00"), utc("17:32:00")), listOf(h.departure, h.arrival))
        assertEquals(listOf(utc("17:43:30"), utc("17:48:00")), listOf(d.departure, d.arrival))
        assertEquals(utc("16:53:00"), it.leaveAt)
        assertEquals(utc("18:03:00"), it.arrival)
    }

    @Test
    fun `option B - H, RER C en temps reel, M14 estime par la frequence`() {
        val plan = planner.plan(optionB, snapshot, now, maxItineraries = 1)
        assertEquals(PlanStatus.DEGRADED, plan.status)
        val it = plan.itineraries.single()
        val (h, c, m) = it.rideLegs

        // H vers Paris 17:01 → Ermont 17:11:50 (le Valmondois de 16:58, sens inverse, est écarté).
        assertEquals(listOf(utc("17:01:00"), utc("17:11:50")), listOf(h.departure, h.arrival))
        // Prêt à 17:15 (17:11 + 4) → RER C vers Invalides 17:20:10 → Saint-Ouen 17:35.
        // (Le RER C vers Montigny 17:25:40 est en sens inverse.)
        assertEquals(listOf(utc("17:20:10"), utc("17:35:00")), listOf(c.departure, c.arrival))
        assertEquals(ArrivalSource.REAL_TIME, c.arrivalSource)
        // Prêt à 17:40 ; le temps réel M14 s'arrête à ~16:51. Départs connus vers Pleyel :
        // 16:43:50, 16:45:41, 16:49:20, 16:50:49 → pire écart ≈ 3 min 39 s → départ ≈ 17:43:39.
        assertTrue(m.departureEstimated)
        val headway = m.estimatedHeadway!!
        assertTrue(headway > Duration.ofSeconds(3 * 60 + 35) && headway < Duration.ofSeconds(3 * 60 + 45))
        assertEquals(utc("17:40:00") + headway, m.departure)
        assertEquals(m.departure + min(4), m.arrival)
        assertEquals(m.arrival + min(5), it.arrival)
        assertEquals(it.duration, it.walkTime + it.transferTime + it.waitTime + it.rideTime)
    }

    @Test
    fun `recommandation - option B arrive 10 min plus tot`() {
        val plans = listOf(optionA, optionB).map { planner.plan(it, snapshot, now, maxItineraries = 1) }
        val best = OptionSelector().best(plans, now)!!
        assertEquals("b", best.plan.option.id)
        assertEquals(utc("16:53:00"), best.itinerary.leaveAt)
        assertEquals(listOf("b", "a"), OptionSelector().rank(plans, now).map { it.option.id })
    }
}
