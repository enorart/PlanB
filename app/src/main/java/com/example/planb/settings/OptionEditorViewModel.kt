package com.example.planb.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.config.JourneyRole
import com.example.core.config.JourneyStore
import com.example.core.config.autoName
import com.example.core.config.nextWeekday
import com.example.core.config.normalized
import com.example.core.config.signature
import com.example.core.config.withFallbackHeadway
import com.example.core.config.withRideAdded
import com.example.core.config.withSegment
import com.example.core.config.withTransferMargin
import com.example.core.config.withWalk
import com.example.core.config.withoutSegment
import com.example.core.model.ApiQuota
import com.example.core.model.Journey
import com.example.core.model.LineStop
import com.example.core.model.RideCheck
import com.example.core.model.RouteOption
import com.example.core.model.Segment
import com.example.core.model.TransitLine
import com.example.core.source.TripSearchSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException

/** État de vérification d'un trajet en transport. */
sealed interface RideStatus {
    /** Trajet déjà enregistré et non modifié : considéré comme valable, sans appel. */
    data object Trusted : RideStatus
    /** Trajet ajouté ou modifié, pas encore vérifié. */
    data object Unchecked : RideStatus
    /** Vérifié : horaires d'exemple (prochain jour de semaine, heure habituelle). */
    data class Ok(val departure: Instant, val arrival: Instant, val wait: Duration?) : RideStatus
    data class Impossible(val reason: String) : RideStatus
}

/** Un segment du brouillon et son état de vérification (toujours [RideStatus.Trusted] pour une marche). */
data class EditorSegment(val segment: Segment, val status: RideStatus = RideStatus.Trusted)

/** Choix en cours d'un trajet : ligne, puis gare de montée, puis gare de descente. */
data class RidePicker(
    /** Index du trajet modifié ; null pour un ajout. */
    val replaceIndex: Int?,
    val line: TransitLine? = null,
    val board: LineStop? = null,
    val alight: LineStop? = null,
) {
    val complete: Boolean get() = line != null && board != null && alight != null && board.stopRef != alight.stopRef
}

data class OptionEditorState(
    val loaded: Boolean = false,
    val isNew: Boolean = true,
    val journeyName: String = "",
    val segments: List<EditorSegment> = emptyList(),
    val name: String = "",
    /** L'utilisateur a saisi un nom : il n'est plus calculé à partir des lignes. */
    val nameEdited: Boolean = false,
    val picker: RidePicker? = null,
    /** Lignes proposées (chargées à la demande, 1 appel). */
    val lines: List<TransitLine>? = null,
    /** Gares par ligne (clé : première référence de la ligne), 1 appel par ligne. */
    val stopsByLine: Map<String, List<LineStop>> = emptyMap(),
    val busy: Boolean = false,
    val error: String? = null,
    val quota: ApiQuota? = null,
    val saved: Boolean = false,
) {
    val option: RouteOption get() = RouteOption("", name, segments.map { it.segment })
    val rides: List<Segment.Ride> get() = segments.mapNotNull { it.segment as? Segment.Ride }
    /** Trajets qui demanderont un appel à la prochaine vérification. */
    val pendingChecks: Int get() = segments.count { it.status is RideStatus.Unchecked || it.status is RideStatus.Impossible }
    val canSave: Boolean
        get() = loaded && !busy && picker == null && rides.isNotEmpty() &&
            segments.all { it.status is RideStatus.Trusted || it.status is RideStatus.Ok }

    fun stopsOf(line: TransitLine?): List<LineStop>? = line?.let { stopsByLine[it.refs.first()] }
}

/**
 * Éditeur d'une option : création à la main ou modification de n'importe quelle option (y compris Navitia).
 * Chaque trajet ajouté ou modifié est vérifié par le calculateur (1 appel : une ligne, sans changement) ;
 * l'enregistrement est bloqué tant qu'un trajet n'est pas vérifié ou est impossible.
 */
