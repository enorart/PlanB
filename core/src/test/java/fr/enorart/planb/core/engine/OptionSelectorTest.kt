package fr.enorart.planb.core.engine

import fr.enorart.planb.core.model.ArrivalSource
import fr.enorart.planb.core.model.Itinerary
import fr.enorart.planb.core.model.Leg
import fr.enorart.planb.core.model.OptionPlan
import fr.enorart.planb.core.model.PlanProblem
import fr.enorart.planb.core.model.RouteOption
import fr.enorart.planb.core.model.Segment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Duration
import java.time.Instant

class OptionSelectorTest {

    private fun t(hhmm: String): Instant = Instant.parse("2026-11-09T${hhmm}:00Z")
    private val now = t("07:00")

    private val ride = Segment.Ride("L", "L", "A", "B", "A", "B", Duration.ofMinutes(10))

    /** Plan d'une option avec un itinéraire [leave] → [arrive] comportant [rides] trajets. */
    private fun plan(id: String, leave: String, arrive: String, rides: Int = 1, estimated: Boolean = false): OptionPlan {
        val legs = (1..rides).map {
            Leg.RideLeg(
                ride, "j$it", null, t(leave), t(leave), t(arrive),
                if (estimated) ArrivalSource.ESTIMATED else ArrivalSource.REAL_TIME,
            )
        }
        val option = RouteOption(id, id, List(rides) { ride })
        return OptionPlan(option, listOf(Itinerary(t(leave), t(arrive), legs)), emptyList())
    }

    private fun impossible(id: String) = OptionPlan(RouteOption(id, id, listOf(ride)), emptyList(), listOf(PlanProblem.NoRide))

    @Test
    fun `arrivee la plus tot`() {
        val best = OptionSelector().best(listOf(plan("a", "07:10", "08:10"), plan("b", "07:20", "08:00")), now)
        assertEquals("b", best!!.plan.option.id)
    }

    @Test
    fun `egalite a 1 min pres - moins de correspondances`() {
        val best = OptionSelector().best(
            listOf(plan("a", "07:10", "08:00", rides = 3), plan("b", "07:10", "08:01", rides = 2)),
            now,
        )
        assertEquals("b", best!!.plan.option.id)
    }

    @Test
    fun `egalite - temps reel prefere a estime`() {
        val best = OptionSelector().best(
            listOf(plan("a", "07:10", "08:00", estimated = true), plan("b", "07:10", "08:00")),
            now,
        )
        assertEquals("b", best!!.plan.option.id)
    }

    @Test
    fun `ecart de plus d'une minute - pas d'egalite`() {
        val best = OptionSelector().best(
            listOf(plan("a", "07:10", "08:00", rides = 3), plan("b", "07:10", "08:02", rides = 1)),
            now,
        )
        assertEquals("a", best!!.plan.option.id)
    }

    @Test
    fun `critere duree la plus courte`() {
        val plans = listOf(plan("a", "07:10", "08:10"), plan("b", "07:40", "08:20")) // 60 min vs 40 min
        assertEquals("a", OptionSelector(SelectionCriterion.EARLIEST_ARRIVAL).best(plans, now)!!.plan.option.id)
        assertEquals("b", OptionSelector(SelectionCriterion.SHORTEST_DURATION).best(plans, now)!!.plan.option.id)
    }

    @Test
    fun `duree la plus courte - a duree egale, arrivee la plus tot`() {
        val plans = listOf(plan("a", "07:40", "08:40"), plan("b", "07:10", "08:10")) // 60 min chacun
        assertEquals("b", OptionSelector(SelectionCriterion.SHORTEST_DURATION).best(plans, now)!!.plan.option.id)
    }

    @Test
    fun `duree la plus courte - option qui part plus tard mais reduit l'attente en correspondance`() {
        // a : partir 07:10, 70 min (dont attente sur le quai) ; b : partir 07:30, 55 min.
        val plans = listOf(plan("a", "07:10", "08:20"), plan("b", "07:30", "08:25"))
        assertEquals("b", OptionSelector(SelectionCriterion.SHORTEST_DURATION).best(plans, now)!!.plan.option.id)
    }

    @Test
    fun `options impossibles ignorees et classees en dernier`() {
        val plans = listOf(impossible("x"), plan("a", "07:10", "08:10"), plan("b", "07:20", "08:00"))
        assertEquals("b", OptionSelector().best(plans, now)!!.plan.option.id)
        assertEquals(listOf("b", "a", "x"), OptionSelector().rank(plans, now).map { it.option.id })
    }

    @Test
    fun `aucune option possible`() {
        assertNull(OptionSelector().best(listOf(impossible("x")), now))
    }

    @Test
    fun `itineraire deja parti - ignore`() {
        val best = OptionSelector().best(listOf(plan("a", "06:50", "07:30"), plan("b", "07:10", "08:00")), now)
        assertEquals("b", best!!.plan.option.id)
    }
}
