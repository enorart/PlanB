package fr.enorart.planb.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.enorart.planb.core.config.JourneyRole
import fr.enorart.planb.core.config.JourneyStore
import fr.enorart.planb.core.config.byRole
import fr.enorart.planb.core.config.nextWeekday
import fr.enorart.planb.core.config.signature
import fr.enorart.planb.core.config.withAddedOptions
import fr.enorart.planb.core.config.withJourney
import fr.enorart.planb.core.model.ApiQuota
import fr.enorart.planb.core.model.Journey
import fr.enorart.planb.core.model.JourneyPlace
import fr.enorart.planb.core.model.Place
import fr.enorart.planb.core.model.SearchFilters
import fr.enorart.planb.core.model.TransitLine
import fr.enorart.planb.core.model.TransitMode
import fr.enorart.planb.core.model.TripProposal
import fr.enorart.planb.core.source.TripSearchSource
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalTime
import java.time.ZoneId

/**
 * Ce que l'écran de propositions doit produire : créer l'Aller ou le Retour, ou ajouter des options à un trajet
 * existant ([addToExisting]). Lieux préremplis si connus (sinon saisis par l'utilisateur).
 */
data class JourneyRequest(
    val role: JourneyRole,
    val addToExisting: Boolean = false,
    val origin: Place? = null,
    val destination: Place? = null,
    val time: LocalTime = role.usualTime,
    /** Signatures des options déjà présentes dans le trajet : masquées des propositions. */
    val knownSignatures: Set<String> = emptySet(),
)

enum class End { ORIGIN, DESTINATION }

/** Recherche de lieu pendant la frappe : à partir de 3 caractères, après 400 ms sans frappe ; 5 résultats au plus. */
internal const val MIN_QUERY_LENGTH = 3
internal const val TYPING_PAUSE = 400L
internal const val MAX_PLACES = 5

/** Paramètres d'une recherche de propositions : la même recherche renvoie toujours les mêmes propositions. */
data class SearchKey(val from: Place, val to: Place, val time: LocalTime, val filters: SearchFilters)

/** Saisie d'un lieu : texte, résultats de la recherche, lieu retenu. */
data class PlaceField(
    val query: String = "",
    val results: List<Place> = emptyList(),
    val selected: Place? = null,
    /** Recherche en cours pour ce champ (squelette à la place des résultats). */
    val loading: Boolean = false,
    /** La dernière recherche n'a rien trouvé. */
    val noResult: Boolean = false,
)

data class NewJourneyState(
    val request: JourneyRequest,
    val origin: PlaceField = PlaceField(),
    val destination: PlaceField = PlaceField(),
    /** Heure habituelle de départ (propositions calculées pour le prochain jour de semaine). */
    val time: LocalTime = request.time,
    /** Propositions affichées, cumulées au fil des recherches (sans doublon). */
    val proposals: List<TripProposal> = emptyList(),
    val selectedIds: Set<String> = emptySet(),
    /** Familles et lignes exclues des prochaines recherches (aucune limite). */
    val filters: SearchFilters = SearchFilters(),
    /** Lignes que l'on peut exclure une à une ; null tant qu'elles n'ont pas été chargées (1 appel, à la demande). */
    val lines: List<TransitLine>? = null,
    /** Un appel est en cours : les boutons d'appel sont désactivés (pas d'appel en double). */
    val busy: Boolean = false,
    val error: String? = null,
    val quota: ApiQuota? = null,
    val saved: Boolean = false,
    /**
     * Après l'enregistrement d'un nouveau trajet : création proposée de l'autre trajet (Retour après l'Aller, et
     * inversement), lieux inversés. Null si l'autre trajet existe déjà, ou en mode ajout d'options.
     */
    val followUp: JourneyRequest? = null,
    /** Paramètres de la dernière recherche réussie (null avant la première). */
    val lastSearch: SearchKey? = null,
) {
    fun field(end: End) = if (end == End.ORIGIN) origin else destination

    /** Paramètres de la recherche telle qu'elle serait lancée maintenant (null tant qu'un lieu manque). */
    val searchKey: SearchKey?
        get() {
            val from = origin.selected ?: return null
            val to = destination.selected ?: return null
            return SearchKey(from, to, time, filters)
        }

    /** Rien n'a changé (lieux, heure, filtres) depuis la dernière recherche : la relancer coûterait un appel pour rien. */
    val sameAsLastSearch: Boolean get() = lastSearch != null && searchKey == lastSearch

    val canGenerate: Boolean get() = !busy && searchKey != null && !sameAsLastSearch
    val canSave: Boolean get() = !busy && selectedIds.isNotEmpty()
}

