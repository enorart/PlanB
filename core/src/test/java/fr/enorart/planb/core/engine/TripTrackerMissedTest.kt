package fr.enorart.planb.core.engine

import fr.enorart.planb.core.model.ChangeReason
import fr.enorart.planb.core.model.Leg
import fr.enorart.planb.core.model.PlanProblem
import fr.enorart.planb.core.model.RouteOption
import fr.enorart.planb.core.model.Segment
import fr.enorart.planb.core.model.TrackedTrip
import fr.enorart.planb.core.model.Visit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

/**
 * « J'ai raté ce train », en profondeur, sur un métro dont le temps réel ne couvre que les 10 prochaines minutes :
 * au-delà, les départs sont estimés par fréquence. Chaque test rejoue le suivi comme le contrôleur : à chaque minute,
 * seules les gares demandées par [TripTracker.remainingStopRefs] sont « interrogées », dans une fenêtre de 10 min.
 */
class TripTrackerMissedTest {

    private fun t(hhmm: String): Instant = Instant.parse("2026-11-09T$hhmm:00Z")

    private val planner = RoutePlanner()
    private val tracker = TripTracker(planner)

    private val home = "HOME"; private val a = "A"; private val b = "B"; private val c = "C"
    private val metro = "M13"; private val train = "H"

    /** Métro toutes les 3 min depuis 07:30 (08:00, 08:03, 08:06…), arrivée à B 6 min plus tard. */
    private val metroDepartures = (0 until 50).map { t("07:30").plus(Duration.ofMinutes(3L * it)) }

    private val walk = Segment.Walk(Duration.ofMinutes(5), "Maison → A")
    private val metroRide = Segment.Ride(
        metro, "M13", a, b, "A", "B", typicalRide = Duration.ofMinutes(6), fallbackHeadway = Duration.ofMinutes(4),
    )
    private val metroOnly = RouteOption("m", "M13", listOf(walk, metroRide))

    /** Temps réel du métro vu à [now] : seulement les départs (et arrivées) des 10 prochaines minutes. */
    private fun metroData(now: Instant, stops: Set<String>): Map<String, List<Visit>> {
        val window = now.plus(Duration.ofMinutes(10))
        val listed = metroDepartures.filter { it >= now && it <= window }
        val atA = listed.map { Visit(a, metro, ref(it), "Les Courtilles", it, it, null, null, false) }
        val atB = metroDepartures.map { it.plus(Duration.ofMinutes(6)) }.filter { it >= now && it <= window }
            .map { Visit(b, metro, ref(it.minus(Duration.ofMinutes(6))), "Les Courtilles", null, null, it, it, false) }
        return mapOf(a to atA, b to atB).filterKeys { it in stops }
    }

    private fun ref(departure: Instant) = "m-${departure.epochSecond}"

    /** Une minute de suivi, comme le contrôleur : gares encore utiles, données de ces gares, calcul. */
    private fun step(trip: TrackedTrip, now: Instant, data: (Instant, Set<String>) -> Map<String, List<Visit>> = ::metroData) =
        tracker.track(trip, data(now, tracker.remainingStopRefs(trip, now)), now)

    private fun start(option: RouteOption, now: Instant, data: (Instant, Set<String>) -> Map<String, List<Visit>> = ::metroData): TrackedTrip {
        val all = option.segments.filterIsInstance<Segment.Ride>().flatMap { listOf(it.boardStopRef, it.alightStopRef) }.toSet()
        val itinerary = planner.plan(option, data(now, all), now, maxItineraries = 1).itineraries.single()
        return tracker.start("aller", option, itinerary, now)
    }

    private fun Leg.RideLeg?.departure() = this?.departure

    @Test
    fun `metro - rate avant le depart, le metro suivant, et il ne revient jamais aux calculs suivants`() {
        var trip = start(metroOnly, t("08:00"))                     // partir 08:01, métro de 08:06
        assertEquals(t("08:06"), trip.rides.single().departure)
        trip = tracker.markMissed(trip, 1, t("08:04"))
        var s = step(trip, t("08:04"))
        assertEquals(t("08:09"), (s.itinerary.legs[1] as Leg.RideLeg).departure)
        assertEquals(1, s.trip.changes.size)
        // Les minutes passent : le métro raté (08:06) n'est jamais repris.
        for (minute in listOf("08:05", "08:06", "08:07", "08:08")) {
            s = step(s.trip, t(minute))
            assertEquals(minute, t("08:09"), (s.itinerary.legs[1] as Leg.RideLeg).departure)
            assertNull(minute, s.problem)
        }
        assertEquals(1, s.trip.changes.size)
    }

    @Test
    fun `metro - rate juste apres l'heure de depart, la gare de montee est toujours interrogee`() {
        var trip = start(metroOnly, t("08:00"))                     // métro de 08:06
        trip = tracker.markMissed(trip, 1, t("08:07"))              // signalé 1 min après son départ
        assertTrue(a in tracker.remainingStopRefs(trip, t("08:07")))
        val s = step(trip, t("08:07"))
        assertNull(s.problem)
        assertEquals(t("08:09"), (s.itinerary.legs[1] as Leg.RideLeg).departure)
    }

