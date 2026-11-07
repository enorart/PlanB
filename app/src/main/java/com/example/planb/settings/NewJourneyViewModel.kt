package com.example.planb.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.config.JourneyStore
import com.example.core.config.nextWeekday
import com.example.core.model.ApiQuota
import com.example.core.model.Journey
import com.example.core.model.JourneyPlace
import com.example.core.model.Place
import com.example.core.model.Segment
import com.example.core.model.TripProposal
import com.example.core.source.TripSearchSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException

/** Préremplissage du formulaire (« Créer le retour » : lieux inversés). */
data class NewJourneyPrefill(
    val name: String,
    val origin: Place,
    val destination: Place,
    val time: LocalTime,
)

enum class End { ORIGIN, DESTINATION }

/** Saisie d'un lieu : texte, résultats de la recherche, lieu retenu. */
data class PlaceField(
    val query: String = "",
    val results: List<Place> = emptyList(),
    val selected: Place? = null,
)

data class NewJourneyState(
    val name: String = "",
    /** L'utilisateur a saisi un nom : il n'est plus proposé automatiquement. */
    val nameEdited: Boolean = false,
    val origin: PlaceField = PlaceField(),
    val destination: PlaceField = PlaceField(),
    /** Heure habituelle de départ (propositions calculées pour le prochain jour de semaine). */
    val time: LocalTime = LocalTime.of(8, 0),
    /** Propositions affichées, cumulées au fil des recherches (sans doublon). */
    val proposals: List<TripProposal> = emptyList(),
    val selectedIds: Set<String> = emptySet(),
    /** Lignes exclues des recherches (identifiant → libellé). */
    val excludedLines: Map<String, String> = emptyMap(),
    /** Un appel est en cours : les boutons d'appel sont désactivés (pas d'appel en double). */
    val busy: Boolean = false,
    val error: String? = null,
    val quota: ApiQuota? = null,
    val saved: Boolean = false,
) {
    fun field(end: End) = if (end == End.ORIGIN) origin else destination
    val canGenerate: Boolean get() = !busy && origin.selected != null && destination.selected != null
    val canSave: Boolean get() = !busy && selectedIds.isNotEmpty()
}

/**
 * Création d'un déplacement : départ → arrivée → propositions Navitia → choix des options → enregistrement.
 * Chaque appel à l'API est déclenché par un bouton (quota de 1 000 requêtes par jour).
 */