/**
 * Création de l'Aller ou du Retour, ou ajout d'options à un trajet existant :
 * départ → arrivée → propositions Navitia → choix des options → enregistrement.
 * Les lieux sont cherchés pendant la frappe, après une courte pause (1 appel par pause, à partir de
 * [MIN_QUERY_LENGTH] caractères) ; les autres appels sont déclenchés par un bouton (quota de 1 000 requêtes par jour).
 */
class NewJourneyViewModel(
    private val tripSearch: TripSearchSource,
    private val store: JourneyStore,
    private val clock: Clock,
    request: JourneyRequest,
    private val zone: ZoneId = ZoneId.of("Europe/Paris"),
) : ViewModel() {

    private val _state = MutableStateFlow(
        NewJourneyState(
            request = request,
            origin = request.origin?.let { PlaceField(it.name, selected = it) } ?: PlaceField(),
            destination = request.destination?.let { PlaceField(it.name, selected = it) } ?: PlaceField(),
        ),
    )
    val state: StateFlow<NewJourneyState> = _state.asStateFlow()

    /** Recherches de lieux en attente ou en cours, une par champ (la frappe suivante annule la précédente). */
    private val placeSearches = mutableMapOf<End, Job>()

    /** Texte saisi : recherche lancée après [TYPING_PAUSE] sans frappe, si le texte est assez long. */
    fun setQuery(end: End, query: String) {
        updateField(end) { it.copy(query = query) }
        placeSearches.remove(end)?.cancel()
        val text = query.trim()
        if (text.length < MIN_QUERY_LENGTH || text == _state.value.field(end).selected?.name) {
            updateField(end) { it.copy(results = emptyList(), loading = false, noResult = false) }
            return
        }
        placeSearches[end] = viewModelScope.launch {
            delay(TYPING_PAUSE)
            runPlaceSearch(end, text)
        }
    }

    fun setTime(time: LocalTime) = _state.update { it.copy(time = time).withoutProposals() }

    /** Recherche de lieux immédiate (touche « Rechercher » du clavier), 1 appel. */
    fun searchPlaces(end: End) {
        val query = _state.value.field(end).query.trim()
        if (query.isEmpty()) return
        placeSearches.remove(end)?.cancel()
        placeSearches[end] = viewModelScope.launch { runPlaceSearch(end, query) }
    }

    /** Lieux trouvés, [MAX_PLACES] au plus ; le lieu déjà choisi reste valable tant qu'un autre n'est pas sélectionné. */
    private suspend fun runPlaceSearch(end: End, query: String) {
        updateField(end) { it.copy(loading = true, noResult = false) }
        val error = apiErrorOf {
            val places = tripSearch.searchPlaces(query).take(MAX_PLACES)
            updateField(end) { it.copy(results = places, noResult = places.isEmpty()) }
        }
        updateField(end) { it.copy(loading = false) }
        _state.update { it.copy(error = error ?: it.error, quota = tripSearch.lastQuota ?: it.quota) }
    }

    fun selectPlace(end: End, place: Place) {
        placeSearches.remove(end)?.cancel()
        updateField(end) { PlaceField(query = place.name, results = emptyList(), selected = place) }
        _state.update { it.withoutProposals() }
    }

    /** Génère des propositions (1 appel) et les ajoute à celles déjà affichées. */
    fun generate() {
        val s = _state.value
        if (!s.canGenerate) return
        val key = s.searchKey ?: return
        call {
            val at = nextWeekday(key.time, clock.instant(), zone)
            val found = tripSearch.findOptions(key.from, key.to, at, key.filters)
            // En mode ajout, les options déjà présentes dans le trajet ne sont pas reproposées.
            val fresh = found.filter { it.option.signature !in s.request.knownSignatures }
            _state.update { current ->
                val known = current.proposals.map { it.option.id }.toSet()
                val added = fresh.filter { it.option.id !in known }
                val first = current.proposals.isEmpty()
                current.copy(
                    lastSearch = key,
                    // Rien n'est coché d'office : l'utilisateur choisit ses options.
                    proposals = current.proposals + added,
                    error = when {
                        added.isNotEmpty() -> null
                        found.isNotEmpty() && fresh.isEmpty() -> "Toutes les propositions trouvées sont déjà dans ce trajet."
                        found.isEmpty() && !s.filters.isEmpty -> "Aucune proposition avec ces filtres."
                        first -> "Aucune proposition en train, RER, métro ou tram à cette heure."
                        else -> "Aucune nouvelle proposition."
                    },
                )
            }
        }
    }

    /** Exclut ou rétablit toute une famille (trains, RER, métros, trams) pour les prochaines recherches. */
    fun toggleMode(mode: TransitMode) = _state.update {
        val modes = it.filters.excludedModes
        it.copy(filters = it.filters.copy(excludedModes = if (mode in modes) modes - mode else modes + mode))
    }

    /** Exclut ou rétablit une ligne (toutes ses références) pour les prochaines recherches. */
    fun toggleLine(line: TransitLine) = _state.update {
        val refs = it.filters.excludedLineRefs
        val excluded = line.refs.all { ref -> ref in refs }
        it.copy(filters = it.filters.copy(excludedLineRefs = if (excluded) refs - line.refs else refs + line.refs))
    }

    fun clearFilters() = _state.update { it.copy(filters = SearchFilters()) }

    /** Charge la liste des lignes à exclure (1 appel, une seule fois par écran). */
    fun loadLines() {
        if (_state.value.lines != null) return
        call {
            val lines = tripSearch.listLines()
            _state.update { it.copy(lines = lines) }
        }
    }

    fun toggle(optionId: String) = _state.update {
        it.copy(selectedIds = if (optionId in it.selectedIds) it.selectedIds - optionId else it.selectedIds + optionId)
    }

    /**
     * Enregistre les options cochées, dans l'ordre affiché : nouveau trajet (remplace un éventuel trajet du même
     * rôle, il n'y en a donc jamais plus de deux), ou ajout à la fin des options du trajet existant.
     */
    fun save() {
        val s = _state.value
        if (!s.canSave) return
        val role = s.request.role
        val options = s.proposals.filter { it.option.id in s.selectedIds }.map { it.option }
        val origin = s.origin.selected?.toJourneyPlace()
        val destination = s.destination.selected?.toJourneyPlace()
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            var followUp: JourneyRequest? = null
            store.update { journeys ->
                val existing = journeys.byRole(role)
                val journey = if (s.request.addToExisting && existing != null) {
                    // Les lieux saisis complètent un trajet qui n'en avait pas (permet ensuite « Créer le retour »).
                    existing.withAddedOptions(options).copy(
                        origin = existing.origin ?: origin,
                        destination = existing.destination ?: destination,
                    )
                } else {
                    Journey(id = role.id, name = role.label, options = options, origin = origin, destination = destination)
                }
                val updated = journeys.withJourney(journey)
                if (!s.request.addToExisting && updated.byRole(role.opposite) == null) {
                    followUp = createRequest(role.opposite, updated)
                }
                updated
            }
            _state.update { it.copy(busy = false, saved = true, followUp = followUp) }
        }
    }

    fun dismissError() = _state.update { it.copy(error = null) }

    /** Exécute un appel réseau : un seul à la fois, erreurs affichées, quota mis à jour. */
    private fun call(block: suspend () -> Unit) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val error = apiErrorOf(block)
            _state.update { it.copy(busy = false, error = error ?: it.error, quota = tripSearch.lastQuota ?: it.quota) }
        }
    }

    private fun updateField(end: End, change: (PlaceField) -> PlaceField) = _state.update {
        if (end == End.ORIGIN) it.copy(origin = change(it.origin)) else it.copy(destination = change(it.destination))
    }

    /** Les propositions dépendent des lieux et de l'heure : elles sont effacées quand ceux-ci changent. */
    private fun NewJourneyState.withoutProposals() = copy(proposals = emptyList(), selectedIds = emptySet())

    private fun Place.toJourneyPlace() = JourneyPlace(name, lon, lat)
}

/** Lieu enregistré → lieu de recherche (préremplissage). */
fun JourneyPlace.toPlace() = Place(id = "", name = name, kind = Place.Kind.OTHER, lon = lon, lat = lat)
