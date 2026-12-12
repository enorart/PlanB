package fr.enorart.planb.tracking

import fr.enorart.planb.core.engine.AlertFilter
import fr.enorart.planb.core.engine.RoutePlanner
import fr.enorart.planb.core.engine.TripTracker
import fr.enorart.planb.core.model.ChangeReason
import fr.enorart.planb.core.model.Disruption
import fr.enorart.planb.core.model.RouteOption
import fr.enorart.planb.core.model.Segment
import fr.enorart.planb.core.model.TrackedTrip
import fr.enorart.planb.core.model.TripChange
import fr.enorart.planb.core.model.Visit
import fr.enorart.planb.core.source.DisruptionsSnapshot
import fr.enorart.planb.core.source.DisruptionsSource
import fr.enorart.planb.core.source.PassagesSnapshot
import fr.enorart.planb.core.source.PassagesSource
import fr.enorart.planb.core.source.TrackedTripRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class TripTrackingControllerTest {

    private fun t(hhmm: String): Instant = Instant.parse("2026-11-09T$hhmm:00Z")

    private class MutableClock(var now: Instant) : Clock() {
        override fun instant(): Instant = now
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId?): Clock = this
    }

    private val A = "A"; private val B = "B"; private val C = "C"
    private val option = RouteOption("o", "L1 + L2", listOf(
        Segment.Walk(Duration.ofMinutes(10), "Maison → A"),
        Segment.Ride("L1", "L1", A, B, "A", "B", typicalRide = Duration.ofMinutes(30)),
        Segment.Ride("L2", "L2", B, C, "B", "C", typicalRide = Duration.ofMinutes(5), transferMargin = Duration.ofMinutes(5)),
    ))

    private fun dep(stop: String, line: String, ref: String, time: String, cancelled: Boolean = false) =
        Visit(stop, line, ref, null, t(time), t(time), null, null, cancelled)

    private fun arr(stop: String, line: String, ref: String, time: String) =
        Visit(stop, line, ref, null, null, null, t(time), t(time), false)

    private class FakePassages(var visits: Map<String, List<Visit>>) : PassagesSource {
        val calls = mutableListOf<String>()
        /** Réseau coupé : chaque appel échoue. */
        var offline = false
        override suspend fun nextVisits(stopRef: String): List<Visit> {
            calls += stopRef
            if (offline) throw IllegalStateException("Pas de connexion internet")
            return visits[stopRef].orEmpty()
        }
    }

    private class FakeDisruptions : DisruptionsSource {
        val calls = mutableListOf<String>()
        override suspend fun lineReports(lineRef: String): List<Disruption> {
            calls += lineRef
            return emptyList()
        }
    }

    private class MemoryRepository : TrackedTripRepository {
        var saved: TrackedTrip? = null
        override suspend fun load(): TrackedTrip? = saved
        override suspend fun save(trip: TrackedTrip?) { saved = trip }
    }

    private val visits = mapOf(
        A to listOf(dep(A, "L1", "t1", "08:00"), dep(A, "L1", "t2", "08:30")),
        B to listOf(
            arr(B, "L1", "t1", "08:30"), arr(B, "L1", "t2", "09:00"),
            dep(B, "L2", "d2", "08:36"), dep(B, "L2", "d3", "08:46"),
        ),
        C to listOf(arr(C, "L2", "d2", "08:41"), arr(C, "L2", "d3", "08:51")),
    )

    private val planner = RoutePlanner()
    private val clock = MutableClock(t("07:45"))
    private val passages = FakePassages(visits)
    private val traffic = FakeDisruptions()
    private val repository = MemoryRepository()

    private fun TestScope.controller() = TripTrackingController(
        TripTracker(planner), repository, passages, traffic, AlertFilter(), clock,
        scope = this.backgroundScope,
    )

    private fun TestScope.started(): TripTrackingController {
        val c = controller()
        val itinerary = planner.plan(option, visits, clock.instant(), maxItineraries = 1).itineraries.single()
        c.start("aller", option, itinerary)
        runCurrent()
        return c
    }

    @Test
    fun `demarrage - gares du trajet interrogees une fois, suivi enregistre`() = runTest(StandardTestDispatcher()) {
        val c = started()
        assertEquals(setOf(A, B, C), passages.calls.toSet())
        assertEquals(3, passages.calls.size)
        assertEquals(setOf("L1", "L2"), traffic.calls.toSet())
        assertNotNull(c.state.value)
        assertEquals(listOf("t1", "d2"), repository.saved!!.rides.map { it.journeyRef })
    }

    @Test
    fun `dans le premier train - seules les gares restantes sont interrogees`() = runTest(StandardTestDispatcher()) {
        val c = started()
        traffic.calls.clear()
        // Info trafic : toutes les 10 min seulement.
        clock.now = t("07:50")
        c.refresh()
        runCurrent()
        assertTrue(traffic.calls.isEmpty())
        passages.calls.clear()
        clock.now = t("08:10")
        c.refresh()
        runCurrent()
        assertEquals(setOf(B, C), passages.calls.toSet())
        assertEquals(setOf("L1", "L2"), traffic.calls.toSet())
    }

    @Test
    fun `rafraichir deux fois de suite - deja a jour, sans appel`() = runTest(StandardTestDispatcher()) {
        val c = started()
        clock.now = t("08:10")
        assertTrue(c.refresh())
        runCurrent()
        passages.calls.clear()
        // 10 s plus tard : simple recalcul, l'écran affiche « Déjà à jour ».
        clock.now = t("08:10").plusSeconds(10)
        assertFalse(c.refresh())
        runCurrent()
        assertTrue(passages.calls.isEmpty())
    }

    @Test
    fun `train remplace - changement signale`() = runTest(StandardTestDispatcher()) {
        val c = started()
        val seen = mutableListOf<TripChange>()
        backgroundScope.launch { c.changes.collect { seen += it } }
        runCurrent()
        passages.visits = visits + (B to listOf(
            arr(B, "L1", "t1", "08:30"), dep(B, "L2", "d2", "08:36", cancelled = true), dep(B, "L2", "d3", "08:46"),
        ))
        clock.now = t("08:10")
        c.refresh()
        runCurrent()
        assertEquals(ChangeReason.CANCELLED, seen.single().reason)
        assertEquals(t("08:51"), c.state.value!!.status.itinerary.arrival)
    }

    @Test
    fun `arrivee depassee - suivi termine et efface`() = runTest(StandardTestDispatcher()) {
        val c = started()
        clock.now = t("08:52")
        c.refresh()
        runCurrent()
        assertNull(c.state.value)
        assertNull(repository.saved)
    }

    @Test
    fun `arreter le suivi - etat et fichier effaces`() = runTest(StandardTestDispatcher()) {
        val c = started()
        c.stop()
        runCurrent()
        assertNull(c.state.value)
        assertNull(repository.saved)
    }

    @Test
    fun `reprise - le suivi enregistre est relu au demarrage de l'application`() = runTest(StandardTestDispatcher()) {
        started()
        val saved = repository.saved
        val restored = controller()
        restored.restore()
        runCurrent()
        assertEquals(saved!!.startedAt, restored.state.value!!.status.trip.startedAt)
    }

    @Test
    fun `rattrapage - un trajet conseille plus tot est suivi deja a bord`() = runTest(StandardTestDispatcher()) {
        val itinerary = planner.plan(option, visits, clock.instant(), maxItineraries = 1).itineraries.single()
        val advised = TripTracker(planner).start("aller", option, itinerary, t("07:45"))
        // 08:10 : t1 est parti de A (plus listé), l'utilisatrice n'avait pas appuyé sur « Suivre ce trajet ».
        clock.now = t("08:10")
        passages.visits = visits + (A to listOf(dep(A, "L1", "t2", "08:30")))
        val c = controller()
        c.resume(advised)
        runCurrent()
        val status = c.state.value!!.status
        assertEquals(fr.enorart.planb.core.engine.TripPhase.ON_BOARD, status.phase)
        assertEquals(listOf("t1", "d2"), status.itinerary.rideLegs.map { it.journeyRef })
        assertEquals(t("08:10"), repository.saved!!.startedAt)
        // Seules les gares restantes sont interrogées.
        assertEquals(setOf(B, C), passages.calls.toSet())
    }

    @Test
    fun `boucle - rafraichissement automatique selon la cadence`() = runTest(StandardTestDispatcher()) {
        started()
        passages.calls.clear()
        // 07:45 : prochain départ 08:00, à plus de 5 min → 3 min.
        advanceTimeBy(TripTrackingController.SLOW.toMillis() + 1)
        assertEquals(3, passages.calls.size)
    }

    private fun TestScope.startedWith(seed: PassagesSnapshot?, traffic: DisruptionsSnapshot? = null): TripTrackingController {
        val c = controller()
        val itinerary = planner.plan(option, visits, clock.instant(), maxItineraries = 1).itineraries.single()
        c.start("aller", option, itinerary, seed, traffic)
        runCurrent()
        return c
    }

    @Test
    fun `demarrage - donnees de l'accueil de moins de 60 s reutilisees, aucun appel`() = runTest(StandardTestDispatcher()) {
        val seed = PassagesSnapshot(visits, emptyMap(), t("07:44"))
        val trafficSeed = DisruptionsSnapshot(mapOf("L1" to emptyList(), "L2" to emptyList()), emptyMap(), t("07:44"))
        val c = startedWith(seed, trafficSeed)
        assertTrue(passages.calls.isEmpty())
        assertTrue(traffic.calls.isEmpty())
        assertEquals(t("07:44"), c.state.value!!.fetchedAt)
        assertEquals(listOf("t1", "d2"), c.state.value!!.status.itinerary.rideLegs.map { it.journeyRef })
        // Données réutilisées une seule fois : le rafraîchissement suivant interroge l'API.
        clock.now = t("07:50")
        c.refresh()
        runCurrent()
        assertEquals(setOf(A, B, C), passages.calls.toSet())
    }

    @Test
    fun `demarrage - donnees de l'accueil trop anciennes ou incompletes, appel`() = runTest(StandardTestDispatcher()) {
        // Plus de 60 s (07:43 → 07:45).
        startedWith(PassagesSnapshot(visits, emptyMap(), t("07:43")))
        assertEquals(3, passages.calls.size)
        passages.calls.clear()
        // Une gare en erreur dans les données de l'accueil : on interroge.
        startedWith(PassagesSnapshot(visits - C, mapOf(C to "Réseau indisponible"), t("07:45")))
        assertEquals(3, passages.calls.size)
    }

    @Test
    fun `rafraichissement manuel - anti-rebond de 10 s, recalcul sans appel`() = runTest(StandardTestDispatcher()) {
        val c = started()
        passages.calls.clear()
        clock.now = Instant.parse("2026-11-09T07:45:10Z")
        c.refresh()
        runCurrent()
        assertTrue(passages.calls.isEmpty())
        assertNotNull(c.state.value)
        clock.now = Instant.parse("2026-11-09T07:45:11Z")
        c.refresh()
        runCurrent()
        assertEquals(3, passages.calls.size)
    }

    @Test
    fun `rafraichissement manuel apres un echec - pas d'anti-rebond, nouvel appel aussitot`() = runTest(StandardTestDispatcher()) {
        passages.offline = true
        val c = started()
        assertTrue(c.state.value!!.stopErrors.isNotEmpty())
        passages.calls.clear()
        passages.offline = false
        clock.now = Instant.parse("2026-11-09T07:45:02Z")
        assertTrue(c.refresh())
        runCurrent()
        assertEquals(3, passages.calls.size)
        assertTrue(c.state.value!!.stopErrors.isEmpty())
    }

    @Test
    fun `cadence - rapide a l'approche d'un depart ou d'une correspondance, lente sinon`() = runTest(StandardTestDispatcher()) {
        val c = started()
        val status = c.state.value!!.status
        assertEquals(TripTrackingController.SLOW, TripTrackingController.nextRefreshDelay(status, t("07:45")))
        assertEquals(TripTrackingController.FAST, TripTrackingController.nextRefreshDelay(status, t("07:56")))
        // Dans L1 (08:10), arrivée à B 08:30 suivie d'une correspondance : rapide à partir de 08:25.
        assertEquals(TripTrackingController.SLOW, TripTrackingController.nextRefreshDelay(status, t("08:10")))
        assertEquals(TripTrackingController.FAST, TripTrackingController.nextRefreshDelay(status, t("08:26")))
        // 07:52 : départ 08:00, fenêtre d'approche à 07:55 → réveil dans 3 min, pas 5.
        assertEquals(Duration.ofMinutes(3), TripTrackingController.nextRefreshDelay(status, t("07:52")))
        // 07:54 : à 1 min de la fenêtre → 1 min (jamais moins que le rythme rapide).
        assertEquals(TripTrackingController.FAST, TripTrackingController.nextRefreshDelay(status, Instant.parse("2026-11-09T07:54:30Z")))
        // Dans le dernier train (arrivée 08:41) : réveil à l'heure d'arrivée, où le suivi s'arrête.
        assertEquals(Duration.ofMinutes(3), TripTrackingController.nextRefreshDelay(status, t("08:38")))
    }

    @Test
    fun `fin du suivi - a l'heure d'arrivee`() = runTest(StandardTestDispatcher()) {
        val c = started()
        clock.now = Instant.parse("2026-11-09T08:40:59Z")
        c.refresh()
        runCurrent()
        assertNotNull(c.state.value)
        clock.now = t("08:41")
        c.refresh()
        runCurrent()
        assertNull(c.state.value)
        assertNull(repository.saved)
    }

    @Test
    fun `j'ai pris le train d'avant - suivi mis a jour, calcul relance aussitot`() = runTest(StandardTestDispatcher()) {
        val c = started()
        // 08:20, à bord de t1 : d1 (08:33) est dans la marge de 5 min (prêt à 08:35).
        passages.visits = visits + (B to visits.getValue(B) + dep(B, "L2", "d1", "08:33")) +
            (C to visits.getValue(C) + arr(C, "L2", "d1", "08:38"))
        clock.now = t("08:20")
        c.refresh()
        runCurrent()
        assertEquals(listOf("d1"), c.state.value!!.status.trip.ride(2)!!.earlier.map { it.journeyRef })

        clock.now = t("08:34")
        passages.calls.clear()
        c.markTakenEarlier(2, "d1")
        runCurrent()
        assertTrue(passages.calls.isNotEmpty())   // nouveau calcul sans attendre la cadence
        val status = c.state.value!!.status
        assertEquals("d1", status.itinerary.rideLegs[1].journeyRef)
        assertEquals(t("08:38"), status.itinerary.arrival)
        assertEquals("d1", repository.saved!!.ride(2)!!.journeyRef)
    }
}
