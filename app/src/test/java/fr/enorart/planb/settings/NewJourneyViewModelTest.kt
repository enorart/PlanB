package fr.enorart.planb.settings

import fr.enorart.planb.core.config.JourneyRole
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class NewJourneyViewModelTest {

    private val home = Place("h", "Domicile", Place.Kind.ADDRESS, 2.22, 49.02)
    private val work = Place("w", "Travail", Place.Kind.ADDRESS, 2.35, 48.92)
    // Samedi 07/11/2026 23:00 (Paris) : la recherche doit viser lundi 09/11 à 08:00.
    private val clock = Clock.fixed(Instant.parse("2026-11-07T22:00:00Z"), ZoneOffset.UTC)

    private fun proposal(id: String, vararg lines: String) = TripProposal(
        option = RouteOption(id, lines.joinToString(" + "), lines.map { line ->
            Segment.Ride("STIF:Line::$line:", line, "S:$line:a", "S:$line:b", "A", "B", Duration.ofMinutes(10))
        }),
        departure = Instant.parse("2026-11-09T07:00:00Z"),
        arrival = Instant.parse("2026-11-09T08:00:00Z"),
        transfers = lines.size - 1,
    )

    private class FakeSearch : TripSearchSource {
        val places = mutableListOf<String>()
        val searches = mutableListOf<Pair<Instant, SearchFilters>>()
        var results: (SearchFilters) -> List<TripProposal> = { emptyList() }
        var lineCalls = 0
        val lines = listOf(
            TransitLine("RER D", TransitMode.RER, setOf("STIF:Line::D:")),
            TransitLine("TER", TransitMode.TRAIN, setOf("STIF:Line::T1:", "STIF:Line::T2:")),
        )
        var gate: CompletableDeferred<Unit>? = null
        override var lastQuota: ApiQuota? = null
        var placeCount = 1
        override suspend fun searchPlaces(query: String): List<Place> {
            places += query
            return (1..placeCount).map { Place("p:$query:$it", query, Place.Kind.STOP_AREA, 2.0, 49.0) }
        }
        override suspend fun findOptions(from: Place, to: Place, at: Instant, filters: SearchFilters): List<TripProposal> {
            searches += at to filters
            gate?.await()
            lastQuota = ApiQuota(1000 - searches.size, 1000)
            return results(filters)
        }
        override suspend fun listLines(): List<TransitLine> { lineCalls++; return lines }
        override suspend fun lineStops(lineRef: String): List<LineStop> = emptyList()
        override suspend fun checkRide(lineRef: String, board: LineStop, alight: LineStop, at: Instant): RideCheck =
            RideCheck.Impossible("non utilisé")
    }

    private class MemoryRepository(var stored: List<Journey> = emptyList()) : JourneyRepository {
        override suspend fun load() = stored
        override suspend fun save(journeys: List<Journey>) { stored = journeys }
    }

    private val search = FakeSearch()
    private val repo = MemoryRepository()
    private fun vm(request: JourneyRequest = JourneyRequest(JourneyRole.OUTBOUND)) =
        NewJourneyViewModel(search, JourneyStore(repo), clock, request)

    private val main = UnconfinedTestDispatcher()
    @Before fun setUp() = Dispatchers.setMain(main)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun NewJourneyViewModel.withPlaces() = apply {
        selectPlace(End.ORIGIN, home)
        selectPlace(End.DESTINATION, work)
    }

    @Test
    fun `recherche de lieu - un appel, resultats proposes`() {
        val vm = vm()
        vm.setQuery(End.ORIGIN, "Taverny")
        vm.searchPlaces(End.ORIGIN)
        assertEquals(listOf("Taverny"), search.places)
        val place = vm.state.value.origin.results.single()
        vm.selectPlace(End.ORIGIN, place)
        vm.selectPlace(End.DESTINATION, work)
        assertTrue(vm.state.value.canGenerate)
        // Nouvelle recherche sur un champ déjà rempli : le lieu choisi reste valable.
        vm.searchPlaces(End.ORIGIN)
        assertEquals("Taverny", vm.state.value.origin.selected?.name)
        assertTrue(vm.state.value.canGenerate)
    }

    @Test
    fun `recherche pendant la frappe - un seul appel apres la pause, a partir de 3 caracteres`() {
        val vm = vm()
        vm.setQuery(End.ORIGIN, "Ta")
        main.scheduler.advanceTimeBy(TYPING_PAUSE + 1)
        assertTrue(search.places.isEmpty())                       // trop court : aucun appel
        vm.setQuery(End.ORIGIN, "Tav")
        main.scheduler.advanceTimeBy(TYPING_PAUSE - 100)
        vm.setQuery(End.ORIGIN, "Tave")                            // frappe avant la fin de la pause : 1re recherche annulée
        main.scheduler.advanceTimeBy(TYPING_PAUSE - 1)
        assertTrue(search.places.isEmpty())
        main.scheduler.advanceTimeBy(2)
        main.scheduler.runCurrent()
        assertEquals(listOf("Tave"), search.places)
        assertFalse(vm.state.value.origin.loading)
        assertEquals(1, vm.state.value.origin.results.size)
    }

    @Test
    fun `recherche de lieu - 5 resultats au plus, aucun resultat signale sans erreur`() {
        val vm = vm()
        search.placeCount = 9
        vm.setQuery(End.ORIGIN, "gare")
        vm.searchPlaces(End.ORIGIN)                                // touche « Rechercher » : tout de suite
        assertEquals(MAX_PLACES, vm.state.value.origin.results.size)
        search.placeCount = 0
        vm.setQuery(End.ORIGIN, "zzzz")
        vm.searchPlaces(End.ORIGIN)
        assertTrue(vm.state.value.origin.noResult)
        assertNull(vm.state.value.error)
        main.scheduler.advanceUntilIdle()
        assertEquals(listOf("gare", "zzzz"), search.places)        // les recherches en attente ont été remplacées
    }

    @Test
    fun `choisir un lieu annule la recherche en attente et vide les resultats`() {
        val vm = vm()
        vm.setQuery(End.ORIGIN, "Domi")
        vm.selectPlace(End.ORIGIN, home)
        main.scheduler.advanceUntilIdle()
        assertTrue(search.places.isEmpty())
        assertEquals(home, vm.state.value.origin.selected)
        // Le texte du lieu choisi ne relance pas de recherche.
        vm.setQuery(End.ORIGIN, home.name)
        main.scheduler.advanceUntilIdle()
        assertTrue(search.places.isEmpty())
    }

    @Test
    fun `generation - prochain jour de semaine, rien de coche d'office, quota affiche`() {
        search.results = { listOf(proposal("a", "H", "D"), proposal("b", "H", "C", "M14"), proposal("c", "H"), proposal("d", "H", "B")) }
        val vm = vm().withPlaces()
        vm.generate()
        assertEquals(Instant.parse("2026-11-09T07:00:00Z"), search.searches.single().first)   // lundi 08:00 à Paris
        assertEquals(4, vm.state.value.proposals.size)
        assertTrue(vm.state.value.selectedIds.isEmpty())
        assertFalse(vm.state.value.canSave)
        assertEquals(999, vm.state.value.quota?.remainingToday)
    }

    @Test
    fun `meme recherche - bouton desactive jusqu'a un changement de filtre, de lieu ou d'heure`() {
        search.results = { listOf(proposal("a", "H", "D")) }
        val vm = vm().withPlaces()
        vm.generate()
        assertTrue(vm.state.value.sameAsLastSearch)
        assertFalse(vm.state.value.canGenerate)
        vm.generate()
        assertEquals(1, search.searches.size)   // aucun appel pour rien

        vm.toggleMode(TransitMode.TRAM)
        assertTrue(vm.state.value.canGenerate)
        vm.toggleMode(TransitMode.TRAM)   // filtre rétabli : c'est de nouveau la même recherche
        assertFalse(vm.state.value.canGenerate)

        vm.setTime(LocalTime.of(9, 0))
        assertTrue(vm.state.value.canGenerate)
        vm.generate()
        vm.selectPlace(End.DESTINATION, home)
        assertTrue(vm.state.value.canGenerate)
        assertEquals(2, search.searches.size)
    }

    @Test
    fun `filtres - familles et lignes transmises a la recherche suivante, resultats fusionnes`() {
        search.results = { f ->
            if ("STIF:Line::D:" in f.excludedLineRefs) listOf(proposal("a", "H", "D"), proposal("e", "H", "C")) else listOf(proposal("a", "H", "D"))
        }
        val vm = vm().withPlaces()
        vm.generate()
        vm.toggle("a")
        // Changer un filtre ne lance aucun appel : il s'applique à la prochaine recherche.
        vm.toggleMode(TransitMode.TRAM)
        vm.toggleMode(TransitMode.METRO)
        vm.toggleLine(search.lines[0])
        assertEquals(1, search.searches.size)
        vm.generate()
        assertEquals(SearchFilters(setOf(TransitMode.TRAM, TransitMode.METRO), setOf("STIF:Line::D:")), search.searches.last().second)
        assertEquals(listOf("a", "e"), vm.state.value.proposals.map { it.option.id })   // pas de doublon
        assertEquals(setOf("a"), vm.state.value.selectedIds)   // sélection conservée, la nouvelle n'est pas cochée
        // Rétablir : un second appui retire le filtre ; « Tout rétablir » vide tout.
        vm.toggleMode(TransitMode.TRAM)
        assertEquals(setOf(TransitMode.METRO), vm.state.value.filters.excludedModes)
        vm.clearFilters()
        assertTrue(vm.state.value.filters.isEmpty)
    }

    @Test
    fun `filtres - ligne a plusieurs references exclue et retablie en bloc`() {
        val vm = vm()
        val ter = search.lines[1]
        vm.toggleLine(ter)
        assertEquals(ter.refs, vm.state.value.filters.excludedLineRefs)
        vm.toggleLine(ter)
        assertTrue(vm.state.value.filters.excludedLineRefs.isEmpty())
    }

    @Test
    fun `filtres trop stricts - message, aucune proposition`() {
        search.results = { emptyList() }
        val vm = vm().withPlaces()
        TransitMode.entries.forEach(vm::toggleMode)
        vm.generate()
        assertEquals("Aucune proposition avec ces filtres.", vm.state.value.error)
    }

    @Test
    fun `liste des lignes - chargee a la demande, une seule fois`() {
        val vm = vm()
        assertNull(vm.state.value.lines)
        vm.loadLines()
        vm.loadLines()
        assertEquals(1, search.lineCalls)
        assertEquals(search.lines, vm.state.value.lines)
    }

    @Test
    fun `pas d'appel en double pendant un appel en cours`() {
        search.gate = CompletableDeferred()
        search.results = { listOf(proposal("a", "H")) }
        val vm = vm().withPlaces()
        vm.generate()
        assertTrue(vm.state.value.busy)
        vm.generate()
        vm.loadLines()
        assertEquals(1, search.searches.size)
        assertEquals(0, search.lineCalls)
        search.gate!!.complete(Unit)
        assertFalse(vm.state.value.busy)
    }

    @Test
    fun `creation de l'aller - id et nom de role, options cochees, lieux`() {
        search.results = { listOf(proposal("a", "H", "D"), proposal("b", "H", "C")) }
        val vm = vm().withPlaces()
        vm.generate()
        vm.toggle("a")   // seule a est cochée
        vm.save()
        assertTrue(vm.state.value.saved)
        val journey = repo.stored.single()
        assertEquals("aller", journey.id)
        assertEquals("Aller", journey.name)
        assertEquals(listOf("a"), journey.options.map { it.id })
        assertEquals(JourneyPlace("Domicile", 2.22, 49.02), journey.origin)
        assertEquals(JourneyPlace("Travail", 2.35, 48.92), journey.destination)
    }

    @Test
    fun `changer de lieu ou d'heure efface les propositions`() {
        search.results = { listOf(proposal("a", "H")) }
        val vm = vm().withPlaces()
        vm.generate()
        vm.setTime(LocalTime.of(9, 0))
        assertTrue(vm.state.value.proposals.isEmpty())
        assertFalse(vm.state.value.canSave)
    }

    @Test
    fun `erreur de l'API - message affiche, formulaire utilisable`() {
        val failing = object : TripSearchSource by search {
            override suspend fun findOptions(from: Place, to: Place, at: Instant, filters: SearchFilters): List<TripProposal> =
                throw IllegalStateException("Quota PRIM atteint (HTTP 429)")
        }
        val vm = NewJourneyViewModel(failing, JourneyStore(repo), clock, JourneyRequest(JourneyRole.OUTBOUND)).withPlaces()
        vm.generate()
        assertEquals("Quota PRIM atteint (HTTP 429)", vm.state.value.error)
        assertFalse(vm.state.value.busy)
        vm.dismissError()
        assertNull(vm.state.value.error)
    }

    private val aller = Journey(
        "aller", "Aller", listOf(proposal("a", "H", "D").option),
        JourneyPlace("Domicile", 2.22, 49.02), JourneyPlace("Travail", 2.35, 48.92),
    )

    @Test
    fun `creer le retour - lieux inverses depuis l'aller, heure du soir`() {
        val vm = vm(createRequest(JourneyRole.RETURN, listOf(aller)))
        val s = vm.state.value
        assertEquals("Travail", s.origin.selected?.name)
        assertEquals("Domicile", s.destination.selected?.name)
        assertEquals(LocalTime.of(18, 0), s.time)
        assertTrue(s.canGenerate)
    }

    @Test
    fun `aller enregistre sans retour - retour propose, lieux inverses`() {
        search.results = { listOf(proposal("a", "H", "D")) }
        val vm = vm().withPlaces().apply { generate(); toggle("a"); save() }
        val followUp = vm.state.value.followUp
        assertEquals(JourneyRole.RETURN, followUp?.role)
        assertFalse(followUp!!.addToExisting)
        assertEquals("Travail", followUp.origin?.name)
        assertEquals("Domicile", followUp.destination?.name)
    }

    @Test
    fun `retour enregistre sans aller - aller propose`() {
        search.results = { listOf(proposal("r", "D", "H")) }
        val vm = vm(JourneyRequest(JourneyRole.RETURN)).withPlaces().apply { generate(); toggle("r"); save() }
        assertEquals(JourneyRole.OUTBOUND, vm.state.value.followUp?.role)
        assertEquals("Travail", vm.state.value.followUp?.origin?.name)
    }

    @Test
    fun `autre trajet deja present ou ajout d'options - rien n'est propose`() {
        repo.stored = listOf(aller)
        search.results = { listOf(proposal("r", "D", "H")) }
        val retour = vm(createRequest(JourneyRole.RETURN, repo.stored)).apply { generate(); toggle("r"); save() }
        assertNull(retour.state.value.followUp)

        repo.stored = listOf(aller)
        search.results = { listOf(proposal("b", "H", "C")) }
        val ajout = vm(addOptionsRequest(JourneyRole.OUTBOUND, aller)).apply { generate(); toggle("b"); save() }
        assertTrue(ajout.state.value.saved)
        assertNull(ajout.state.value.followUp)
    }

    @Test
    fun `creer le retour - aller sans lieux, champs a saisir`() {
        val vm = vm(createRequest(JourneyRole.RETURN, listOf(aller.copy(origin = null, destination = null))))
        assertNull(vm.state.value.origin.selected)
        assertFalse(vm.state.value.canGenerate)
    }

    @Test
    fun `enregistrement du retour - apres l'aller, jamais de troisieme trajet`() {
        repo.stored = listOf(aller)
        search.results = { listOf(proposal("r", "D", "H")) }
        val first = vm(createRequest(JourneyRole.RETURN, repo.stored)).apply { generate(); toggle("r"); save() }
        assertTrue(first.state.value.saved)
        assertEquals(listOf("aller", "retour"), repo.stored.map { it.id })
        // Recréer le Retour le remplace.
        search.results = { listOf(proposal("r2", "C")) }
        vm(createRequest(JourneyRole.RETURN, repo.stored)).apply { generate(); toggle("r2"); save() }
        assertEquals(listOf("aller", "retour"), repo.stored.map { it.id })
        assertEquals(listOf("r2"), repo.stored[1].options.map { it.id })
    }

    @Test
    fun `ajout d'options - options connues masquees, ajout a la fin`() {
        repo.stored = listOf(aller)
        // « a2 » a un autre identifiant mais le même enchaînement que l'option « a » déjà enregistrée.
        val a2 = proposal("a", "H", "D").let { it.copy(option = it.option.copy(id = "a2")) }
        search.results = { listOf(a2, proposal("b", "H", "C")) }
        val vm = vm(addOptionsRequest(JourneyRole.OUTBOUND, aller))
        assertTrue(vm.state.value.canGenerate)   // lieux du trajet préremplis
        vm.generate()
        assertEquals(listOf("b"), vm.state.value.proposals.map { it.option.id })
        vm.toggle("b")
        vm.save()
        assertEquals(listOf("a", "b"), repo.stored.single().options.map { it.id })
        assertEquals(aller.origin, repo.stored.single().origin)
    }

    @Test
    fun `ajout d'options - tout est deja present, message`() {
        repo.stored = listOf(aller)
        search.results = { listOf(proposal("a", "H", "D")) }
        val vm = vm(addOptionsRequest(JourneyRole.OUTBOUND, aller))
        vm.generate()
        assertTrue(vm.state.value.proposals.isEmpty())
        assertEquals("Toutes les propositions trouvées sont déjà dans ce trajet.", vm.state.value.error)
    }

    @Test
    fun `ajout d'options - trajet sans lieux, lieux saisis enregistres`() {
        val sansLieux = aller.copy(origin = null, destination = null)
        repo.stored = listOf(sansLieux)
        search.results = { listOf(proposal("b", "H", "C")) }
        val vm = vm(addOptionsRequest(JourneyRole.OUTBOUND, sansLieux))
        assertFalse(vm.state.value.canGenerate)
        vm.withPlaces().generate()
        vm.toggle("b")
        vm.save()
        val saved = repo.stored.single()
        assertEquals(listOf("a", "b"), saved.options.map { it.id })
        assertEquals(JourneyPlace("Domicile", 2.22, 49.02), saved.origin)
        assertEquals(JourneyPlace("Travail", 2.35, 48.92), saved.destination)
    }
}
