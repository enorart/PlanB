package com.example.prim

import com.example.core.config.HardcodedJourneys.Lines
import com.example.core.config.HardcodedJourneys.Stops
import com.example.core.engine.RoutePlanner
import com.example.core.model.ArrivalSource
import com.example.core.model.PlanStatus
import com.example.core.model.RouteOption
import com.example.core.model.Segment
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration
import java.time.Instant

/** Bout en bout sur données réelles : Taverny → (H) → Gare du Nord → (RER D) → Stade de France. */
class AllerFixturesPlanTest {

    private fun utc(s: String) = Instant.parse("2026-11-07T${s}Z")

    /**
     * Option de test figée : indépendante des réglages personnels de HardcodedJourneys
     * (durées de marche, marges), qui peuvent changer sans casser ce test.
     */
    private val option = RouteOption(
        id = "test-h-rerd",
        name = "H + RER D",
        segments = listOf(
            Segment.Walk(Duration.ofMinutes(10), "Domicile → gare"),
            Segment.Ride(Lines.H, "H", Stops.TAVERNY, Stops.GARE_DU_NORD, "Taverny", "Gare du Nord", Duration.ofMinutes(31)),
            Segment.Ride(
                Lines.RER_D, "RER D", Stops.GARE_DU_NORD, Stops.STADE_DE_FRANCE, "Gare du Nord", "Stade de France",
                typicalRide = Duration.ofMinutes(5), transferMargin = Duration.ofMinutes(5),
            ),
            Segment.Walk(Duration.ofMinutes(15), "Gare → travail"),
        ),
    )

    @Test
    fun `itineraires calcules sur les vraies reponses PRIM`() {
        val plan = RoutePlanner().plan(
            option,
            Fixtures.allerSnapshot(),
            now = utc("15:06:00"),
        )

        assertEquals(PlanStatus.OK, plan.status)
        // (départ Taverny, arrivée Gare du Nord, départ RER D, arrivée Stade de France) en UTC.
        // Le H de 15:28 (vers Persan, sens inverse) doit être écarté.
        // Marches : 10 min avant le H, 15 min après le RER D.
        val expected = listOf(
            listOf("15:31:00", "16:02:10", "16:13:30", "16:18:00"),
            listOf("16:01:00", "16:32:00", "16:43:30", "16:48:00"),
            listOf("16:31:00", "17:02:20", "17:13:30", "17:18:00"),
        )
        assertEquals(expected.size, plan.itineraries.size)
        plan.itineraries.zip(expected).forEach { (it, exp) ->
            val (h, d) = it.rideLegs
            assertEquals(exp.map(::utc), listOf(h.departure, h.arrival, d.departure, d.arrival))
            assertEquals(listOf(ArrivalSource.REAL_TIME, ArrivalSource.REAL_TIME), listOf(h.arrivalSource, d.arrivalSource))
            assertEquals(h.departure - Duration.ofMinutes(10), it.leaveAt)
            assertEquals(d.arrival + Duration.ofMinutes(15), it.arrival)
        }
    }

    @Test
    fun `decomposition des temps du prochain itineraire`() {
        val it = RoutePlanner().plan(
            option,
            Fixtures.allerSnapshot(),
            now = utc("15:06:00"),
            maxItineraries = 1,
        ).itineraries.single()

        // Partir 15:21, H 15:31 → 16:02:10, correspondance → prêt à 16:07:00 (arrondi),
        // attente → RER D 16:13:30 → 16:18:00, marche 15 min → 16:33:00.
        assertEquals(utc("15:21:00"), it.leaveAt)
        assertEquals(utc("16:33:00"), it.arrival)
        assertEquals(Duration.ofMinutes(25), it.walkTime)
        // H arrivé 16:02:10, arrondi 16:02 + 5 min → prêt à 16:07:00 : correspondance effective 4 min 50 s.
        assertEquals(Duration.ofSeconds(4 * 60 + 50), it.transferTime)
        assertEquals(Duration.ofSeconds(6 * 60 + 30), it.waitTime)
        assertEquals(Duration.ofSeconds(31 * 60 + 10 + 4 * 60 + 30), it.rideTime)
        assertEquals(it.duration, it.walkTime + it.transferTime + it.waitTime + it.rideTime)
    }
}
