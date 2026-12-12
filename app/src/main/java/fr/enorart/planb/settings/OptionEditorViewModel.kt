package fr.enorart.planb.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.enorart.planb.core.config.JourneyRole
import fr.enorart.planb.core.config.JourneyStore
import fr.enorart.planb.core.config.autoName
import fr.enorart.planb.core.config.nextWeekday
import fr.enorart.planb.core.config.normalized
import fr.enorart.planb.core.config.signature
import fr.enorart.planb.core.config.stableId
import fr.enorart.planb.core.config.withFallbackHeadway
import fr.enorart.planb.core.config.withOption
import fr.enorart.planb.core.config.withRideAdded
import fr.enorart.planb.core.config.withSegment
import fr.enorart.planb.core.config.withTransferMargin
import fr.enorart.planb.core.config.withWalk
import fr.enorart.planb.core.config.withoutSegment
import fr.enorart.planb.core.model.ApiQuota
import fr.enorart.planb.core.model.Journey
import fr.enorart.planb.core.model.LineStop
import fr.enorart.planb.core.model.RideCheck
import fr.enorart.planb.core.model.RouteOption
import fr.enorart.planb.core.model.Segment
import fr.enorart.planb.core.model.TransitLine
import fr.enorart.planb.core.source.TripSearchSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import fr.enorart.planb.ui.clockDuration
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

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
data class EditorSegment(val segment: Segment, val status: RideStatus = RideStatus.Trusted) {
    /** Le trajet demande un appel à la prochaine vérification. */
    val needsCheck: Boolean get() = status is RideStatus.Unchecked || status is RideStatus.Impossible
}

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
    val segments: List<EditorSegment> = emptyList(),
    val name: String = "",
    /** L'utilisateur a saisi un nom : il n'est plus calculé à partir des lignes. */
    val nameEdited: Boolean = false,
    val picker: RidePicker? = null,
    /** Lignes proposées (chargées à la demande, 1 appel). */
    val lines: List<TransitLine>? = null,
    /** Gares par ligne (clé : première référence de la ligne, celle des trajets), 1 appel par ligne. */
    val stopsByLine: Map<String, List<LineStop>> = emptyMap(),
    val busy: Boolean = false,
    val error: String? = null,
    val quota: ApiQuota? = null,
    val saved: Boolean = false,
) {
    val option: RouteOption get() = RouteOption("", name, segments.map { it.segment })
    val rides: List<Segment.Ride> get() = segments.mapNotNull { it.segment as? Segment.Ride }
    val canSave: Boolean
        get() = loaded && !busy && picker == null && rides.isNotEmpty() && segments.none { it.needsCheck }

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

    init {
        viewModelScope.launch {
            val found = store.load().firstOrNull { it.id == journeyId }
            journey = found
            val existing = found?.options?.firstOrNull { it.id == optionId }
            val option = normalize(existing ?: RouteOption("", "", emptyList()))
            _state.update {
                it.copy(
                    loaded = found != null,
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
        if (_state.value.lines == null) call { lines() }
    }

    fun startEditRide(index: Int) {
        val ride = _state.value.segments.getOrNull(index)?.segment as? Segment.Ride ?: return
        _state.update { it.copy(picker = RidePicker(replaceIndex = index), error = null) }
        call {
            val line = lines().firstOrNull { ride.lineRef in it.refs } ?: return@call
            val stops = stopsFor(line.refs.first())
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
            val stops = stopsFor(line.refs.first())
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
        val index = picker.replaceIndex
        val replaced = index?.let { s.segments[it].segment as? Segment.Ride }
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
        _state.update { it.copy(picker = null) }
        restructure(markUnchecked = ride) { if (index != null) it.withSegment(index, ride) else it.withRideAdded(ride) }
        call { checkRides(all = false) }
    }

    // --- Vérification -------------------------------------------------------------------------------------------

    /**
     * Vérifie les trajets dans l'ordre : le trajet `i` est cherché à partir de « arrivée du trajet précédent
     * (arrondie à la minute) + marge », le premier à l'heure habituelle du trajet, le prochain jour de semaine.
     * [all] = false : seuls les trajets non vérifiés sont appelés (1 appel chacun).
     */
    private suspend fun checkRides(all: Boolean) {
        var previousArrival: Instant? = null   // inconnue : on repart de l'heure habituelle
        for (i in _state.value.segments.indices) {
            val item = _state.value.segments[i]
            val ride = item.segment as? Segment.Ride ?: continue
            previousArrival = if (all || item.needsCheck) check(i, ride, previousArrival)
            else (item.status as? RideStatus.Ok)?.arrival
        }
        _state.update { it.copy(segments = renamedWalks(it.segments)) }
    }

    /** Vérifie le trajet [index] (1 appel) et renvoie son arrivée d'exemple (null si impossible). */
    private suspend fun check(index: Int, ride: Segment.Ride, previousArrival: Instant?): Instant? {
        val at = previousArrival?.let { it.truncatedTo(ChronoUnit.MINUTES) + ride.transferMargin } ?: firstDeparture()
        val stops = stopsFor(ride.lineRef)
        val board = stops.find(ride.boardStopRef, ride.boardLabel)
        val alight = stops.find(ride.alightStopRef, ride.alightLabel)
        if (board == null || alight == null) {
            setSegment(index, EditorSegment(ride, RideStatus.Impossible("Gares introuvables sur cette ligne.")))
            return null
        }
        return when (val check = tripSearch.checkRide(ride.lineRef, board, alight, at)) {
            is RideCheck.Ok -> {
                // Le calculateur donne la durée, les libellés et le filtre de direction ; les réglages restent.
                val checked = check.ride.copy(
                    transferMargin = ride.transferMargin,
                    fallbackHeadway = ride.fallbackHeadway ?: check.ride.fallbackHeadway,
                )
                val wait = previousArrival?.let { clockDuration(at, check.departure).takeIf { w -> !w.isNegative } }
                setSegment(index, EditorSegment(checked, RideStatus.Ok(check.departure, check.arrival, wait)))
                check.arrival
            }
            is RideCheck.Impossible -> {
                setSegment(index, EditorSegment(ride, RideStatus.Impossible(check.reason)))
                null
            }
        }
    }

    // --- Enregistrement -----------------------------------------------------------------------------------------

    /**
     * « Enregistrer » : les trains ajoutés ou modifiés sont d'abord vérifiés (1 appel chacun) ; si l'un d'eux est
     * impossible, rien n'est enregistré et la raison est affichée. Sans train à vérifier, aucun appel.
     */
    fun save() {
        val s = _state.value
        if (!s.loaded || s.busy || s.picker != null || s.rides.isEmpty()) return
        if (s.segments.none { it.needsCheck }) return persist()
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val error = apiErrorOf { checkRides(all = false) }
            _state.update { it.copy(busy = false, error = error, quota = tripSearch.lastQuota ?: it.quota) }
            if (error != null) return@launch
            val impossible = _state.value.segments.firstOrNull { it.needsCheck }
            if (impossible == null) persist()
            else _state.update { it.copy(error = impossibleText(impossible)) }
        }
    }

    /** « Trajet impossible : RER D Gare du Nord → Saint-Denis. <raison> Modifie ou retire ce train. » */
    private fun impossibleText(item: EditorSegment): String {
        val ride = item.segment as Segment.Ride
        val reason = (item.status as? RideStatus.Impossible)?.reason?.let { " $it" }.orEmpty()
        return "Trajet impossible : ${ride.lineLabel} ${ride.boardLabel} → ${ride.alightLabel}.$reason Modifie ou retire ce train."
    }

    private fun persist() {
        val s = _state.value
        if (!s.canSave) return
        val j = journey ?: return
        val base = normalize(s.option)
        val option = base.copy(id = optionId ?: base.stableId(), name = s.name.trim().ifEmpty { base.autoName() })
        if (j.options.any { it.id != optionId && it.signature == option.signature }) {
            _state.update { it.copy(error = "Une option avec le même enchaînement existe déjà dans ce trajet.") }
            return
        }
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            store.update { list -> list.map { if (it.id == journeyId) it.withOption(option) else it } }
            _state.update { it.copy(busy = false, saved = true) }
        }
    }

    fun dismissError() = _state.update { it.copy(error = null) }

    // --- Interne ------------------------------------------------------------------------------------------------

    private suspend fun lines(): List<TransitLine> =
        _state.value.lines ?: tripSearch.listLines().also { l -> _state.update { it.copy(lines = l) } }

    /** Gares d'une ligne : déjà chargées, sinon 1 appel. */
    private suspend fun stopsFor(lineRef: String): List<LineStop> =
        _state.value.stopsByLine[lineRef] ?: tripSearch.lineStops(lineRef).also { l ->
            _state.update { it.copy(stopsByLine = it.stopsByLine + (lineRef to l)) }
        }

    private fun List<LineStop>.find(stopRef: String, name: String): LineStop? =
        firstOrNull { it.stopRef == stopRef } ?: firstOrNull { it.name == name }

    private fun previousRide(replaceIndex: Int?): Segment.Ride? {
        val segments = _state.value.segments.map { it.segment }
        val before = if (replaceIndex == null) segments else segments.take(replaceIndex)
        return before.filterIsInstance<Segment.Ride>().lastOrNull()
    }

    private fun firstDeparture(): Instant {
        val role = journey?.let { JourneyRole.of(it) } ?: JourneyRole.OUTBOUND
        return nextWeekday(role.usualTime, clock.instant(), zone)
    }

    private fun normalize(option: RouteOption) = option.normalized(journey?.origin?.name, journey?.destination?.name)

    private fun setSegment(index: Int, item: EditorSegment) = _state.update { st ->
        st.copy(segments = st.segments.toMutableList().also { it[index] = item })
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
        val option = normalize(change(st.option))
        val previous = st.segments.toMutableList()
        val items = option.segments.map { segment ->
            when {
                segment !is Segment.Ride -> EditorSegment(segment)
                segment == markUnchecked -> EditorSegment(segment, RideStatus.Unchecked)
                else -> {
                    val match = previous.indexOfFirst { it.segment == segment }
                    EditorSegment(segment, if (match >= 0) previous.removeAt(match).status else RideStatus.Unchecked)
                }
            }
        }
        val autoName = if (option.segments.none { it is Segment.Ride }) "" else option.autoName()
        st.copy(segments = items, name = if (st.nameEdited) st.name else autoName)
    }

    /** Libellés des marches initiale et finale recalculés (les gares ont pu changer de nom après vérification). */
    private fun renamedWalks(items: List<EditorSegment>): List<EditorSegment> {
        val option = normalize(RouteOption("", "", items.map { it.segment }))
        if (option.segments.size != items.size) return items
        return items.mapIndexed { i, item -> item.copy(segment = option.segments[i]) }
    }

    /** Exécute des appels : un seul à la fois, erreurs affichées, quota mis à jour. */
    private fun call(block: suspend () -> Unit) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val error = apiErrorOf(block)
            _state.update { it.copy(busy = false, error = error ?: it.error, quota = tripSearch.lastQuota ?: it.quota) }
        }
    }

    private companion object {
        /** Marge proposée pour une nouvelle correspondance (modifiable). */
        val DEFAULT_TRANSFER_MARGIN: Duration = Duration.ofMinutes(3)
    }
}
