package com.example.core.engine

import com.example.core.model.ArrivalSource
import com.example.core.model.Leg
import com.example.core.model.PlanStatus
import com.example.core.model.RouteOption
import com.example.core.model.Segment
import com.example.core.model.Visit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class RoutePlannerTest {

    private val planner = RoutePlanner()

    private val A = "A"; private val B = "B"; private val C = "C"
    private val L1 = "L1"; private val L2 = "L2"

    private fun t(hhmm: String): Instant = Instant.parse("2026-11-09T${hhmm}:00Z")

    private val ride1 = Segment.Ride(L1, "L1", A, B, "A", "B", typicalRide = Duration.ofMinutes(30))
    private val ride2 = Segment.Ride(
        L2, "L2", B, C, "B", "C",
        typicalRide = Duration.ofMinutes(5),
        transferMargin = Duration.ofMinutes(5),
    )
    private val option = RouteOption("o", "L1 + L2", listOf(ride1, ride2))

    private fun dep(stop: String, line: String, ref: String, time: String, dest: String? = null, cancelled: Boolean = false) =
        Visit(stop, line, ref, dest, t(time), t(time), null, null, cancelled)

    private fun arr(stop: String, line: String, ref: String, time: String, cancelled: Boolean = false) =
        Visit(stop, line, ref, null, null, null, t(time), t(time), cancelled)

    private fun pass(stop: String, line: String, ref: String, time: String) =
        Visit(stop, line, ref, null, t(time), t(time), t(time), t(time), false)

    /** Jeu de données nominal : L1 à 08:00 / 08:30, L2 toutes les 10 min. */
    private fun nominal(): MutableMap<String, MutableList<Visit>> = mutableMapOf(
        A to mutableListOf(dep(A, L1, "t1", "08:00"), dep(A, L1, "t2", "08:30")),
        B to mutableListOf(
            arr(B, L1, "t1", "08:30"), arr(B, L1, "t2", "09:00"),
            dep(B, L2, "d1", "08:33"), dep(B, L2, "d2", "08:36"), dep(B, L2, "d3", "08:46"),
            dep(B, L2, "d4", "09:06"),
        ),
        C to mutableListOf(arr(C, L2, "d1", "08:38"), arr(C, L2, "d2", "08:41"), arr(C, L2, "d3", "08:51"), arr(C, L2, "d4", "09:11")),
    )

    @Test
    fun `cas nominal - enchaine les deux trains avec la marge de correspondance`() {
        val plan = planner.plan(option, nominal(), now = t("07:50"))

        assertEquals(PlanStatus.OK, plan.status)
        assertEquals(2, plan.itineraries.size)
        val first = plan.itineraries[0]
        assertEquals(t("08:00"), first.leaveAt)
        // Arrivée B 08:30 + 5 min de marge = 08:35 → d1 (08:33) raté, d2 (08:36) pris.
        val second = first.legs[1] as Leg.RideLeg
        assertEquals("d2", second.journeyRef)
        assertEquals(t("08:41"), first.arrival)
        assertEquals(Duration.ofMinutes(41), first.duration)
        assertEquals(t("09:11"), plan.itineraries[1].arrival)
    }

    @Test
    fun `ignore les departs deja passes`() {
        val plan = planner.plan(option, nominal(), now = t("08:10"))
        assertEquals(t("08:30"), plan.itineraries.first().leaveAt)
    }

    @Test
    fun `train annule au depart - on prend le suivant`() {
        val data = nominal()
        data[A] = mutableListOf(dep(A, L1, "t1", "08:00", cancelled = true), dep(A, L1, "t2", "08:30"))
        val plan = planner.plan(option, data, now = t("07:50"))
        assertEquals(t("08:30"), plan.itineraries.first().leaveAt)
    }

    @Test
    fun `correspondance annulee - on prend la suivante`() {
        val data = nominal()
        data[B]!!.replaceAll { if (it.journeyRef == "d2") it.copy(cancelled = true) else it }
        val plan = planner.plan(option, data, now = t("07:50"))
        assertEquals("d3", (plan.itineraries.first().legs[1] as Leg.RideLeg).journeyRef)
    }

    @Test
    fun `train en sens inverse - ignore car il part de la descente avant la montee`() {
        val data = nominal()
        // "r1" passe en A à 07:55 mais était en B à 07:25 : sens inverse.
        data[A]!!.add(pass(A, L1, "r1", "07:55"))
        data[B]!!.add(pass(B, L1, "r1", "07:25"))
        val plan = planner.plan(option, data, now = t("07:50"))
        assertEquals(t("08:00"), plan.itineraries.first().leaveAt)
    }

    @Test
    fun `train ne desservant pas la descente alors que l'horizon le couvre - ignore`() {
        val data = nominal()
        data[A]!!.add(dep(A, L1, "x1", "07:52")) // absent de B, alors que B a des données jusqu'à 09:06
        val plan = planner.plan(option, data, now = t("07:50"))
        assertEquals(t("08:00"), plan.itineraries.first().leaveAt)
    }

    @Test
    fun `train au-dela de l'horizon de la descente - arrivee estimee`() {
        val data = nominal()
        data[A]!!.add(dep(A, L1, "t3", "09:00")) // B n'a des données L1 que jusqu'à 09:00
        data[B]!!.add(dep(B, L2, "d5", "09:40"))
        data[C]!!.add(arr(C, L2, "d5", "09:45"))
        val plan = planner.plan(option, data, now = t("08:40"))
        val leg = plan.itineraries.first().legs.first() as Leg.RideLeg
        assertEquals(ArrivalSource.ESTIMATED, leg.arrivalSource)
        assertEquals(t("09:30"), leg.arrival) // 09:00 + typicalRide 30 min
        assertEquals(t("09:45"), plan.itineraries.first().arrival)
        assertEquals(PlanStatus.DEGRADED, plan.status)
    }

    @Test
    fun `correspondance introuvable - impossible avec message`() {
        val data = nominal()
        data[B]!!.removeAll { it.lineRef == L2 }
        val plan = planner.plan(option, data, now = t("07:50"))
        assertEquals(PlanStatus.IMPOSSIBLE, plan.status)
        assertTrue(plan.problems.first().contains("aucune correspondance L2 à B"))
    }

    @Test
    fun `repli typicalRide - statut degrade`() {
        val data = nominal()
        data[B]!!.removeAll { it.lineRef == L1 } // plus aucune donnée L1 à la descente
        val withFilter = option.copy(segments = listOf(ride1.copy(directionFilter = "Paris"), ride2))
        data[A] = mutableListOf(dep(A, L1, "t1", "08:00", dest = "Paris Gare du Nord"))
        val plan = planner.plan(withFilter, data, now = t("07:50"))
        assertEquals(PlanStatus.DEGRADED, plan.status)
        assertEquals(t("08:41"), plan.itineraries.first().arrival) // 08:00 + 30 = 08:30, +5 → d2
    }

    @Test
    fun `sans donnees a la descente ni filtre de direction - impossible`() {
        val data = nominal()
        data.remove(B)
        val plan = planner.plan(option, data, now = t("07:50"))
        assertEquals(PlanStatus.IMPOSSIBLE, plan.status)
        assertTrue(plan.problems.isNotEmpty())
    }

    @Test
    fun `aucune donnee - impossible avec message`() {
        val plan = planner.plan(option, emptyMap(), now = t("07:50"))
        assertEquals(PlanStatus.IMPOSSIBLE, plan.status)
        assertTrue(plan.problems.single().startsWith("Aucun départ L1"))
    }

    @Test
    fun `doublons de l'API - un seul itineraire par train`() {
        val data = nominal()
        data[A]!!.add(dep(A, L1, "t1", "08:00"))
        val plan = planner.plan(option, data, now = t("07:50"))
        assertEquals(listOf(t("08:00"), t("08:30")), plan.itineraries.map { it.leaveAt })
    }

    @Test
    fun `marche avant le premier train - heure de depart avancee`() {
        val walk = Segment.Walk(Duration.ofMinutes(10), "Domicile → A")
        val withWalk = option.copy(segments = listOf(walk) + option.segments)
        // now 07:55 + 10 min de marche = 08:05 : le train de 08:00 n'est plus attrapable.
        val plan = planner.plan(withWalk, nominal(), now = t("07:55"))
        assertEquals(t("08:20"), plan.itineraries.first().leaveAt)
    }
}
