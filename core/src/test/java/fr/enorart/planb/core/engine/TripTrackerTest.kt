package fr.enorart.planb.core.engine

import fr.enorart.planb.core.model.ChangeReason
import fr.enorart.planb.core.model.EarlierTrain
import fr.enorart.planb.core.model.Leg
import fr.enorart.planb.core.model.PlanProblem
import fr.enorart.planb.core.model.RideChoice
import fr.enorart.planb.core.model.RouteOption
import fr.enorart.planb.core.model.Segment
import fr.enorart.planb.core.model.TrackedTrip
import fr.enorart.planb.core.model.Visit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class TripTrackerTest {

    private val planner = RoutePlanner()
    private val tracker = TripTracker(planner)

    private val A = "A"; private val B = "B"; private val C = "C"
    private val L1 = "L1"; private val L2 = "L2"

    private fun t(hhmm: String): Instant = Instant.parse("2026-11-09T${hhmm}Z".let { if (hhmm.length == 5) it.replace("Z", ":00Z") else it })

    private val walk = Segment.Walk(Duration.ofMinutes(10), "Maison → A")
    private val ride1 = Segment.Ride(L1, "L1", A, B, "A", "B", typicalRide = Duration.ofMinutes(30))
    private val ride2 = Segment.Ride(
        L2, "L2", B, C, "B", "C",
        typicalRide = Duration.ofMinutes(5),
        transferMargin = Duration.ofMinutes(5),
    )
    private val option = RouteOption("o", "L1 + L2", listOf(walk, ride1, ride2))

    private fun dep(stop: String, line: String, ref: String, time: String, cancelled: Boolean = false) =
        Visit(stop, line, ref, null, t(time), t(time), null, null, cancelled)

    private fun arr(stop: String, line: String, ref: String, time: String, cancelled: Boolean = false) =
        Visit(stop, line, ref, null, null, null, t(time), t(time), cancelled)

    /** L1 à 08:00 / 08:30 (arrivée B 08:30 / 09:00), L2 à 08:33, 08:36, 08:46, 09:06. */
    private fun data(
        a: List<Visit> = listOf(dep(A, L1, "t1", "08:00"), dep(A, L1, "t2", "08:30")),
        l1AtB: List<Visit> = listOf(arr(B, L1, "t1", "08:30"), arr(B, L1, "t2", "09:00")),
        l2AtB: List<Visit> = listOf(dep(B, L2, "d1", "08:33"), dep(B, L2, "d2", "08:36"), dep(B, L2, "d3", "08:46"), dep(B, L2, "d4", "09:06")),
        c: List<Visit> = listOf(arr(C, L2, "d1", "08:38"), arr(C, L2, "d2", "08:41"), arr(C, L2, "d3", "08:51"), arr(C, L2, "d4", "09:11")),
    ): Map<String, List<Visit>> = mapOf(A to a, B to l1AtB + l2AtB, C to c)

    /** Suivi lancé à 07:45 : partir 07:50, t1 08:00 → 08:30, d2 08:36 → 08:41. */
    private fun started(): TrackedTrip {
        val itinerary = planner.plan(option, data(), now = t("07:45"), maxItineraries = 1).itineraries.single()
        return tracker.start("aller", option, itinerary, t("07:45"))
    }

    private fun Leg.ref() = (this as Leg.RideLeg).journeyRef

    @Test
    fun `depart - trains choisis figes, heures prevues gardees`() {
        val trip = started()
        assertEquals(t("07:50"), trip.leaveAt)
        assertEquals(t("08:41"), trip.plannedArrival)
        assertEquals(listOf(1, 2), trip.rides.map { it.segmentIndex })
        assertEquals(listOf("t1", "d2"), trip.rides.map { it.journeyRef })
    }

    @Test
    fun `dans le train - le train parti n'est plus liste a la montee, il est garde`() {
        // 08:10 : t1 est parti de A, A ne liste plus que t2.
        val s = tracker.track(started(), data(a = listOf(dep(A, L1, "t2", "08:30"))), t("08:10"))
        assertEquals(TripPhase.ON_BOARD, s.phase)
        assertEquals(1, s.currentLegIndex)
        assertEquals(listOf("t1", "d2"), s.itinerary.rideLegs.map { it.journeyRef })
        assertEquals(t("08:41"), s.itinerary.arrival)
        assertEquals(Duration.ZERO, s.arrivalDelay)
        assertTrue(s.trip.changes.isEmpty())
        assertNull(s.problem)
    }

    @Test
    fun `retard sans effet - correspondance toujours possible`() {
        // t1 arrive à 08:30:50 : prêt à 08:35 (arrondi), d2 à 08:36 reste valable.
        val late = listOf(arr(B, L1, "t1", "08:30:50"), arr(B, L1, "t2", "09:00"))
        val s = tracker.track(started(), data(a = emptyList(), l1AtB = late), t("08:10"))
        assertEquals("d2", s.itinerary.legs[2].ref())
        assertEquals(Duration.ofMinutes(5), (s.itinerary.legs[2] as Leg.RideLeg).transfer.plusSeconds(50))
        assertTrue(s.trip.changes.isEmpty())
    }

    @Test
    fun `retard qui fait rater la correspondance - train suivant, changement note`() {
        val late = listOf(arr(B, L1, "t1", "08:33"), arr(B, L1, "t2", "09:00"))
        val s = tracker.track(started(), data(a = emptyList(), l1AtB = late), t("08:10"))
        assertEquals("d3", s.itinerary.legs[2].ref())
        assertEquals(t("08:51"), s.itinerary.arrival)
        assertEquals(Duration.ofMinutes(10), s.arrivalDelay)
        val change = s.trip.changes.single()
        assertEquals(ChangeReason.MISSED_CONNECTION, change.reason)
        assertEquals(t("08:36"), change.previousDeparture)
        assertEquals(t("08:46"), change.newDeparture)
        // Le choix est enregistré : un nouveau calcul ne note pas un second changement.
        val again = tracker.track(s.trip, data(a = emptyList(), l1AtB = late), t("08:12"))
        assertEquals("d3", again.itinerary.legs[2].ref())
        assertEquals(1, again.trip.changes.size)
    }

    @Test
    fun `train de correspondance supprime - train suivant`() {
        val l2 = listOf(dep(B, L2, "d2", "08:36", cancelled = true), dep(B, L2, "d3", "08:46"), dep(B, L2, "d4", "09:06"))
        val s = tracker.track(started(), data(a = emptyList(), l2AtB = l2), t("08:10"))
        assertEquals("d3", s.itinerary.legs[2].ref())
        assertEquals(ChangeReason.CANCELLED, s.trip.changes.single().reason)
    }

    @Test
    fun `train de correspondance qui ne dessert plus la descente - train suivant`() {
        // d2 toujours listé à B, mais absent de C alors que les données de C couvrent son arrivée.
        val c = listOf(arr(C, L2, "d1", "08:38"), arr(C, L2, "d3", "08:51"), arr(C, L2, "d4", "09:11"))
        val s = tracker.track(started(), data(a = emptyList(), c = c), t("08:10"))
        assertEquals("d3", s.itinerary.legs[2].ref())
        assertEquals(ChangeReason.CANCELLED, s.trip.changes.single().reason)
    }

    @Test
    fun `metro aux numeros differents d'une gare a l'autre - un numero commun par hasard ne supprime pas le train`() {
        // Cas réel du M13 (14/12/2026) : départ estimé, puis le temps réel arrive et donne le métro « 73 » de 08:06.
        // Au calcul suivant, C liste un autre métro « 73 » (déjà arrivé à 08:03, même sens) : le suivi notait à tort
        // « train supprimé ».
        val m13 = Segment.Ride(
            "M13", "M13", A, C, "A", "C", typicalRide = Duration.ofMinutes(7),
            fallbackHeadway = Duration.ofMinutes(4), directionFilter = "Saint-Denis - Université",
        )
        val metro = RouteOption("m", "M13", listOf(Segment.Walk(Duration.ofMinutes(5), "Maison → A"), m13))
        fun v(stop: String, ref: String, dep: String?, arr: String?) =
            Visit(stop, "M13", ref, "Saint-Denis-Université", dep?.let(::t), dep?.let(::t), arr?.let(::t), arr?.let(::t), false)

        // 07:55 : A ne liste encore que le métro de 07:58, trop tôt : départ estimé par fréquence.
        val early = mapOf(A to listOf(v(A, "70", "07:58", null)), C to listOf(v(C, "77", null, "08:04")))
        val itinerary = planner.plan(metro, early, t("07:55"), maxItineraries = 1).itineraries.single()
        var trip = tracker.start("aller", metro, itinerary, t("07:55"))
        assertEquals(RideChoice.Estimated, trip.rides.single().choice)

        // 07:58 (sur le quai à 08:00) : le temps réel donne le métro « 73 » de 08:06 ; aucun numéro commun.
        val realTime = mapOf(
            A to listOf(v(A, "72", "07:59", null), v(A, "73", "08:06", null)),
            C to listOf(v(C, "79", null, "08:09"), v(C, "80", null, "08:13")),
        )
        var s = tracker.track(trip, realTime, t("07:58"))
        assertEquals(RideChoice.Train("73"), s.trip.rides.single().choice)
        trip = s.trip

        // 08:00 : C liste un autre métro numéroté « 73 », arrivé à 08:03.
        val collision = realTime + (C to listOf(v(C, "73", null, "08:03"), v(C, "79", null, "08:09"), v(C, "80", null, "08:13")))
        s = tracker.track(trip, collision, t("08:00"))
        assertEquals(t("08:06"), (s.itinerary.legs[1] as Leg.RideLeg).departure)
        assertEquals(t("08:13"), s.itinerary.arrival)                         // lue par l'heure, pas 08:03
        assertTrue(s.trip.changes.isEmpty())
        assertNull(s.problem)
    }

    @Test
    fun `train arrive qui disparait des donnees - derniere arrivee connue gardee`() {
        val first = tracker.track(started(), data(a = emptyList(), l1AtB = listOf(arr(B, L1, "t1", "08:31"))), t("08:20"))
        // 08:32 : t1 est arrivé, B ne le liste plus.
        val s = tracker.track(first.trip, data(a = emptyList(), l1AtB = emptyList()), t("08:32"))
        assertEquals(t("08:31"), s.itinerary.legs[1].end)
        assertEquals(TripPhase.TRANSFER, s.phase)
        assertEquals(2, s.currentLegIndex)
        assertEquals("d2", s.itinerary.legs[2].ref())
    }

    @Test
    fun `gare indisponible - rien n'est remplace`() {
        val s = tracker.track(started(), data().filterKeys { it != B }, t("08:10"))
        assertEquals(listOf("t1", "d2"), s.itinerary.rideLegs.map { it.journeyRef })
        assertEquals(t("08:41"), s.itinerary.arrival)
        assertTrue(s.trip.changes.isEmpty())
    }

    @Test
    fun `aucune donnee (premier calcul, reseau coupe) - rien n'est remplace`() {
        val s = tracker.track(started(), emptyMap(), t("07:46"))
        assertEquals(listOf("t1", "d2"), s.itinerary.rideLegs.map { it.journeyRef })
        assertTrue(s.trip.changes.isEmpty())
        assertNull(s.problem)
    }

    @Test
    fun `correspondance supprimee mais gare de descente indisponible - remplacee quand meme`() {
        // B lue (d2 supprimé), C indisponible : la suppression est une preuve suffisante.
        val l2 = listOf(dep(B, L2, "d2", "08:36", cancelled = true), dep(B, L2, "d3", "08:46"))
        val s = tracker.track(started(), data(a = emptyList(), l2AtB = l2).filterKeys { it != C }, t("08:10"))
        assertEquals(ChangeReason.CANCELLED, s.trip.changes.single().reason)
    }

    @Test
    fun `j'ai rate ce train - train suivant a partir de maintenant`() {
        val trip = tracker.markMissed(started(), segmentIndex = 2, now = t("08:37"))
        val s = tracker.track(trip, data(a = emptyList()), t("08:37"))
        assertEquals("d3", s.itinerary.legs[2].ref())
        assertEquals(ChangeReason.MISSED_BY_USER, s.trip.changes.single().reason)
        assertEquals(TripPhase.WAITING, s.phase)
    }

    @Test
    fun `j'ai rate avant le depart - le train suivant, jamais le meme`() {
        // À 08:33, en correspondance : on sait qu'on n'aura pas le d2 de 08:36. Le premier train « à partir de
        // maintenant » serait d2 lui-même : on prend celui qui part après (d3, 08:46).
        val trip = tracker.markMissed(started(), segmentIndex = 2, now = t("08:33"))
        val s = tracker.track(trip, data(a = emptyList()), t("08:33"))
        assertEquals("d3", s.itinerary.legs[2].ref())
        val change = s.trip.changes.single()
        assertEquals(ChangeReason.MISSED_BY_USER, change.reason)
        assertEquals(t("08:36"), change.previousDeparture)
        assertEquals(t("08:46"), change.newDeparture)
    }

    @Test
    fun `j'ai rate deux fois avant le recalcul - un seul changement`() {
        val once = tracker.markMissed(started(), segmentIndex = 2, now = t("08:33"))
        val twice = tracker.markMissed(once, segmentIndex = 2, now = t("08:34"))
        assertEquals(once, twice)   // déjà à choisir : le second appui ne change rien
        val s = tracker.track(twice, data(a = emptyList()), t("08:34"))
        assertEquals("d3", s.itinerary.legs[2].ref())
        assertEquals(1, s.trip.changes.size)
    }

    @Test
    fun `pas encore parti - un premier train en retard laisse partir plus tard`() {
        val delayed = listOf(dep(A, L1, "t1", "08:04"), dep(A, L1, "t2", "08:30"))
        val s = tracker.track(started(), data(a = delayed), t("07:46"))
        assertEquals(TripPhase.NOT_LEFT, s.phase)
        assertEquals(t("07:54"), s.itinerary.leaveAt)
        assertEquals(t("07:54"), s.trip.leaveAt)
    }

    @Test
    fun `pas encore parti - plan B du premier train affiche`() {
        val s = tracker.track(started(), data(), t("07:46"))
        val first = s.itinerary.rideLegs.first()
        assertEquals("t1", first.journeyRef)
        assertEquals(t("08:30"), first.next?.departure)   // t2, si l'on rate t1
    }

    @Test
    fun `calcul sans donnees - le dernier plan B connu est garde`() {
        // Démarrage, anti-rebond, réouverture : aucune donnée, trains reconstruits depuis le suivi enregistré.
        val s = tracker.track(started(), emptyMap(), t("07:46"))
        assertEquals(t("08:30"), s.itinerary.rideLegs[0].next?.departure)   // t2
        assertEquals(t("08:46"), s.itinerary.rideLegs[1].next?.departure)   // d3
    }

    @Test
    fun `train supprime sans remplacant - change note une seule fois, nouvel essai ensuite`() {
        val noL2 = data(l2AtB = listOf(dep(B, L2, "d2", "08:36", cancelled = true)), c = emptyList())
        val s = tracker.track(started(), noL2, t("08:10"))
        assertEquals(ChangeReason.CANCELLED, s.trip.changes.single().reason)
        assertNull(s.trip.changes.single().newDeparture)
        assertNotNull(s.problem)
        val again = tracker.track(s.trip, noL2, t("08:11"))
        assertEquals(1, again.trip.changes.size)
        // Le train revient dans les données (suppression annulée) : il est repris.
        assertEquals("d2", tracker.track(again.trip, data(), t("08:12")).itinerary.rideLegs[1].journeyRef)
    }

    @Test
    fun `deja parti - l'heure de depart ne bouge plus`() {
        val delayed = listOf(dep(A, L1, "t1", "08:04"), dep(A, L1, "t2", "08:30"))
        val s = tracker.track(started(), data(a = delayed), t("07:55"))
        assertEquals(t("07:50"), s.itinerary.leaveAt)
        assertEquals(TripPhase.WALKING, s.phase)
        assertEquals(Duration.ofMinutes(4), (s.itinerary.legs[1] as Leg.RideLeg).wait)
    }

    @Test
    fun `deja parti - premier train qui avance son depart de moins de 2 min garde`() {
        // Parti à 07:50 pour t1 de 08:00 ; t1 rattrape du temps et part à 07:59:20 : il reste le train suivi.
        val earlier = listOf(dep(A, L1, "t1", "07:59:20"), dep(A, L1, "t2", "08:30"))
        val s = tracker.track(started(), data(a = earlier), t("07:55"))
        assertEquals("t1", s.itinerary.legs[1].ref())
        assertTrue(s.trip.changes.isEmpty())
        assertNull(s.problem)
        assertEquals(t("07:50"), s.itinerary.leaveAt)
        assertEquals(t("07:59:20"), (s.itinerary.legs[1] as Leg.RideLeg).departure)
        assertEquals(Duration.ZERO, (s.itinerary.legs[1] as Leg.RideLeg).wait)   // jamais d'attente négative
    }

    @Test
    fun `rattrapage - premier train annonce en retard au conseil puis de nouveau a l'heure, garde`() {
        // Cas réel (07/12/2026) : au dernier conseil, t1 était annoncé à 08:00:40 (partir à 07:50:40) ; au lancement de
        // « Déjà en route ? », il est de nouveau annoncé à 08:00. Avant le correctif : déclaré raté, remplacé par t2.
        val late = data(a = listOf(dep(A, L1, "t1", "08:00:40"), dep(A, L1, "t2", "08:30")))
        val itinerary = planner.plan(option, late, now = t("07:45"), maxItineraries = 1).itineraries.single()
        val recorded = tracker.start("aller", option, itinerary, t("07:45"))
        assertEquals(t("07:50:40"), recorded.leaveAt)
        val s = tracker.track(recorded.copy(startedAt = t("07:55")), data(), t("07:55"))
        assertEquals("t1", s.itinerary.legs[1].ref())
        assertTrue(s.trip.changes.isEmpty())
        // Sans tolérance (comportement d'avant) : le bug est reproduit, t1 est remplacé par t2.
        val strict = TripTracker(planner, firstTrainAdvanceTolerance = Duration.ZERO)
        assertEquals("t2", strict.track(recorded.copy(startedAt = t("07:55")), data(), t("07:55")).itinerary.legs[1].ref())
    }

    @Test
    fun `deja parti - premier train qui avance son depart de plus de 2 min remplace`() {
        // t1 part à 07:57, 3 min avant l'heure prévue sur le quai (08:00) : au-delà de la tolérance, train suivant.
        val muchEarlier = listOf(dep(A, L1, "t1", "07:57"), dep(A, L1, "t2", "08:30"))
        val s = tracker.track(started(), data(a = muchEarlier), t("07:55"))
        assertEquals("t2", s.itinerary.legs[1].ref())
        assertEquals(ChangeReason.MISSED_CONNECTION, s.trip.changes.first().reason)
    }

    @Test
    fun `pas encore parti - aucune tolerance, le depart conseille suit le train`() {
        // Pas encore parti à 07:47 ; t1 avance à 07:59 : il faut partir à 07:49 (pas de tolérance avant le départ).
        val earlier = listOf(dep(A, L1, "t1", "07:59"), dep(A, L1, "t2", "08:30"))
        val s = tracker.track(started(), data(a = earlier), t("07:47"))
        assertEquals("t1", s.itinerary.legs[1].ref())
        assertEquals(t("07:49"), s.itinerary.leaveAt)
    }

    @Test
    fun `pas encore parti et trop tard pour le premier train - train suivant`() {
        val s = tracker.track(started(), data(), t("07:55"))
        // 07:55 + 10 min de marche : t1 (08:00) est raté... mais 07:55 >= leaveAt : déjà parti, t1 gardé.
        assertEquals("t1", s.itinerary.legs[1].ref())
        val trip = started().copy(leaveAt = t("07:56"))
        val late = tracker.track(trip, data(), t("07:55"))
        assertEquals("t2", late.itinerary.legs[1].ref())
        // t2 arrive en B à 09:00 : d2 est raté aussi, d4 (09:06) le remplace. Deux changements notés.
        assertEquals(listOf(1, 2), late.trip.changes.map { it.segmentIndex })
        assertTrue(late.trip.changes.all { it.reason == ChangeReason.MISSED_CONNECTION })
        assertEquals("d4", late.itinerary.legs[2].ref())
        assertEquals(t("08:20"), late.itinerary.leaveAt)
    }

    @Test
    fun `arret de descente supprime pour le train a bord - probleme signale`() {
        val l1 = listOf(arr(B, L1, "t1", "08:30", cancelled = true))
        val s = tracker.track(started(), data(a = emptyList(), l1AtB = l1), t("08:10"))
        assertEquals(PlanProblem.AlightCancelled(ride1), s.problem)
    }

    @Test
    fun `plus de correspondance - itineraire partiel et probleme`() {
        val late = listOf(arr(B, L1, "t1", "09:10"))
        val s = tracker.track(started(), data(a = emptyList(), l1AtB = late), t("08:10"))
        assertEquals(2, s.itinerary.legs.size)
        assertEquals(PlanProblem.NoDeparture(ride2, t("09:15")), s.problem)   // arrivée 09:10 + marge 5 min
        assertNull(s.trip.changes.single().newDeparture)
        assertFalse(s.finished)
    }

    @Test
    fun `fin du suivi - a l'heure d'arrivee`() {
        val arrival = tracker.track(started(), data(a = emptyList()), t("08:30")).itinerary.arrival
        assertFalse(tracker.track(started(), data(a = emptyList()), arrival.minusSeconds(1)).finished)
        val s = tracker.track(started(), data(a = emptyList()), arrival)
        assertEquals(TripPhase.ARRIVED, s.phase)
        assertTrue(s.finished)
    }

    @Test
    fun `gares restantes - seulement ce qui sert encore`() {
        val trip = started()
        assertEquals(setOf(A, B, C), tracker.remainingStopRefs(trip, t("07:45")))
        assertEquals(setOf(B, C), tracker.remainingStopRefs(trip, t("08:10")))
        assertEquals(setOf(B, C), tracker.remainingStopRefs(trip, t("08:32")))
        assertEquals(setOf(C), tracker.remainingStopRefs(trip, t("08:37")))
        assertEquals(emptySet<String>(), tracker.remainingStopRefs(trip, t("08:42")))
        assertEquals(setOf(L2), tracker.remainingLineRefs(trip, t("08:32")))
    }

    @Test
    fun `rester a bord - le train continue, pas de changement note`() {
        val stay = RouteOption("s", "L1 + L1", listOf(
            Segment.Ride(L1, "L1", A, B, "A", "B", typicalRide = Duration.ofMinutes(30)),
            Segment.Ride(L1, "L1", B, C, "B", "C", typicalRide = Duration.ofMinutes(5), transferMargin = Duration.ofMinutes(3)),
        ))
        val visits = mapOf(
            A to listOf(dep(A, L1, "t1", "08:00")),
            B to listOf(Visit(B, L1, "t1", null, t("08:31"), t("08:31"), t("08:30"), t("08:30"), false)),
            C to listOf(arr(C, L1, "t1", "08:36")),
        )
        val itinerary = planner.plan(stay, visits, t("07:50"), maxItineraries = 1).itineraries.single()
        val trip = tracker.start("aller", stay, itinerary, t("07:50"))
        assertTrue(trip.rides[1].staysOnBoard)
        // Premier calcul, sans aucune donnée : le train continue, pas de correspondance « ratée ».
        val blind = tracker.track(trip, emptyMap(), t("07:50"))
        assertTrue(blind.trip.changes.isEmpty())
        assertEquals(t("08:36"), blind.itinerary.arrival)
        val s = tracker.track(trip, visits.filterKeys { it != A } + (A to emptyList()), t("08:10"))
        assertTrue((s.itinerary.legs[1] as Leg.RideLeg).staysOnBoard)
        assertEquals(t("08:36"), s.itinerary.arrival)
        assertTrue(s.trip.changes.isEmpty())
    }

    // --- « J'ai pris le train d'avant » ---

    /** B sans d1 (parti) : il n'est plus listé à sa gare de montée. */
    private val l2AtBWithoutD1 = listOf(dep(B, L2, "d2", "08:36"), dep(B, L2, "d3", "08:46"), dep(B, L2, "d4", "09:06"))

    @Test
    fun `train d'avant - memorise pendant la correspondance, garde une fois parti`() {
        // 08:20, à bord de t1 (arrivée B 08:30, marge 5 min → d2 08:36) : d1 (08:33) est dans la marge.
        val s = tracker.track(started(), data(a = emptyList()), t("08:20"))
        assertEquals(listOf(EarlierTrain("d1", t("08:33"), t("08:38"))), s.trip.ride(2)!!.earlier)
        assertTrue(s.trip.ride(1)!!.earlier.isEmpty())   // jamais pour le premier train
        // 08:34 : d1 est parti, plus listé à B. La liste est gardée.
        val later = tracker.track(s.trip, data(a = emptyList(), l2AtB = l2AtBWithoutD1), t("08:34"))
        assertEquals(listOf("d1"), later.trip.ride(2)!!.earlier.map { it.journeyRef })
    }

    @Test
    fun `train d'avant - pris par l'utilisatrice, suivi par sa gare de descente`() {
        val s = tracker.track(started(), data(a = emptyList()), t("08:20"))
        val taken = tracker.markTakenEarlier(s.trip, 2, "d1", t("08:34"))
        assertEquals(t("08:36"), taken.ride(2)!!.nextDeparture)   // le train prévu devient le plan B
        val change = taken.changes.last()
        assertEquals(ChangeReason.TAKEN_EARLIER, change.reason)
        assertEquals(t("08:36"), change.previousDeparture)
        assertEquals(t("08:33"), change.newDeparture)

        val after = tracker.track(taken, data(a = emptyList(), l2AtB = l2AtBWithoutD1), t("08:34"))
        val leg = after.itinerary.rideLegs[1]
        assertEquals("d1", leg.journeyRef)
        assertEquals(t("08:38"), after.itinerary.arrival)
        assertEquals(Duration.ofMinutes(3), leg.transfer)   // correspondance réelle, pas la marge de 5 min
        assertEquals(Duration.ZERO, leg.wait)
        assertEquals(TripPhase.ON_BOARD, after.phase)
        with(after.itinerary) { assertEquals(duration, walkTime + rideTime + transferTime + waitTime) }
        assertEquals(1, after.trip.changes.size)   // pas de « correspondance ratée » malgré la marge
        assertNull(after.problem)
    }

    @Test
    fun `train d'avant - inconnu, sans effet`() {
        val trip = started()
        assertEquals(trip, tracker.markTakenEarlier(trip, 2, "d1", t("08:20")))   // pas encore mémorisé
    }

    @Test
    fun `rate ce train - les trains d'avant sont oublies`() {
        val s = tracker.track(started(), data(a = emptyList()), t("08:20"))
        assertTrue(tracker.markMissed(s.trip, 2, t("08:37")).ride(2)!!.earlier.isEmpty())
    }

    private val E = "E"; private val D = "D"; private val L3 = "L3"

    /** L1 + L2 + L3, sans marche (segments 0, 1, 2) : L3 part de E (à côté de C), marge 2 min. */
    private val chain = RouteOption("c", "L1 + L2 + L3", listOf(
        ride1, ride2,
        Segment.Ride(L3, "L3", E, D, "E", "D", typicalRide = Duration.ofMinutes(10), transferMargin = Duration.ofMinutes(2)),
    ))

    /** L3 : e1 08:41 (attrapable après d1, arrivée C 08:38), e2 08:45 (après d2, arrivée 08:41). */
    private fun chainData(e: List<Visit> = listOf(dep(E, L3, "e1", "08:41"), dep(E, L3, "e2", "08:45"))) =
        data() + mapOf(E to e, D to listOf(arr(D, L3, "e1", "08:51"), arr(D, L3, "e2", "08:55")))

    private fun chainTrip(): TrackedTrip {
        val itinerary = planner.plan(chain, chainData(), now = t("07:45"), maxItineraries = 1).itineraries.single()
        val trip = tracker.start("aller", chain, itinerary, t("07:45"))
        assertEquals(listOf("t1", "d2", "e2"), trip.rides.map { it.journeyRef })
        return tracker.track(trip, chainData(), t("08:20")).trip
    }

    @Test
    fun `train d'avant - la correspondance suivante avance en chaine`() {
        val taken = tracker.markTakenEarlier(chainTrip(), 1, "d1", t("08:34"))
        val s = tracker.track(taken, chainData(), t("08:34"))
        assertEquals(listOf("t1", "d1", "e1"), s.itinerary.rideLegs.map { it.journeyRef })
        assertEquals(t("08:51"), s.itinerary.arrival)
        assertEquals(listOf(ChangeReason.TAKEN_EARLIER, ChangeReason.EARLIER_CONNECTION), s.trip.changes.map { it.reason })
        assertEquals(t("08:41"), s.trip.changes.last().newDeparture)
        assertEquals(RideChoice.Train("e1"), s.trip.ride(2)!!.choice)
    }

    @Test
    fun `train d'avant - correspondance suivante inchangee, aucun changement note`() {
        val onlyE2 = listOf(dep(E, L3, "e2", "08:45"))
        val taken = tracker.markTakenEarlier(chainTrip(), 1, "d1", t("08:34"))
        val s = tracker.track(taken, chainData(e = onlyE2), t("08:34"))
        assertEquals("e2", s.itinerary.rideLegs[2].journeyRef)
        assertEquals(listOf(ChangeReason.TAKEN_EARLIER), s.trip.changes.map { it.reason })
    }

    @Test
    fun `train d'avant - gare suivante indisponible, train garde en attendant`() {
        val taken = tracker.markTakenEarlier(chainTrip(), 1, "d1", t("08:34"))
        val s = tracker.track(taken, chainData() - E, t("08:34"))
        assertEquals("e2", s.itinerary.rideLegs[2].journeyRef)
        assertEquals(RideChoice.Advance("e2"), s.trip.ride(2)!!.choice)
        assertNull(s.problem)
        // Données revenues : la correspondance avance.
        assertEquals("e1", tracker.track(s.trip, chainData(), t("08:35")).itinerary.rideLegs[2].journeyRef)
    }
}
