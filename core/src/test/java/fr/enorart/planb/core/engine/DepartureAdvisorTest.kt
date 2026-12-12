package fr.enorart.planb.core.engine

import fr.enorart.planb.core.model.Journey
import fr.enorart.planb.core.model.RouteOption
import fr.enorart.planb.core.model.Segment
import fr.enorart.planb.core.model.Visit
import fr.enorart.planb.core.source.DisruptionsSnapshot
import fr.enorart.planb.core.source.LatestData
import fr.enorart.planb.core.source.PassagesSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import java.time.Duration
import java.time.Instant

class DepartureAdvisorTest {

    private fun t(hhmm: String): Instant = Instant.parse("2026-11-09T$hhmm:00Z")

    private fun ride(line: String, from: String, to: String) =
        Segment.Ride(line, line, from, to, from, to, typicalRide = Duration.ofMinutes(20))

    private val fast = RouteOption("fast", "L1", listOf(ride("L1", "A", "B")))
    private val slow = RouteOption("slow", "L2", listOf(ride("L2", "A", "B")))
    private val journey = Journey("aller", "Aller", listOf(slow, fast))

    private fun visit(stop: String, line: String, ref: String, dep: String?, arr: String?) =
        Visit(stop, line, ref, null, dep?.let(::t), dep?.let(::t), arr?.let(::t), arr?.let(::t), false)

    private val passages = PassagesSnapshot(
        visitsByStop = mapOf(
            "A" to listOf(visit("A", "L1", "f", "08:10", null), visit("A", "L2", "s", "08:05", null)),
            "B" to listOf(visit("B", "L1", "f", null, "08:25"), visit("B", "L2", "s", null, "08:45")),
        ),
        errors = emptyMap(),
        fetchedAt = t("08:00"),
    )

    private val advisor = DepartureAdvisor(RoutePlanner(), OptionSelector(SelectionCriterion.SHORTEST_DURATION), AlertFilter())

    @Test
    fun `options classees, meilleure option, info trafic vide sans donnees`() {
        val advice = advisor.advise(journey, passages, disruptions = null, now = t("08:00"))
        assertEquals(listOf("fast", "slow"), advice.plans.map { it.option.id })
        assertEquals("fast", advice.recommendation!!.plan.option.id)
        assertEquals(t("08:10"), advice.recommendation!!.itinerary.leaveAt)
        assertEquals(1, advice.plans.first().itineraries.size)   // seul le prochain départ
        assertEquals(JourneyAlerts(), advice.alerts)
    }

    @Test
    fun `dernieres donnees - reutilisees si recentes et completes, jamais remplacees par plus ancien`() {
        val latest = LatestData()
        assertNull(latest.passagesFor(journey, t("08:00"), Duration.ofSeconds(60)))
        val traffic = DisruptionsSnapshot(mapOf("L1" to emptyList(), "L2" to emptyList()), emptyMap(), t("08:00"))
        latest.update(passages, traffic)
        assertSame(passages, latest.passagesFor(journey, t("08:00").plusSeconds(59), Duration.ofSeconds(60)))
        assertNull(latest.passagesFor(journey, t("08:02"), Duration.ofSeconds(60)))
        assertSame(traffic, latest.disruptionsFor(journey, t("08:00"), Duration.ofSeconds(60)))
        latest.update(passages.copy(fetchedAt = t("07:50")), null)
        assertSame(passages, latest.passages)      // plus ancien : ignoré
        assertSame(traffic, latest.disruptions)    // info trafic absente : la précédente reste
    }
}
