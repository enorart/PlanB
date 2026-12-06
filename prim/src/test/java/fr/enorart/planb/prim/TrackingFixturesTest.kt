package fr.enorart.planb.prim

import fr.enorart.planb.core.engine.RecentDepartures
import fr.enorart.planb.core.engine.RoutePlanner
import fr.enorart.planb.core.engine.TripPhase
import fr.enorart.planb.core.engine.TripTracker
import fr.enorart.planb.core.model.ArrivalSource
import fr.enorart.planb.core.model.Leg
import fr.enorart.planb.core.model.RouteOption
import fr.enorart.planb.core.model.Segment
import fr.enorart.planb.core.model.Visit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

/**
 * Suivi d'un vrai trajet (dimanche 15/11/2026) : H Taverny 16:31:58 UTC → Gare du Nord, train `…67c`.
 * Réponses enregistrées avant le départ (16:16) et pendant le trajet (16:34).
 */
class TrackingFixturesTest {

    private fun utc(s: String) = Instant.parse("2026-11-15T${s}Z")

    private fun snapshot(time: String, vararg stops: Pair<String, String>): Map<String, List<Visit>> =
        stops.associate { (ref, name) ->
            ref to StopMonitoringParser.parse(Fixtures.read("stop-monitoring_${name}_2026-11-15T${time}Z.json"), ref)
        }

    private val option = RouteOption(
        id = "test-h", name = "H",
        segments = listOf(
            Segment.Walk(Duration.ofMinutes(10), "Domicile → gare"),
            Segment.Ride(Lines.H, "H", Stops.TAVERNY, Stops.GARE_DU_NORD, "Taverny", "Gare du Nord", Duration.ofMinutes(31)),
        ),
    )

    private val planner = RoutePlanner()
    private val tracker = TripTracker(planner)

    private val before = snapshot("1616", Stops.TAVERNY to "taverny", Stops.GARE_DU_NORD to "gare-du-nord")
    private val during = snapshot("1634", Stops.TAVERNY to "taverny", Stops.GARE_DU_NORD to "gare-du-nord")

    @Test
    fun `constat - un train parti n'est plus liste a sa gare de montee, toujours a sa descente`() {
        val ref = "67c-4953-a8ff-2634b313dacd"
        assertTrue(before.getValue(Stops.TAVERNY).any { it.journeyRef!!.contains(ref) })
        assertTrue(during.getValue(Stops.TAVERNY).none { it.journeyRef!!.contains(ref) })
        val atGdn = during.getValue(Stops.GARE_DU_NORD).single { it.journeyRef!!.contains(ref) }
        assertEquals(utc("17:04:15"), atGdn.arrivalTime)
    }

    @Test
    fun `suivi - train pris a 16_31, arrivee en temps reel une minute plus tard que prevu`() {
        val itinerary = planner.plan(option, before, utc("16:16:00"), maxItineraries = 1).itineraries.single()
        val trip = tracker.start("aller", option, itinerary, utc("16:16:00"))
        assertTrue(trip.rides.single().journeyRef!!.endsWith("67c-4953-a8ff-2634b313dacd:LOC"))
        assertEquals(utc("17:03:18"), trip.plannedArrival)

        // 16:34 : seule la gare de descente sert encore.
        assertEquals(setOf(Stops.GARE_DU_NORD), tracker.remainingStopRefs(trip, utc("16:34:00")))
        val s = tracker.track(trip, during.filterKeys { it == Stops.GARE_DU_NORD }, utc("16:34:00"))
        assertEquals(TripPhase.ON_BOARD, s.phase)
        val ride = s.itinerary.legs[1] as Leg.RideLeg
        assertEquals(utc("16:31:58"), ride.departure)
        assertEquals(utc("17:04:15"), ride.arrival)
        assertEquals(ArrivalSource.REAL_TIME, ride.arrivalSource)
        assertEquals(Duration.ofSeconds(57), s.arrivalDelay)
        assertTrue(s.trip.changes.isEmpty())
        assertNull(s.problem)
    }

    @Test
    fun `rattrapage - conseil de 16_16 garde, suivi demarre a 16_34 deja a bord`() {
        val recent = RecentDepartures(tracker)
        val plan = planner.plan(option, before, utc("16:16:00"), maxItineraries = 1)
        val history = recent.record(emptyList(), "aller", listOf(plan), utc("16:16:00"))
        // 16:34 : le H est parti ; l'accueil ne le propose plus, l'historique si.
        val candidate = recent.candidates(history, "aller", option.id, utc("16:34:00")).single()
        assertEquals(utc("16:21:58"), candidate.leaveAt)
        val s = tracker.track(candidate.copy(startedAt = utc("16:34:00")), during.filterKeys { it == Stops.GARE_DU_NORD }, utc("16:34:00"))
        assertEquals(TripPhase.ON_BOARD, s.phase)
        assertEquals(utc("17:04:15"), s.itinerary.arrival)
        assertTrue(s.trip.changes.isEmpty())
    }

    private val later = snapshot("1657", Stops.GARE_DU_NORD to "gare-du-nord")
    private val arrived = snapshot("1706", Stops.GARE_DU_NORD to "gare-du-nord")

    @Test
    fun `constat - un train arrive n'est plus liste a sa gare de descente`() {
        val ref = "67c-4953-a8ff-2634b313dacd"
        assertEquals(utc("17:03:28"), later.getValue(Stops.GARE_DU_NORD).single { it.journeyRef!!.contains(ref) }.arrivalTime)
        assertTrue(arrived.getValue(Stops.GARE_DU_NORD).none { it.journeyRef!!.contains(ref) })
    }

    @Test
    fun `suivi jusqu'a l'arrivee - derniere arrivee connue gardee quand le train disparait`() {
        val itinerary = planner.plan(option, before, utc("16:16:00"), maxItineraries = 1).itineraries.single()
        var trip = tracker.start("aller", option, itinerary, utc("16:16:00"))
        trip = tracker.track(trip, during.filterKeys { it == Stops.GARE_DU_NORD }, utc("16:34:00")).trip
        // 16:57 : le retard s'est résorbé, arrivée annoncée à 17:03:28.
        trip = tracker.track(trip, later, utc("16:57:00")).trip
        assertEquals(utc("17:03:28"), trip.rides.single().arrival)

        // 17:06 : le train est arrivé et n'est plus listé ; l'arrivée connue est gardée, rien n'est remplacé.
        val s = tracker.track(trip, arrived, utc("17:06:00"))
        assertEquals(TripPhase.ARRIVED, s.phase)
        assertEquals(utc("17:03:28"), s.itinerary.arrival)
        assertTrue(s.trip.changes.isEmpty())
        assertNull(s.problem)
        assertTrue(tracker.remainingStopRefs(s.trip, utc("17:06:00")).isEmpty())
        // Fin du suivi à l'heure d'arrivée : terminé à 17:06, pas encore à 17:03 (arrivée 17:03:28).
        assertTrue(s.finished)
        assertTrue(!tracker.track(trip, later, utc("17:03:00")).finished)
    }
}
