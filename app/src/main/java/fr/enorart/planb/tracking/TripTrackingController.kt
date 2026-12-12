package fr.enorart.planb.tracking

import fr.enorart.planb.core.engine.Alert
import fr.enorart.planb.core.source.LatestData
import fr.enorart.planb.core.engine.AlertFilter
import fr.enorart.planb.core.engine.TripPhase
import fr.enorart.planb.core.engine.TripStatus
import fr.enorart.planb.core.engine.TripTracker
import fr.enorart.planb.core.model.Itinerary
import fr.enorart.planb.core.model.Journey
import fr.enorart.planb.core.model.RouteOption
import fr.enorart.planb.core.model.TrackedTrip
import fr.enorart.planb.core.model.TripChange
import fr.enorart.planb.core.source.DisruptionsSnapshot
import fr.enorart.planb.core.source.DisruptionsSource
import fr.enorart.planb.core.source.PassagesSnapshot
import fr.enorart.planb.core.source.PassagesSource
import fr.enorart.planb.core.source.TrackedTripRepository
import fr.enorart.planb.core.source.fetchDisruptions
import fr.enorart.planb.core.source.fetchSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.Duration
import java.time.Instant

/** État du suivi affiché (écran « Trajet en cours » et notification). */
data class TrackingState(
    val status: TripStatus,
    val loading: Boolean = false,
    val fetchedAt: Instant? = null,
    /** Gares en erreur au dernier rafraîchissement → message. */
    val stopErrors: Map<String, String> = emptyMap(),
    /** Info trafic sur le trajet (lignes restantes). */
    val alerts: List<Alert> = emptyList(),
    /** Info trafic sur les lignes restantes, sans preuve que le trajet est touché. */
    /** Toute l'info trafic des lignes restantes (bouton « Info trafic ») et ce qui touche le trajet. */
    val allAlerts: List<Alert> = emptyList(),
    val onRouteAlertIds: Set<String> = emptySet(),
)

/**
 * Suivi du trajet en cours, partagé par toute l'application (écran, notification, service) : un seul suivi à la fois,
 * enregistré à chaque calcul pour survivre à l'arrêt de l'application.
 *
 * Coût : seules les gares encore utiles sont interrogées ([TripTracker.remainingStopRefs]), toutes les 60 s dans les
 * 5 min qui précèdent un départ ou une correspondance, toutes les 5 min sinon, sans aucun appel pendant la marche
 * finale ; info trafic des lignes restantes au démarrage puis toutes les 10 min. Au démarrage, les données de l'accueil
 * de moins de 60 s sont réutilisées ; un rafraîchissement manuel trop proche du précédent
 * ([LatestData.MANUAL_REFRESH_MIN_INTERVAL]) ne coûte rien.
 */
