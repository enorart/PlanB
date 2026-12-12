package fr.enorart.planb.settings

import fr.enorart.planb.core.config.JourneyStore
import fr.enorart.planb.core.model.ApiQuota
import fr.enorart.planb.core.model.Journey
import fr.enorart.planb.core.model.JourneyPlace
import fr.enorart.planb.core.model.LineStop
import fr.enorart.planb.core.model.Place
import fr.enorart.planb.core.model.RideCheck
import fr.enorart.planb.core.model.RouteOption
import fr.enorart.planb.core.model.SearchFilters
import fr.enorart.planb.core.model.Segment
import fr.enorart.planb.core.model.TransitLine
import fr.enorart.planb.core.model.TransitMode
import fr.enorart.planb.core.model.TripProposal
import fr.enorart.planb.core.source.JourneyRepository
import fr.enorart.planb.core.source.TripSearchSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class OptionEditorViewModelTest {

    // Samedi 07/11/2026 23:00 (Paris) : les exemples visent lundi 09/11 à 08:00 (07:00 UTC).
    private val clock = Clock.fixed(Instant.parse("2026-11-07T22:00:00Z"), ZoneOffset.UTC)
    private val monday8h = Instant.parse("2026-11-09T07:00:00Z")

    private val lineH = TransitLine("H", TransitMode.TRAIN, setOf("STIF:Line::C01737:"))
    private val lineD = TransitLine("RER D", TransitMode.RER, setOf("STIF:Line::C01728:"))
    private fun stop(name: String, n: Int) = LineStop(name, "STIF:StopArea:SP:$n:", "stop_area:IDFM:$n")
    private val taverny = stop("Taverny", 1)
    private val epinay = stop("Épinay - Villetaneuse", 2)
    private val saintDenis = stop("Saint-Denis", 3)
    private val gareDuNord = stop("Gare du Nord", 4)

    /** Faux calculateur : tout trajet en H est possible (départ 5 min après, 10 min de trajet), le RER D jamais. */
    private class FakeSearch(val stops: Map<String, List<LineStop>>, val lines: List<TransitLine>) : TripSearchSource {
        var lineCalls = 0
        var offline = false
        val stopCalls = mutableListOf<String>()
        val checks = mutableListOf<Pair<String, Instant>>()
        override var lastQuota: ApiQuota? = null
        override suspend fun searchPlaces(query: String): List<Place> = emptyList()
        override suspend fun findOptions(from: Place, to: Place, at: Instant, filters: SearchFilters): List<TripProposal> = emptyList()
        override suspend fun listLines(): List<TransitLine> { lineCalls++; return lines }
        override suspend fun lineStops(lineRef: String): List<LineStop> { stopCalls += lineRef; return stops.getValue(lineRef) }
        override suspend fun checkRide(lineRef: String, board: LineStop, alight: LineStop, at: Instant): RideCheck {
            if (offline) throw java.io.IOException("Réseau indisponible")
            checks += "${board.name}>${alight.name}" to at
            if (lineRef != "STIF:Line::C01737:") return RideCheck.Impossible("Aucun train de cette ligne ne va de ${board.name} à ${alight.name} sans changement.")
            val departure = at.plusSeconds(300)
            val ride = Segment.Ride(lineRef, "H", board.stopRef, alight.stopRef, board.name, alight.name, Duration.ofMinutes(10))
            return RideCheck.Ok(ride, departure, departure.plusSeconds(600))
        }
    }

    private class MemoryRepository(var stored: List<Journey>) : JourneyRepository {
        override suspend fun load() = stored
        override suspend fun save(journeys: List<Journey>) { stored = journeys }
    }

    private val search = FakeSearch(
        mapOf("STIF:Line::C01737:" to listOf(epinay, saintDenis, taverny), "STIF:Line::C01728:" to listOf(gareDuNord, saintDenis)),
        listOf(lineH, lineD),
    )
    private fun h(from: LineStop, to: LineStop, margin: Long = 0) =
        Segment.Ride("STIF:Line::C01737:", "H", from.stopRef, to.stopRef, from.name, to.name, Duration.ofMinutes(10), Duration.ofMinutes(margin))
    private val existingHH = RouteOption(
        "hh", "H + H",
        listOf(Segment.Walk(Duration.ofMinutes(8), "Domicile → Taverny"), h(taverny, epinay), h(epinay, saintDenis, 3), Segment.Walk(Duration.ofMinutes(20), "Saint-Denis → Travail")),
    )
    private val aller = Journey("aller", "Aller", listOf(existingHH), JourneyPlace("Domicile", 2.2, 49.0), JourneyPlace("Travail", 2.3, 48.9))
    private val repo = MemoryRepository(listOf(aller.copy(options = emptyList())))

    private fun vm(optionId: String? = null) = OptionEditorViewModel(search, JourneyStore(repo), clock, "aller", optionId)

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private fun OptionEditorViewModel.addRide(line: TransitLine, board: LineStop?, alight: LineStop) {
        startAddRide()
        pickLine(line)
        board?.let(::pickBoard)
        pickAlight(alight)
        confirmPicker()
    }

    @Test
    fun `creation a la main de H + H - chaque train verifie, heures enchainees avec la marge, enregistre`() {
        val vm = vm()
        vm.addRide(lineH, taverny, epinay)
        // Second train : la gare de montée proposée est celle où l'on vient de descendre.
        vm.startAddRide()
        vm.pickLine(lineH)
        assertEquals(epinay, vm.state.value.picker?.board)
        vm.pickAlight(saintDenis)
        vm.confirmPicker()

        assertEquals(1, search.lineCalls)
        assertEquals(listOf("STIF:Line::C01737:"), search.stopCalls)   // gares de la H chargées une seule fois
        assertEquals(
            listOf(
                "Taverny>Épinay - Villetaneuse" to monday8h,
                // Arrivée 07:15 + marge par défaut 3 min.
                "Épinay - Villetaneuse>Saint-Denis" to Instant.parse("2026-11-09T07:18:00Z"),
            ),
            search.checks,
        )
        val s = vm.state.value
        assertEquals("H + H", s.name)
        assertTrue(s.canSave)
        assertNotNull(exampleText(s))
        vm.save()
        assertTrue(vm.state.value.saved)
        val saved = repo.stored.single().options.single()
        assertEquals("H + H", saved.name)
        assertEquals(listOf("Walk", "Ride", "Ride", "Walk"), saved.segments.map { it::class.simpleName })
        assertEquals("Domicile → Taverny", (saved.segments.first() as Segment.Walk).label)
        assertEquals("Saint-Denis → Travail", (saved.segments.last() as Segment.Walk).label)
        assertEquals(Duration.ofMinutes(3), (saved.segments[2] as Segment.Ride).transferMargin)
    }

    @Test
    fun `train impossible - signale, enregistrer verifie de nouveau puis refuse avec un message`() {
        val vm = vm()
        vm.addRide(lineD, gareDuNord, saintDenis)
        val status = vm.state.value.segments.firstNotNullOf { it.status as? RideStatus.Impossible }
        assertTrue(status.reason.contains("Gare du Nord"))
        assertFalse(vm.state.value.canSave)
        vm.save()
        assertFalse(vm.state.value.saved)
        assertTrue(vm.state.value.error!!.startsWith("Trajet impossible : RER D Gare du Nord → Saint-Denis."))
        assertTrue(repo.stored.single().options.isEmpty())
    }

    @Test
    fun `enregistrer - un train non verifie (reseau absent) est verifie puis enregistre`() {
        val vm = vm()
        search.offline = true
        vm.addRide(lineH, taverny, epinay)
        assertTrue(vm.state.value.segments.any { it.status == RideStatus.Unchecked })
        search.offline = false
        val before = search.checks.size
        vm.save()
        assertEquals(before + 1, search.checks.size)   // le train en attente est vérifié par « Enregistrer »
        assertTrue(vm.state.value.saved)
        assertEquals(1, repo.stored.single().options.size)
    }

    @Test
    fun `option existante - changer une marge ou retirer un train ne coute aucun appel`() {
        repo.stored = listOf(aller)
        val vm = vm("hh")
        vm.setTransferMargin(2, Duration.ofMinutes(5))
        vm.setWalk(3, Duration.ofMinutes(15))
        assertTrue(vm.state.value.canSave)
        vm.save()
        val saved = repo.stored.single().options.single()
        assertEquals("hh", saved.id)   // même option, remplacée
        assertEquals(Duration.ofMinutes(5), (saved.segments[2] as Segment.Ride).transferMargin)
        assertEquals(Duration.ofMinutes(15), (saved.segments[3] as Segment.Walk).duration)
        assertEquals(0, search.checks.size + search.lineCalls + search.stopCalls.size)
    }

    @Test
    fun `retirer le dernier train - H seul, marche finale conservee, sans appel`() {
        repo.stored = listOf(aller)
        val vm = vm("hh")
        vm.removeSegment(2)
        val s = vm.state.value
        assertEquals("H", s.name)   // nom automatique (non saisi) : il suit les lignes
        assertEquals(listOf("Walk", "Ride", "Walk"), s.segments.map { it.segment::class.simpleName })
        assertEquals("Épinay - Villetaneuse → Travail", (s.segments.last().segment as Segment.Walk).label)
        assertTrue(s.canSave)
        assertTrue(search.checks.isEmpty())
    }

    @Test
    fun `meme enchainement qu'une option existante - refuse`() {
        repo.stored = listOf(aller)
        val vm = vm()
        vm.addRide(lineH, taverny, epinay)
        vm.addRide(lineH, null, saintDenis)
        vm.save()
        assertEquals("Une option avec le même enchaînement existe déjà dans ce trajet.", vm.state.value.error)
        assertEquals(1, repo.stored.single().options.size)
    }

}
