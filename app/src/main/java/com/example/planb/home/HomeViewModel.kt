package com.example.planb.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.engine.JourneyAlerts
import com.example.core.engine.Recommendation
import com.example.core.model.Journey
import com.example.core.model.OptionPlan
import com.example.core.model.TrackedTrip
import com.example.core.source.DisruptionsSnapshot
import com.example.core.source.PassagesSnapshot
import com.example.core.source.fetchDisruptions
import com.example.core.source.fetchSnapshot
import com.example.planb.AppContainer
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant

data class HomeUiState(
    /** Déplacements configurés (chargés depuis le stockage local). Vide pendant le chargement. */
    val journeys: List<Journey> = emptyList(),
    /** Déplacement affiché ; null tant que le stockage n'est pas lu, ou si aucun trajet n'est configuré. */
    val journey: Journey? = null,
    /** Le stockage local a été lu (distingue « chargement » de « aucun trajet paramétré »). */
    val journeysLoaded: Boolean = false,
    val loading: Boolean = false,
    /** Meilleure option et itinéraire à suivre (null si aucune option possible). */
    val recommendation: Recommendation? = null,
    /** Options classées de la meilleure à la moins bonne. */
    val plans: List<OptionPlan> = emptyList(),
    /** Arrêts en erreur → message. */
    val stopErrors: Map<String, String> = emptyMap(),
    val fetchedAt: Instant? = null,
    /** Info trafic du déplacement affiché (vide tant qu'elle n'a pas été lue). */
    val alerts: JourneyAlerts = JourneyAlerts(),
    /** Rattrapage : départs conseillés récemment et déjà passés, par option (id), du plus récent au plus ancien. */
    val recentDepartures: Map<String, List<TrackedTrip>> = emptyMap(),
)

class HomeViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    /** Dernières données reçues : réutilisées tant qu'elles sont récentes (pas d'appel API inutile). */
    private var snapshot: PassagesSnapshot? = null

    /** Info trafic lue au même rafraîchissement que [snapshot]. */
    private var disruptions: DisruptionsSnapshot? = null

    /** Historique du rattrapage (itinéraires conseillés ces 2 dernières heures). */
    private var history: List<TrackedTrip> = emptyList()

    init {
        viewModelScope.launch { container.journeyStore.load() }
        // Rattrapage : historique relu au démarrage, puis départs récents mis à jour chaque minute
        // (un départ conseillé devient « déjà en route » une fois son heure passée).
        viewModelScope.launch {
            history = container.recentDepartures.merge(container.recentDeparturesRepository.load(), history)
            while (true) {
                updateRecentDepartures()
                delay(60_000)
            }
        }
        // Les trajets modifiés dans les Paramètres arrivent ici directement.
        viewModelScope.launch {
            container.journeyStore.journeys.filterNotNull().collect { onJourneysChanged(it) }
        }
        // Clé enregistrée après coup (onboarding, Paramètres) : le trajet affiché est calculé aussitôt.
        viewModelScope.launch {
            var hadKey = container.apiKeyStore.apiKey.value != null
            container.apiKeyStore.apiKey.collect { key ->
                if (key != null && !hadKey) _state.value.journey?.let { recomputeOrRefresh(it) }
                hadKey = key != null
            }
        }
    }

    private fun onJourneysChanged(journeys: List<Journey>) {
        val previous = _state.value.journey
        // Garde le déplacement affiché (dans sa nouvelle version) s'il existe encore.
        val journey = journeys.firstOrNull { it.id == previous?.id } ?: journeys.firstOrNull()
        _state.update {
            it.copy(
                journeys = journeys,
                journey = journey,
                journeysLoaded = true,
                recommendation = if (journey == null) null else it.recommendation,
                plans = if (journey == null) emptyList() else it.plans,
            )
        }
        if (journey == null || journey == previous) return
        recomputeOrRefresh(journey)
    }

    /**
     * Bouton « Rafraîchir » ou geste « tirer vers le bas ». Anti-rebond : si les données couvrent le déplacement et ont
     * moins de [MANUAL_MIN_INTERVAL], on recalcule seulement (l'heure a avancé), sans appel.
     */
    fun refresh() {
        val journey = _state.value.journey ?: return
        val current = snapshot
        val traffic = disruptions
        if (current != null && current.canServe(journey, container.clock.instant(), MANUAL_MIN_INTERVAL) &&
            traffic != null && traffic.covers(journey)
        ) {
            compute(journey, current)
        } else {
            fetch()
        }
    }

    /**
     * Données de l'accueil encore assez récentes pour démarrer un suivi sans nouvel appel (moins de 60 s) ;
     * null sinon. Le suivi vérifie lui-même qu'elles couvrent ses gares et ses lignes.
     */
    fun freshData(): Pair<PassagesSnapshot, DisruptionsSnapshot?>? {
        val current = snapshot ?: return null
        val age = Duration.between(current.fetchedAt, container.clock.instant())
        return if (age <= SNAPSHOT_MAX_AGE) current to disruptions else null
    }

    /**
     * Interroge l'API (jamais sans clé PRIM : l'appel échouerait).
     * Coût : 1 appel stop-monitoring par gare et 1 appel Navitia par ligne du déplacement.
     */
    private fun fetch() {
        val journey = _state.value.journey ?: return
        if (_state.value.loading || container.apiKeyStore.apiKey.value == null) return
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            // Prochains passages et info trafic en parallèle ; l'info trafic ne bloque jamais le calcul
            // (une ligne en échec est seulement signalée).
            val traffic = async { container.disruptionsSource.fetchDisruptions(journey, container.clock) }
            val fresh = container.passagesSource.fetchSnapshot(journey, container.clock)
            snapshot = fresh
            disruptions = traffic.await()
            // Le déplacement affiché a pu changer pendant l'appel (sélection, modification dans les Paramètres).
            val current = _state.value.journey ?: journey
            if (fresh.covers(current) && disruptions?.covers(current) == true) {
                compute(current, fresh)
            } else {
                _state.update { it.copy(loading = false) }
                fetch()
            }
        }
    }

    /** Changement de déplacement affiché. */
    fun selectJourney(journey: Journey) {
        if (journey == _state.value.journey) return
        _state.update { it.copy(journey = journey) }
        updateRecentDepartures()
        recomputeOrRefresh(journey)
    }

    /**
     * Si les données récentes couvrent toutes les gares du déplacement (ex. Aller / Retour sur les mêmes gares,
     * ou une marge modifiée), on recalcule seulement, sans réseau.
     */
    private fun recomputeOrRefresh(journey: Journey) {
        val current = snapshot
        val traffic = disruptions
        if (current != null && current.canServe(journey, container.clock.instant(), SNAPSHOT_MAX_AGE) &&
            traffic != null && traffic.covers(journey)
        ) {
            compute(journey, current)
        } else {
            fetch()
        }
    }

    /** Moteur + sélection : calcul pur, sans réseau. Seul le prochain itinéraire de chaque option est affiché. */
    private fun compute(journey: Journey, snapshot: PassagesSnapshot) {
        val now = container.clock.instant()
        val plans = journey.options.map {
            container.planner.plan(it, snapshot.visitsByStop, now, maxItineraries = 1)
        }
        _state.update {
            it.copy(
                loading = false,
                recommendation = container.selector.best(plans, now),
                plans = container.selector.rank(plans, now),
                stopErrors = snapshot.errors,
                fetchedAt = snapshot.fetchedAt,
                alerts = disruptions?.let { d -> container.alertFilter.filter(journey, d, now) } ?: JourneyAlerts(),
            )
        }
        // Rattrapage : chaque conseil est gardé (aucun appel en plus).
        history = container.recentDepartures.record(history, journey.id, plans, now)
        val saved = history
        viewModelScope.launch { container.recentDeparturesRepository.save(saved) }
        updateRecentDepartures()
    }

    private fun updateRecentDepartures() {
        val journey = _state.value.journey ?: return
        val recent = container.recentDepartures.candidatesByOption(history, journey.id, container.clock.instant())
        _state.update { it.copy(recentDepartures = recent) }
    }

    private companion object {
        /** Durée de validité des données temps réel (CLAUDE.md : cache 30 à 60 s). */
        val SNAPSHOT_MAX_AGE: Duration = Duration.ofSeconds(60)

        /** Anti-rebond du rafraîchissement manuel. */
        val MANUAL_MIN_INTERVAL: Duration = Duration.ofSeconds(30)
    }
}