class TripTrackingController(
    private val tracker: TripTracker,
    private val repository: TrackedTripRepository,
    private val passages: PassagesSource,
    private val disruptions: DisruptionsSource,
    private val alertFilter: AlertFilter,
    private val clock: Clock,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<TrackingState?>(null)

    /** Suivi en cours ; null s'il n'y en a pas. */
    val state: StateFlow<TrackingState?> = _state.asStateFlow()

    private val _changes = MutableSharedFlow<TripChange>(extraBufferCapacity = 8)

    /** Changements de train détectés pendant le suivi (notification d'alerte). */
    val changes: SharedFlow<TripChange> = _changes.asSharedFlow()

    private val mutex = Mutex()
    private var loop: Job? = null
    private var lastDisruptions: DisruptionsSnapshot? = null

    /** Données de l'accueil passées au démarrage : servent au premier calcul au lieu d'un appel (si assez récentes). */
    private var seed: PassagesSnapshot? = null

    /** Relit le suivi enregistré (au démarrage de l'application) et reprend les rafraîchissements. */
    fun restore() {
        scope.launch {
            val trip = repository.load() ?: return@launch
            if (_state.value != null) return@launch
            publish(tracker.track(trip, emptyMap(), clock.instant()))
            if (_state.value != null) runLoop()
        }
    }

    /**
     * « Suivre ce trajet » : remplace un éventuel suivi en cours. [passagesSeed] / [trafficSeed] : données de l'accueil,
     * réutilisées pour le premier calcul si elles ont moins de [SEED_MAX_AGE] et couvrent les gares (lignes) utiles.
     */
    fun start(
        journeyId: String,
        option: RouteOption,
        itinerary: Itinerary,
        passagesSeed: PassagesSnapshot? = null,
        trafficSeed: DisruptionsSnapshot? = null,
    ) = resume(tracker.start(journeyId, option, itinerary, clock.instant()), passagesSeed, trafficSeed)

    /**
     * Rattrapage (« Déjà en route ? ») : suit un trajet conseillé plus tôt par l'accueil (historique du rattrapage),
     * déjà commencé. Le calcul reprend les trains choisis à l'époque : un train parti est retrouvé à sa gare de descente.
     */
    fun resume(trip: TrackedTrip, passagesSeed: PassagesSnapshot? = null, trafficSeed: DisruptionsSnapshot? = null) {
        val now = clock.instant()
        val started = trip.copy(startedAt = now)
        seed = passagesSeed?.takeIf { it.isFresh(now) }
        // Info trafic de l'accueil : la prochaine lecture aura lieu 10 min après la sienne.
        val lines = tracker.remainingLineRefs(started, now)
        lastDisruptions = trafficSeed?.takeIf { it.isFresh(now) && lines.all { l -> l in it.byLine } }
        // Enregistré au premier rafraîchissement (lancé aussitôt).
        _state.value = TrackingState(tracker.track(started, emptyMap(), now))
        runLoop()
    }

    /** « J'ai raté ce train » (segment [segmentIndex]) : un autre train est cherché aussitôt. */
    fun markMissed(segmentIndex: Int) {
        val current = _state.value ?: return
        val trip = tracker.markMissed(current.status.trip, segmentIndex, clock.instant())
        _state.value = current.copy(status = current.status.copy(trip = trip))
        runLoop()
    }

    /**
     * « J'ai pris le train d'avant » (train [journeyRef] du segment [segmentIndex]) : un calcul est relancé aussitôt
     * pour chercher plus tôt les correspondances suivantes.
     */
    fun markTakenEarlier(segmentIndex: Int, journeyRef: String) {
        val current = _state.value ?: return
        val trip = tracker.markTakenEarlier(current.status.trip, segmentIndex, journeyRef, clock.instant())
        _state.value = current.copy(status = current.status.copy(trip = trip))
        runLoop()
    }

    /**
     * Rafraîchissement demandé (geste « tirer vers le bas ») : relance la boucle immédiatement, sauf si les données ont
     * au plus [LatestData.MANUAL_REFRESH_MIN_INTERVAL] (anti-rebond, sauf après un échec) ; le trajet est alors seulement recalculé, sans appel.
     * @return false si les données étaient déjà à jour (aucun appel) : l'écran le dit (« Déjà à jour »).
     */
    fun refresh(): Boolean {
        val current = _state.value ?: return true
        val fetchedAt = current.fetchedAt
        // Dernier rafraîchissement en échec (gare en erreur) : pas d'anti-rebond, on réessaie tout de suite.
        if (fetchedAt != null && current.stopErrors.isEmpty() && LatestData.isTooRecentToRefresh(fetchedAt, clock.instant())) {
            scope.launch { recomputeLocally() }
            return false
        }
        runLoop()
        return true
    }

    /** Recalcul sans appel (les dernières valeurs connues sont gardées) : l'heure a avancé, la phase peut changer. */
    private suspend fun recomputeLocally() = mutex.withLock {
        val current = _state.value ?: return@withLock
        publish(tracker.track(current.status.trip, emptyMap(), clock.instant()), current.fetchedAt, current.stopErrors)
    }

    fun stop() {
        loop?.cancel()
        loop = null
        lastDisruptions = null
        _state.value = null
        // Après la boucle annulée : un rafraîchissement en cours ne peut pas réécrire le suivi.
        scope.launch { mutex.withLock { repository.save(null) } }
    }

    private fun runLoop() {
        loop?.cancel()
        loop = scope.launch {
            while (isActive) {
                val wait = refreshOnce() ?: break
                delay(wait.toMillis())
            }
        }
    }

    /** Un rafraîchissement ; renvoie le délai avant le suivant, ou null si le suivi est terminé. */
    private suspend fun refreshOnce(): Duration? = mutex.withLock {
        val current = _state.value ?: return null
        val trip = current.status.trip
        val now = clock.instant()
        val stops = tracker.remainingStopRefs(trip, now)
        val lines = tracker.remainingLineRefs(trip, now)
        val trafficDue = lines.isNotEmpty() &&
            lastDisruptions?.let { Duration.between(it.fetchedAt, now) >= TRAFFIC_EVERY } != false

        if (stops.isNotEmpty() || trafficDue) _state.update { it?.copy(loading = true) }
        val traffic = if (trafficDue) scope.async { disruptions.fetchDisruptions(lines, clock) } else null
        // Données de l'accueil (une seule fois, au démarrage) si elles couvrent toutes les gares utiles.
        val reused = seed?.takeIf { s -> s.isFresh(now) && stops.all { it in s.visitsByStop } }
        seed = null
        val snapshot = when {
            stops.isEmpty() -> null
            reused != null -> reused
            else -> passages.fetchSnapshot(stops, clock)
        }
        traffic?.await()?.let { lastDisruptions = it }

        // Le suivi a pu être arrêté ou remplacé pendant les appels.
        val latest = _state.value ?: return null
        if (latest.status.trip.startedAt != trip.startedAt) return Duration.ZERO
        val status = tracker.track(latest.status.trip, snapshot?.visitsByStop.orEmpty(), clock.instant())
        publish(status, snapshot?.fetchedAt ?: latest.fetchedAt, snapshot?.errors ?: latest.stopErrors)
        if (_state.value == null) return null
        nextRefreshDelay(status, clock.instant())
    }

    /** Publie [status], signale les nouveaux changements, enregistre ; arrête le suivi s'il est terminé. */
    private suspend fun publish(
        status: TripStatus,
        fetchedAt: Instant? = null,
        stopErrors: Map<String, String> = emptyMap(),
    ) {
        if (status.finished) {
            loop = null
            _state.value = null
            repository.save(null)
            return
        }
        val previous = _state.value?.status?.trip
        if (previous != null && previous.startedAt == status.trip.startedAt) {
            status.trip.changes.drop(previous.changes.size).forEach { _changes.tryEmit(it) }
        }
        val alerts = lastDisruptions?.let {
            val journey = Journey(status.trip.journeyId, status.trip.option.name, listOf(status.trip.option))
            alertFilter.filter(journey, it, clock.instant())
        }
        _state.value = TrackingState(
            status = status,
            loading = false,
            fetchedAt = fetchedAt,
            stopErrors = stopErrors,
            alerts = alerts?.byOption?.get(status.trip.option.id).orEmpty(),
            allAlerts = alerts?.all.orEmpty(),
            onRouteAlertIds = alerts?.onRouteIds.orEmpty(),
        )
        repository.save(status.trip)
    }

    companion object {
        val TRAFFIC_EVERY: Duration = Duration.ofMinutes(10)
        val FAST: Duration = Duration.ofSeconds(60)
        val SLOW: Duration = Duration.ofMinutes(5)

        /** Données de l'accueil réutilisées au démarrage du suivi si elles ont moins de cet âge. */
        val SEED_MAX_AGE: Duration = Duration.ofSeconds(60)

        /** À moins de ce délai d'un départ (ou d'une arrivée suivie d'une correspondance), rafraîchir vite. */
        val APPROACH: Duration = Duration.ofMinutes(5)

        /**
         * Délai avant le prochain rafraîchissement : rapide à l'approche d'un moment où la correspondance se joue
         * (départ d'un train pas encore pris, arrivée d'un train suivi d'un autre), lent sinon. Le délai lent est raccourci
         * pour se réveiller au début de la fenêtre d'approche (sinon on pourrait y entrer avec une seule minute d'avance).
         */
        fun nextRefreshDelay(status: TripStatus, now: Instant): Duration {
            val rides = status.itinerary.rideLegs
            val keyMoments = rides.filter { it.departure > now }.map { it.departure } +
                rides.dropLast(1).filter { it.arrival > now }.map { it.arrival }
            val soonest = keyMoments.minOrNull()
            val delay = if (soonest == null) {
                if (status.phase == TripPhase.ARRIVED) FAST else SLOW
            } else {
                val untilApproach = Duration.between(now, soonest) - APPROACH
                when {
                    untilApproach <= Duration.ZERO -> FAST
                    untilApproach < SLOW -> maxOf(untilApproach, FAST)
                    else -> SLOW
                }
            }
            // Le suivi s'arrête à l'heure d'arrivée : se réveiller à ce moment-là, pas jusqu'à 5 min plus tard.
            val untilArrival = Duration.between(now, status.itinerary.arrival)
            return if (untilArrival > Duration.ZERO && untilArrival < delay) untilArrival else delay
        }

        private fun PassagesSnapshot.isFresh(now: Instant) = Duration.between(fetchedAt, now) <= SEED_MAX_AGE
        private fun DisruptionsSnapshot.isFresh(now: Instant) = Duration.between(fetchedAt, now) <= SEED_MAX_AGE
    }
}
