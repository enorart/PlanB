package com.example.prim

import com.example.core.config.HardcodedJourneys.Lines
import com.example.core.config.HardcodedJourneys.Stops
import com.example.core.engine.OptionSelector
import com.example.core.engine.RoutePlanner
import com.example.core.engine.SelectionCriterion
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
 * Retour sur un instantané réel des 9 gares (samedi 07/11/2026, 17:47 UTC).
 * Départs de gares différentes, arrivée commune à Taverny : chaque option a son propre « Partir à ».
 * Ce soir-là, les 3 options convergent vers le même H à Taverny (18:57:30) ; la dominance fait partir
 * chaque option le plus tard possible pour l'attraper.
 * Options figées ici, indépendantes des réglages personnels de HardcodedJourneys.
 */
class RetourPlanTest {

    private fun utc(s: String) = Instant.parse("2026-11-07T${s}Z")
    private fun min(m: Long) = Duration.ofMinutes(m)
    private val now = utc("17:47:00")
    private val snapshot = Fixtures.snapshot1747()
    private val planner = RoutePlanner()

    private val rerDH = RouteOption(
        "rd", "RER D + H",
        listOf(
            Segment.Walk(min(15), "Travail → Stade de France"),
            Segment.Ride(Lines.RER_D, "RER D", Stops.STADE_DE_FRANCE, Stops.GARE_DU_NORD, "Stade de France", "Gare du Nord", min(5)),
            Segment.Ride(
                Lines.H, "H", Stops.GARE_DU_NORD, Stops.TAVERNY, "Gare du Nord", "Taverny",
                typicalRide = min(31), transferMargin = min(4),
            ),
            Segment.Walk(min(8), "Taverny → Domicile"),
        ),
    )

    private val m14RerCH = RouteOption(
        "m14", "M14 + RER C + H",
        listOf(
            Segment.Walk(min(5), "Travail → Pleyel"),
            Segment.Ride(
                Lines.M14, "M14", Stops.SAINT_DENIS_PLEYEL_M14, Stops.SAINT_OUEN_M14, "Pleyel", "Saint-Ouen",
                typicalRide = min(4), fallbackHeadway = min(4),
            ),
            Segment.Ride(
                Lines.RER_C, "RER C", Stops.SAINT_OUEN_RER, Stops.ERMONT_EAUBONNE, "Saint-Ouen", "Ermont-Eaubonne",
                typicalRide = min(15), transferMargin = min(4),
            ),
            Segment.Ride(
                Lines.H, "H", Stops.ERMONT_EAUBONNE, Stops.TAVERNY, "Ermont-Eaubonne", "Taverny",
                typicalRide = min(11), transferMargin = min(2),
            ),
            Segment.Walk(min(8), "Taverny → Domicile"),
        ),
    )

    private val hH = RouteOption(
        "hh", "H + H",
        listOf(
            Segment.Walk(min(20), "Travail → Saint-Denis"),
            Segment.Ride(Lines.H, "H", Stops.SAINT_DENIS, Stops.EPINAY_VILLETANEUSE, "Saint-Denis", "Épinay", min(3)),
            Segment.Ride(
                Lines.H, "H", Stops.EPINAY_VILLETANEUSE, Stops.TAVERNY, "Épinay", "Taverny",
                typicalRide = min(20), transferMargin = min(2),
            ),
            Segment.Walk(min(8), "Taverny → Domicile"),
        ),
    )

    private val tavernyH = utc("18:57:30") // le H commun aux 3 options

    @Test
    fun `RER D puis H - RER D vers le sud, H au depart de Gare du Nord`() {
        val plan = planner.plan(rerDH, snapshot, now, maxItineraries = 1)
        assertEquals(PlanStatus.OK, plan.status)
        val it = plan.itineraries.single()
        val (d, h) = it.rideLegs
        assertEquals(listOf(utc("18:15:00"), utc("18:20:20")), listOf(d.departure, d.arrival))
        assertEquals("Corbeil-Essonnes", d.destinationName)
        assertEquals(listOf(utc("18:26:20"), tavernyH), listOf(h.departure, h.arrival))
        assertEquals(utc("18:00:00"), it.leaveAt)
        assertEquals(tavernyH + min(8), it.arrival)
    }

    @Test
    fun `M14 puis RER C puis H - on part plus tard au lieu d'attendre 19 min a Ermont`() {
        val plan = planner.plan(m14RerCH, snapshot, now, maxItineraries = 1)
        assertEquals(PlanStatus.DEGRADED, plan.status) // M14 au-delà des ~10 min de temps réel
        val it = plan.itineraries.single()
        val (m, c, h) = it.rideLegs
        assertTrue(m.departureEstimated)
        // Il faut être sur le quai à readyAt ; on part 5 min avant.
        assertEquals(m.readyAt - min(5), it.leaveAt)
        assertTrue(it.leaveAt > utc("18:05:00"))
        assertEquals(listOf(utc("18:24:20"), utc("18:39:40")), listOf(c.departure, c.arrival))
        assertEquals(ArrivalSource.REAL_TIME, c.arrivalSource)
        assertEquals(listOf(utc("18:46:00"), tavernyH), listOf(h.departure, h.arrival))
        assertEquals(min(5), h.wait) // au lieu de 19 min avec le premier métro possible
        assertEquals(it.duration, it.walkTime + it.transferTime + it.waitTime + it.rideTime)
    }

    @Test
    fun `H puis H - le train de Saint-Denis continue jusqu'a Taverny, on reste a bord`() {
        val plan = planner.plan(hH, snapshot, now, maxItineraries = 1)
        val it = plan.itineraries.single()
        val (first, second) = it.rideLegs
        assertEquals(listOf(utc("18:32:20"), utc("18:35:10")), listOf(first.departure, first.arrival))
        assertTrue(second.staysOnBoard)
        assertEquals(tavernyH, second.arrival)
        assertEquals(utc("18:12:20"), it.leaveAt)
        assertEquals(0, it.changeCount)
    }

    @Test
    fun `recommandation - chaque option a son propre depart, la plus courte gagne`() {
        val plans = listOf(rerDH, m14RerCH, hH).map { planner.plan(it, snapshot, now, maxItineraries = 1) }
        val leaves = plans.map { it.itineraries.single().leaveAt }
        assertEquals(3, leaves.toSet().size) // trois « Partir à » différents
        val best = OptionSelector(SelectionCriterion.SHORTEST_DURATION).best(plans, now)!!
        assertEquals("hh", best.plan.option.id) // 53 min, contre ~57 min (M14) et 1 h 05 (RER D)
    }
}
