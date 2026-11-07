package com.example.prim

import com.example.core.config.HardcodedJourneys
import com.example.core.engine.RoutePlanner
import com.example.core.model.ArrivalSource
import com.example.core.model.Leg
import com.example.core.model.PlanStatus
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

/** Bout en bout sur données réelles : Taverny → (H) → Gare du Nord → (RER D) → Stade de France. */
class AllerFixturesPlanTest {

    private fun utc(s: String) = Instant.parse("2026-11-07T${s}Z")

    @Test
    fun `itineraires calcules sur les vraies reponses PRIM`() {
        val plan = RoutePlanner().plan(
            HardcodedJourneys.ALLER_H_RER_D,
            Fixtures.allerSnapshot(),
            now = utc("15:06:00"),
        )

        assertEquals(PlanStatus.OK, plan.status)
        // (départ Taverny, arrivée Gare du Nord, départ RER D, arrivée Stade de France) en UTC.
        // Le H de 15:28 (vers Persan, sens inverse) doit être écarté.
        val expected = listOf(
            listOf("15:31:00", "16:02:10", "16:13:30", "16:18:00"),
            listOf("16:01:00", "16:32:00", "16:43:30", "16:48:00"),
            listOf("16:31:00", "17:02:20", "17:13:30", "17:18:00"),
        )
        assertEquals(expected.size, plan.itineraries.size)
        plan.itineraries.zip(expected).forEach { (it, exp) ->
            val (h, d) = it.legs.map { leg -> leg as Leg.RideLeg }
            assertEquals(exp.map(::utc), listOf(h.departure, h.arrival, d.departure, d.arrival))
            assertEquals(listOf(ArrivalSource.REAL_TIME, ArrivalSource.REAL_TIME), listOf(h.arrivalSource, d.arrivalSource))
            assertEquals(h.departure, it.leaveAt)
        }
    }
}