class NewJourneyViewModel(
    private val tripSearch: TripSearchSource,
    private val store: JourneyStore,
    private val clock: Clock,
    prefill: NewJourneyPrefill? = null,
    private val zone: ZoneId = ZoneId.of("Europe/Paris"),
) : ViewModel() {

    private val _state = MutableStateFlow(
        if (prefill == null) NewJourneyState()
        else NewJourneyState(
            name = prefill.name,
            nameEdited = true,
            origin = PlaceField(prefill.origin.name, selected = prefill.origin),
            destination = PlaceField(prefill.destination.name, selected = prefill.destination),
            time = prefill.time,
        ),
    )
    val state: StateFlow<NewJourneyState> = _state.asStateFlow()

    fun setName(name: String) = _state.update { it.copy(name = name, nameEdited = true) }

    fun setQuery(end: End, query: String) = updateField(end) { it.copy(query = query) }

    fun setTime(time: LocalTime) = _state.update { it.copy(time = time).withoutProposals() }

    /** Recherche de lieux (1 appel). */
    fun searchPlaces(end: End) {
        val query = _state.value.field(end).query.trim()
        if (query.isEmpty()) return
        call {
            val places = tripSearch.searchPlaces(query)
            // Le lieu déjà choisi reste valable tant qu'un autre n'est pas sélectionné.
            updateField(end) { it.copy(results = places) }
            if (places.isEmpty()) _state.update { it.copy(error = "Aucun lieu trouvé pour « $query ».") }
        }
    }

    fun selectPlace(end: End, place: Place) {
        updateField(end) { PlaceField(query = place.name, results = emptyList(), selected = place) }
        _state.update { s ->
            val name = if (s.nameEdited) s.name else listOfNotNull(s.origin.selected?.name, s.destination.selected?.name).joinToString(" → ")
            s.copy(name = name).withoutProposals()
        }
    }

    /** Génère des propositions (1 appel) et les ajoute à celles déjà affichées. */
    fun generate() {
        val s = _state.value
        val from = s.origin.selected ?: return
        val to = s.destination.selected ?: return
        call {
            val at = nextWeekday(s.time, clock.instant(), zone)
            val found = tripSearch.findOptions(from, to, at, s.excludedLines.keys)
            _state.update { current ->
                val known = current.proposals.map { it.option.id }.toSet()
                val added = found.filter { it.option.id !in known }
                val first = current.proposals.isEmpty()
                current.copy(
                    proposals = current.proposals + added,
                    // Première recherche : les 3 premières propositions sont cochées.
                    selectedIds = if (first) added.take(3).map { it.option.id }.toSet() else current.selectedIds,
                    error = when {
                        added.isNotEmpty() -> null
                        first -> "Aucune proposition en train, RER, métro ou tram à cette heure."
                        else -> "Aucune nouvelle proposition."
                    },
                )
            }
        }
    }

    /** « Autre itinéraire » : exclut une ligne et relance une recherche. */
    fun excludeLine(lineRef: String, label: String) {
        if (_state.value.busy || lineRef in _state.value.excludedLines) return
        _state.update { it.copy(excludedLines = it.excludedLines + (lineRef to label)) }
        generate()
    }

    /** Retire une exclusion (prise en compte à la prochaine recherche, sans appel immédiat). */
    fun restoreLine(lineRef: String) = _state.update { it.copy(excludedLines = it.excludedLines - lineRef) }

    fun toggle(optionId: String) = _state.update {
        it.copy(selectedIds = if (optionId in it.selectedIds) it.selectedIds - optionId else it.selectedIds + optionId)
    }

    /** Enregistre le déplacement avec les options cochées, dans l'ordre affiché. */
    fun save() {
        val s = _state.value
        if (!s.canSave) return
        val journey = Journey(
            id = UUID.randomUUID().toString(),
            name = s.name.trim().ifEmpty { "Mon trajet" },
            options = s.proposals.filter { it.option.id in s.selectedIds }.map { it.option },
            origin = s.origin.selected?.toJourneyPlace(),
            destination = s.destination.selected?.toJourneyPlace(),
        )
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            store.update { it + journey }
            _state.update { it.copy(busy = false, saved = true) }
        }
    }

    fun dismissError() = _state.update { it.copy(error = null) }

    /** Exécute un appel réseau : un seul à la fois, erreurs affichées, quota mis à jour. */
    private fun call(block: suspend () -> Unit) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(error = e.message ?: "Erreur inconnue") }
            } finally {
                _state.update { it.copy(busy = false, quota = tripSearch.lastQuota ?: it.quota) }
            }
        }
    }

    private fun updateField(end: End, change: (PlaceField) -> PlaceField) = _state.update {
        if (end == End.ORIGIN) it.copy(origin = change(it.origin)) else it.copy(destination = change(it.destination))
    }

    /** Les propositions dépendent des lieux et de l'heure : elles sont effacées quand ceux-ci changent. */
    private fun NewJourneyState.withoutProposals() = copy(proposals = emptyList(), selectedIds = emptySet())

    private fun Place.toJourneyPlace() = JourneyPlace(name, lon, lat)
}

/** Lignes d'une proposition, pour les puces « Exclure … » (identifiant → libellé). */
fun TripProposal.lines(): List<Pair<String, String>> =
    option.segments.filterIsInstance<Segment.Ride>().map { it.lineRef to it.lineLabel }.distinct()

/** Lieu enregistré → lieu de recherche (pour « Créer le retour »). */
fun JourneyPlace.toPlace() = Place(id = "", name = name, kind = Place.Kind.OTHER, lon = lon, lat = lat)
