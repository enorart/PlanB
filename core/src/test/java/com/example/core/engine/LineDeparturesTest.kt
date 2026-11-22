package com.example.core.engine

import com.example.core.model.ArrivalSource
import com.example.core.model.Leg
import com.example.core.model.NextDeparture
import com.example.core.model.RouteOption
import com.example.core.model.Segment
import com.example.core.model.Visit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

/** Règles partagées par le calcul ([RoutePlanner]) et le suivi ([TripTracker]). */
class LineDeparturesTest {

    private fun t(hhmm: String): Instant = Instant.parse("2026-11-09T$hhmm:00Z")

    private val ride = Segment.Ride("L1", "L1", "B", "C", "B", "C", typicalRide = Duration.ofMinutes(5))

    private fun visit(stop: String, ref: String, dep: String?, arr: String?) =
        Visit(stop, "L1", ref, null, dep?.let(::t), dep?.let(::t), arr?.let(::t), arr?.let(::t), false)

    /** t1 arrive à B à 08:30, en repart à 08:33 vers C (08:40) ; t2 part de B à 08:32 (C 08:38) ; t3 à 08:45 (C 08:50). */
    private val visits = mapOf(
        "B" to listOf(visit("B", "t1", "08:33", "08:30"), visit("B", "t2", "08:32", null), visit("B", "t3", "08:45", null)),
        "C" to listOf(visit("C", "t1", null, "08:40"), visit("C", "t2", null, "08:38"), visit("C", "t3", null, "08:50")),
    )

    private val departures = RoutePlanner().departures(ride, visits)

    /** Trajet précédent : à bord de t1, arrivé à B à 08:30. */
    private val previous = Leg.RideLeg(ride, "t1", null, t("08:00"), t("08:00"), t("08:30"),
        ArrivalSource.REAL_TIME)

    @Test
    fun `prochain trajet - changer si un autre train arrive plus tot, avec son plan B`() {
        val leg = departures.nextLeg(t("08:30"), Duration.ZERO, previous)!!
        assertEquals("t2", leg.journeyRef)                       // part en premier (08:32), arrive avant t1
        assertFalse(leg.staysOnBoard)
        assertEquals(NextDeparture(t("08:33"), estimated = false), leg.next)   // t1, si l'on rate t2
    }

    @Test
    fun `prochain trajet - rester a bord si le train continue et n'arrive pas plus tard`() {
        val leg = departures.nextLeg(t("08:34"), Duration.ZERO, previous)!!   // t2 déjà parti, t3 arrive après t1
        assertEquals("t1", leg.journeyRef)
        assertTrue(leg.staysOnBoard)
        assertNull(leg.next)                                     // rien à rater en restant dans le train
        // « J'ai raté ce train » : on ne reste pas à bord.
        assertEquals("t3", departures.nextLeg(t("08:34"), Duration.ZERO, previous, allowStay = false)!!.journeyRef)
    }

    @Test
    fun `prochain trajet - apres un train rate, jamais ce train ni un train parti avant`() {
        // t2 (08:32) raté : le suivant est t1 (départ de B 08:33), puis, t1 raté aussi, t3 (08:45) ; après t3, aucun.
        fun after(hhmm: String) = departures.nextLeg(t("08:30"), Duration.ZERO, previous, allowStay = false, after = t(hhmm))
        assertEquals("t1", after("08:32")!!.journeyRef)
        assertEquals("t3", after("08:33")!!.journeyRef)
        assertNull(after("08:45"))
    }

    @Test
    fun `prochain trajet - aucun train`() {
        assertNull(departures.nextLeg(t("09:00"), Duration.ZERO, previous = null))
    }

    @Test
    fun `quai du premier train - au depart, ou des que pret si le depart est estime`() {
        val leg = previous.copy(readyAt = t("07:55"))
        assertEquals(t("08:00"), leg.onPlatform)
        assertEquals(t("07:55"), leg.copy(departureEstimated = true).onPlatform)
    }

    @Test
    fun `marches avant le premier train - enchainees depuis l'heure de depart`() {
        val walks = listOf(Segment.Walk(Duration.ofMinutes(5), "a"), Segment.Walk(Duration.ofMinutes(3), "b"))
        val option = RouteOption("o", "o", walks + ride + Segment.Walk(Duration.ofMinutes(9), "fin"))
        assertEquals(2, option.firstRideIndex)
        assertEquals(walks, option.walksBeforeFirstRide)
        assertEquals(Duration.ofMinutes(8), option.walkBeforeFirstRide)
        assertEquals(listOf(t("07:50") to t("07:55"), t("07:55") to t("07:58")),
            walksFrom(t("07:50"), option.walksBeforeFirstRide).map { it.start to it.end })
        assertEquals(-1, RouteOption("m", "m", walks).firstRideIndex)
    }
}