    @Test
    fun `metro - rate au bout du temps reel, depart estime apres le train rate, sans retour en arriere`() {
        // À 08:00 le temps réel va jusqu'à 08:10 (08:00, 08:03, 08:06, 08:09). On part plus tard : métro de 08:09.
        val late = RouteOption("m", "M13", listOf(Segment.Walk(Duration.ofMinutes(8), "Maison → A"), metroRide))
        var trip = start(late, t("08:00"))
        assertEquals(t("08:09"), trip.rides.single().departure)
        // Données figées à 08:00 (réseau lent) : au-delà de 08:10, plus rien en temps réel → départ estimé.
        val frozen = { _: Instant, stops: Set<String> -> metroData(t("08:00"), stops) }
        trip = tracker.markMissed(trip, 1, t("08:08"))
        var s = step(trip, t("08:08"), frozen)
        val replacement = (s.itinerary.legs[1] as Leg.RideLeg)
        assertTrue(replacement.departureEstimated)
        assertTrue(replacement.departure > t("08:09"))
        // Calculs suivants : jamais le métro raté de 08:09, toujours un départ après lui.
        for (minute in listOf("08:08", "08:09")) {
            s = step(s.trip, t(minute), frozen)
            val leg = s.itinerary.legs[1] as Leg.RideLeg
            assertTrue(minute, leg.departure > t("08:09"))
            assertNull(minute, s.problem)
        }
        // Le temps réel revient (08:12 visible) : le premier métro réel après le train raté.
        s = step(s.trip, t("08:09"))
        assertEquals(t("08:12"), (s.itinerary.legs[1] as Leg.RideLeg).departure)
    }

    @Test
    fun `metro - rater plusieurs fois de suite, chaque fois le suivant, un changement par appui`() {
        var trip = start(metroOnly, t("08:00"))                     // 08:06
        var s = step(tracker.markMissed(trip, 1, t("08:04")), t("08:04"))
        assertEquals(t("08:09"), s.itinerary.rideLegs.single().departure)
        s = step(tracker.markMissed(s.trip, 1, t("08:05")), t("08:05"))
        assertEquals(t("08:12"), s.itinerary.rideLegs.single().departure)
        s = step(tracker.markMissed(s.trip, 1, t("08:06")), t("08:06"))
        assertEquals(t("08:15"), s.itinerary.rideLegs.single().departure)
        assertEquals(listOf(t("08:09"), t("08:12"), t("08:15")), s.trip.changes.map { it.newDeparture })
        assertTrue(s.trip.changes.all { it.reason == ChangeReason.MISSED_BY_USER })
    }

    @Test
    fun `metro - rater un depart estime, le suivant part apres lui`() {
        // Aucun temps réel à la montée au-delà de 08:00 (données vides sauf A connu) : départ estimé dès le début.
        val noRealTime = { _: Instant, stops: Set<String> -> mapOf(a to emptyList<Visit>(), b to emptyList<Visit>()).filterKeys { it in stops } }
        var trip = start(metroOnly, t("08:00"), noRealTime)
        val estimated = trip.rides.single().departure
        trip = tracker.markMissed(trip, 1, estimated.minusSeconds(60))
        val s = step(trip, estimated.minusSeconds(60), noRealTime)
        val leg = s.itinerary.rideLegs.single()
        assertTrue(leg.departureEstimated)
        assertTrue(leg.departure > estimated)
        assertNull(s.problem)
    }

    @Test
    fun `correspondance H puis metro - metro rate pendant la correspondance, le suivant`() {
        val h = Segment.Ride(train, "H", home, a, "Maison", "A", typicalRide = Duration.ofMinutes(10))
        val withTransfer = RouteOption("hm", "H + M13", listOf(h, metroRide.copy(transferMargin = Duration.ofMinutes(2))))
        val data = { now: Instant, stops: Set<String> ->
            val hVisits = mapOf(
                home to listOf(Visit(home, train, "h1", "Paris", t("07:52"), t("07:52"), null, null, false)),
                a to listOf(Visit(a, train, "h1", "Paris", null, null, t("07:56"), t("07:56"), false)),
            )
            val m = metroData(now, stops)
            (hVisits.keys + m.keys).filter { it in stops }.associateWith { hVisits[it].orEmpty() + m[it].orEmpty() }
        }
        var trip = start(withTransfer, t("07:51"), data)            // H 07:52 → A 07:56, prêt 07:58, métro 08:00
        assertEquals(t("08:00"), trip.rides[1].departure)
        trip = tracker.markMissed(trip, 1, t("07:59"))
        val s = step(trip, t("07:59"), data)
        assertEquals(t("08:03"), s.itinerary.rideLegs[1].departure)
        assertNull(s.problem)
        assertNotNull(s.trip.changes.single().newDeparture)
    }

    @Test
    fun `aucun train apres le train rate - probleme signale, pas de boucle`() {
        val lastTrain = Segment.Ride(train, "H", a, b, "A", "B", typicalRide = Duration.ofMinutes(6))   // sans repli
        val option = RouteOption("h", "H", listOf(lastTrain))
        val data = { _: Instant, stops: Set<String> ->
            mapOf(
                a to listOf(Visit(a, train, "last", "Paris", t("08:10"), t("08:10"), null, null, false)),
                b to listOf(Visit(b, train, "last", "Paris", null, null, t("08:16"), t("08:16"), false)),
            ).filterKeys { it in stops }
        }
        var trip = start(option, t("08:00"), data)
        trip = tracker.markMissed(trip, 0, t("08:08"))
        var s = step(trip, t("08:08"), data)
        assertTrue(s.problem is PlanProblem.NoDeparture)
        assertNull(s.trip.changes.single().newDeparture)              // « raté → aucun autre train », noté une fois
        s = step(s.trip, t("08:09"), data)
        assertEquals(1, s.trip.changes.size)
    }
}