class OptionEditorViewModel(
    private val tripSearch: TripSearchSource,
    private val store: JourneyStore,
    private val clock: Clock,
    private val journeyId: String,
    private val optionId: String?,
    private val zone: ZoneId = ZoneId.of("Europe/Paris"),
) : ViewModel() {

    private val _state = MutableStateFlow(OptionEditorState())
    val state: StateFlow<OptionEditorState> = _state.asStateFlow()

    private var journey: Journey? = null

    /** Gares déjà vues (choisies ou chargées), pour vérifier un trajet sans recharger sa ligne. */
    private val knownStops = mutableMapOf<String, LineStop>()

    init {
        viewModelScope.launch {
            val found = store.load().firstOrNull { it.id == journeyId }
            journey = found
            val existing = found?.options?.firstOrNull { it.id == optionId }
            val option = (existing ?: RouteOption("", "", emptyList())).normalized(found?.origin?.name, found?.destination?.name)
            _state.update {
                it.copy(
                    loaded = found != null,
                    isNew = existing == null,
                    journeyName = found?.name.orEmpty(),
                    segments = option.segments.map { s -> EditorSegment(s) },
                    name = existing?.name.orEmpty(),
                    nameEdited = existing != null && existing.name != existing.autoName(),
                    error = if (found == null) "Trajet introuvable." else null,
                )
            }
        }
    }

    fun setName(name: String) = _state.update { it.copy(name = name, nameEdited = name.isNotBlank()) }

    // --- Réglages (sans appel) ----------------------------------------------------------------------------------

    fun setWalk(index: Int, duration: Duration) = editOption { it.withWalk(index, duration) }
    fun setTransferMargin(index: Int, margin: Duration) = editOption { it.withTransferMargin(index, margin) }
    fun setFallbackHeadway(index: Int, headway: Duration) = editOption { it.withFallbackHeadway(index, headway) }

    /** Retire un segment (un trajet retiré entre deux marches laisse une seule marche). */
    fun removeSegment(index: Int) = restructure { it.withoutSegment(index) }

    // --- Choix d'un trajet --------------------------------------------------------------------------------------

    fun startAddRide() {
        _state.update { it.copy(picker = RidePicker(replaceIndex = null), error = null) }
        loadLines()
    }

    fun startEditRide(index: Int) {
        val ride = _state.value.segments.getOrNull(index)?.segment as? Segment.Ride ?: return
        _state.update { it.copy(picker = RidePicker(replaceIndex = index), error = null) }
        call {
            val lines = _state.value.lines ?: tripSearch.listLines().also { l -> _state.update { it.copy(lines = l) } }
            val line = lines.firstOrNull { ride.lineRef in it.refs } ?: return@call
            val stops = stopsFor(line)
            _state.update {
                it.copy(
                    picker = it.picker?.copy(
                        line = line,
                        board = stops.firstOrNull { s -> s.stopRef == ride.boardStopRef },
                        alight = stops.firstOrNull { s -> s.stopRef == ride.alightStopRef },
                    ),
                )
            }
        }
    }

    /** Ligne choisie : ses gares sont chargées (1 appel, une fois par ligne) ; montée proposée = gare où l'on est. */
    fun pickLine(line: TransitLine) {
        _state.update { it.copy(picker = it.picker?.copy(line = line, board = null, alight = null)) }
        call {
            val stops = stopsFor(line)
            val picker = _state.value.picker ?: return@call
            val previous = previousRide(picker.replaceIndex)
            val board = previous?.let { p -> stops.firstOrNull { it.stopRef == p.alightStopRef || it.name == p.alightLabel } }
            _state.update { it.copy(picker = it.picker?.copy(board = board)) }
        }
    }

    fun pickBoard(stop: LineStop?) = _state.update { it.copy(picker = it.picker?.copy(board = stop)) }
    fun pickAlight(stop: LineStop?) = _state.update { it.copy(picker = it.picker?.copy(alight = stop)) }
    fun cancelLine() = _state.update { it.copy(picker = it.picker?.copy(line = null, board = null, alight = null)) }
    fun cancelPicker() = _state.update { it.copy(picker = null) }

    /** Valide le choix : le trajet est placé dans le brouillon puis vérifié aussitôt (1 appel). */
    fun confirmPicker() {
        val s = _state.value
        val picker = s.picker ?: return
        if (!picker.complete || s.busy) return
        val line = picker.line!!
        val board = picker.board!!
        val alight = picker.alight!!
        val replaced = picker.replaceIndex?.let { s.segments[it].segment as? Segment.Ride }
        val ride = Segment.Ride(
            lineRef = line.refs.first(),
            lineLabel = line.label,
            boardStopRef = board.stopRef,
            alightStopRef = alight.stopRef,
            boardLabel = board.name,
            alightLabel = alight.name,
            typicalRide = replaced?.typicalRide ?: Duration.ZERO,
            transferMargin = replaced?.transferMargin ?: DEFAULT_TRANSFER_MARGIN,
            fallbackHeadway = replaced?.fallbackHeadway,
        )
        knownStops += listOf(board, alight).associateBy { it.stopRef }
        val index = picker.replaceIndex
        val option = if (index != null) s.option.withSegment(index, ride) else s.option.withRideAdded(ride)
        _state.update { it.copy(picker = null) }
        restructure(markUnchecked = ride) { option }
        verify(all = false)
    }

    // --- Vérification -------------------------------------------------------------------------------------------

    /**
     * Vérifie les trajets dans l'ordre : le trajet `i` est cherché à partir de « arrivée du trajet précédent
     * (arrondie à la minute) + marge », le premier à l'heure habituelle du trajet, le prochain jour de semaine.
     * [all] = false : seuls les trajets non vérifiés sont appelés (1 appel chacun).
     */
    fun verify(all: Boolean) {
        call {
            var readyAt: Instant = firstDeparture()
            var previousArrival: Instant? = null
            val count = _state.value.segments.size
            for (i in 0 until count) {
                val item = _state.value.segments[i]
                val ride = item.segment as? Segment.Ride ?: continue
                val at = previousArrival?.let { it.truncatedTo(ChronoUnit.MINUTES) + ride.transferMargin } ?: readyAt
                val needsCall = all || item.status is RideStatus.Unchecked || item.status is RideStatus.Impossible
                if (!needsCall) {
                    previousArrival = (item.status as? RideStatus.Ok)?.arrival
                    if (previousArrival == null) readyAt = firstDeparture()
                    continue
                }
                val board = stopFor(ride.lineRef, ride.boardStopRef, ride.boardLabel)
                val alight = stopFor(ride.lineRef, ride.alightStopRef, ride.alightLabel)
                if (board == null || alight == null) {
                    setStatus(i, RideStatus.Impossible("Gares introuvables sur cette ligne."))
                    previousArrival = null
                    continue
                }
                when (val check = tripSearch.checkRide(ride.lineRef, board, alight, at)) {
                    is RideCheck.Ok -> {
                        // Le calculateur donne la durée, les libellés et le filtre de direction ; les réglages restent.
                        val checked = check.ride.copy(
                            transferMargin = ride.transferMargin,
                            fallbackHeadway = ride.fallbackHeadway ?: check.ride.fallbackHeadway,
                        )
                        val wait = previousArrival?.let { Duration.between(at, check.departure).takeIf { w -> !w.isNegative } }
                        _state.update { st ->
                            st.copy(segments = st.segments.toMutableList().also { it[i] = EditorSegment(checked, RideStatus.Ok(check.departure, check.arrival, wait)) })
                        }
                        previousArrival = check.arrival
                    }
                    is RideCheck.Impossible -> {
                        setStatus(i, RideStatus.Impossible(check.reason))
                        previousArrival = null
                    }
                }
            }
            _state.update { it.copy(segments = renamedWalks(it.segments)) }
        }
    }

    // --- Enregistrement -----------------------------------------------------------------------------------------

    fun save() {
        val s = _state.value
        if (!s.canSave) return
        val j = journey ?: return
        val base = s.option.normalized(j.origin?.name, j.destination?.name)
        val name = s.name.trim().ifEmpty { base.autoName() }
        val id = optionId ?: UUID.nameUUIDFromBytes(base.signature.toByteArray(Charsets.UTF_8)).toString()
        val option = base.copy(id = id, name = name)
        val duplicate = j.options.any { it.id != optionId && it.signature == option.signature }
        if (duplicate) {
            _state.update { it.copy(error = "Une option avec le même enchaînement existe déjà dans ce trajet.") }
            return
        }
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            store.update { list ->
                list.map { journey ->
                    if (journey.id != journeyId) journey
                    else if (optionId == null) journey.copy(options = journey.options + option)
                    else journey.copy(options = journey.options.map { if (it.id == optionId) option else it })
                }
            }
            _state.update { it.copy(busy = false, saved = true) }
        }
    }

    fun dismissError() = _state.update { it.copy(error = null) }

    // --- Interne ------------------------------------------------------------------------------------------------

    private fun loadLines() {
        if (_state.value.lines != null) return
        call {
            val lines = tripSearch.listLines()
            _state.update { it.copy(lines = lines) }
        }
    }

    private suspend fun stopsFor(line: TransitLine): List<LineStop> {
        _state.value.stopsOf(line)?.let { return it }
        val stops = tripSearch.lineStops(line.refs.first())
        knownStops += stops.associateBy { it.stopRef }
        _state.update { it.copy(stopsByLine = it.stopsByLine + (line.refs.first() to stops)) }
        return stops
    }

    /** Gare d'un trajet du brouillon : déjà connue, sinon gares de sa ligne chargées (1 appel). */
    private suspend fun stopFor(lineRef: String, stopRef: String, name: String): LineStop? {
        knownStops[stopRef]?.let { return it }
        val stops = _state.value.stopsByLine[lineRef] ?: tripSearch.lineStops(lineRef).also { l ->
            knownStops += l.associateBy { it.stopRef }
            _state.update { it.copy(stopsByLine = it.stopsByLine + (lineRef to l)) }
        }
        return stops.firstOrNull { it.stopRef == stopRef } ?: stops.firstOrNull { it.name == name }
    }

    private fun previousRide(replaceIndex: Int?): Segment.Ride? {
        val segments = _state.value.segments.map { it.segment }
        val before = if (replaceIndex == null) segments else segments.take(replaceIndex)
        return before.filterIsInstance<Segment.Ride>().lastOrNull()
    }

    private fun firstDeparture(): Instant {
        val role = journey?.let { JourneyRole.of(it) } ?: JourneyRole.OUTBOUND
        return nextWeekday(JourneyRequest.defaultTime(role), clock.instant(), zone)
    }

    private fun setStatus(index: Int, status: RideStatus) = _state.update { st ->
        st.copy(segments = st.segments.toMutableList().also { it[index] = it[index].copy(status = status) })
    }

    /** Réglage d'un segment existant : la structure et les vérifications ne changent pas. */
    private fun editOption(change: (RouteOption) -> RouteOption) = _state.update { st ->
        val edited = change(st.option)
        st.copy(segments = st.segments.mapIndexed { i, item -> item.copy(segment = edited.segments[i]) })
    }

    /**
     * Changement de structure (ajout, remplacement, retrait) : l'option est remise en forme et chaque trajet garde
     * son état de vérification ; [markUnchecked] (le trajet ajouté ou modifié) est à vérifier.
     */
    private fun restructure(markUnchecked: Segment.Ride? = null, change: (RouteOption) -> RouteOption) = _state.update { st ->
        val j = journey
        val option = change(st.option).normalized(j?.origin?.name, j?.destination?.name)
        val previous = st.segments.toMutableList()
        val items = option.segments.map { segment ->
            if (segment is Segment.Ride && segment != markUnchecked) {
                val match = previous.indexOfFirst { it.segment == segment }
                if (match >= 0) previous.removeAt(match).let { EditorSegment(segment, it.status) }
                else EditorSegment(segment, RideStatus.Unchecked)
            } else if (segment is Segment.Ride) {
                EditorSegment(segment, RideStatus.Unchecked)
            } else {
                EditorSegment(segment)
            }
        }
        st.copy(segments = items, name = if (st.nameEdited) st.name else option.autoName().takeIf { option.rides().isNotEmpty() }.orEmpty())
    }

    /** Libellés des marches initiale et finale recalculés (les gares ont pu changer de nom après vérification). */
    private fun renamedWalks(items: List<EditorSegment>): List<EditorSegment> {
        val j = journey
        val option = RouteOption("", "", items.map { it.segment }).normalized(j?.origin?.name, j?.destination?.name)
        if (option.segments.size != items.size) return items
        return items.mapIndexed { i, item -> item.copy(segment = option.segments[i]) }
    }

    private fun RouteOption.rides() = segments.filterIsInstance<Segment.Ride>()

    /** Exécute des appels : un seul à la fois, erreurs affichées, quota mis à jour. */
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

    private companion object {
        /** Marge proposée pour une nouvelle correspondance (modifiable). */
        val DEFAULT_TRANSFER_MARGIN: Duration = Duration.ofMinutes(3)
    }
}
