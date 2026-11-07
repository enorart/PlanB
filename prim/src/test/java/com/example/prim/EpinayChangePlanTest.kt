package com.example.prim

import com.example.core.config.HardcodedJourneys.Lines
import com.example.core.config.HardcodedJourneys.Stops
import com.example.core.engine.RoutePlanner
import com.example.core.model.PlanStatus
import com.example.core.model.RouteOption
import com.example.core.model.Segment
import com.example.core.model.Visit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

/**
 * Option « H + H (changement à Épinay) » sur des données réelles du samedi 07/11/2026 17:15 UTC.
 *
 * Le samedi, le H de Taverny s'arrête à Saint-Denis : on reste à bord.
 * En semaine aux heures de pointe, il ne s'y arrête pas (horaires GTFS du lundi 09/11/2026 : missions
 * AREP / AREV sans arrêt à Saint-Denis) : il n'apparaît donc pas dans les données de Saint-Denis.
 * On le simule en retirant ce train des données de Saint-Denis.
 */
class EpinayChangePlanTest {

    private fun utc(s: String) = Instant.parse("2026-11-07T${s}Z")
    private fun min(m: Long) = Duration.ofMinutes(m)
    private val now = utc("17:15:00")

    private val option = RouteOption(
        "c", "H + H (Épinay)",
        listOf(
            Segment.Walk(min(8), "Domicile → gare"),
            Segment.Ride(Lines.H, "H", Stops.TAVERNY, Stops.EPINAY_VILLETANEUSE, "Taverny", "Épinay-Villetaneuse", min(20)),
            Segment.Ride(
                Lines.H, "H", Stops.EPINAY_VILLETANEUSE, Stops.SAINT_DENIS, "Épinay-Villetaneuse", "Saint-Denis",
                typicalRide = min(3), transferMargin = min(3),
            ),
            Segment.Walk(min(20), "Saint-Denis → travail"),
        ),
    )

    private fun snapshot(): MutableMap<String, List<Visit>> = listOf(
        Stops.TAVERNY to "taverny",
        Stops.EPINAY_VILLETANEUSE to "epinay",
        Stops.SAINT_DENIS to "saint-denis",
    ).associate { (ref, name) ->
        ref to StopMonitoringParser.parse(Fixtures.read("stop-monitoring_${name}_2026-11-07T1715Z.json"), ref)
    }.toMutableMap()

    @Test
    fun `samedi - le H de Taverny s'arrete a Saint-Denis, on reste a bord`() {
        val plan = RoutePlanner().plan(option, snapshot(), now, maxItineraries = 1)
        assertEquals(PlanStatus.OK, plan.status)
        val it = plan.itineraries.single()
        val (first, second) = it.rideLegs

        assertEquals(listOf(utc("17:40:00"), utc("18:02:00")), listOf(first.departure, first.arrival))
        assertEquals("2", first.platform)
        assertTrue(second.staysOnBoard)
        assertEquals(first.journeyRef, second.journeyRef)
        assertEquals(Duration.ZERO, second.transfer)
        assertEquals(listOf(utc("18:02:50"), utc("18:05:30")), listOf(second.departure, second.arrival))
        assertEquals(0, it.changeCount)
        assertEquals(utc("18:25:30"), it.arrival)
        assertEquals(it.duration, it.walkTime + it.transferTime + it.waitTime + it.rideTime)
    }

    @Test
    fun `semaine simulee - le H de Taverny ne s'arrete pas a Saint-Denis, on change a Epinay`() {
        val data = snapshot()
        val tavernyTrains = data.getValue(Stops.TAVERNY).mapNotNull { it.journeyRef }.toSet()
        // Les trains venant de Taverny « ne s'arrêtent plus » à Saint-Denis.
        data[Stops.SAINT_DENIS] = data.getValue(Stops.SAINT_DENIS).filter { it.journeyRef !in tavernyTrains }

        val plan = RoutePlanner().plan(option, data, now, maxItineraries = 1)
        assertEquals(PlanStatus.OK, plan.status)
        val it = plan.itineraries.single()
        val (first, second) = it.rideLegs

        assertEquals(utc("18:02:00"), first.arrival)
        assertFalse(second.staysOnBoard)
        assertTrue(second.journeyRef != first.journeyRef)
        // Arrivée Épinay 18:02 + 3 min → prêt 18:05 → H de 18:07:10 (mission APOR, voie 2) → Saint-Denis 18:10.
        assertEquals(listOf(utc("18:07:10"), utc("18:10:00")), listOf(second.departure, second.arrival))
        assertEquals(1, it.changeCount)
        assertEquals(utc("18:30:00"), it.arrival)
    }
}
