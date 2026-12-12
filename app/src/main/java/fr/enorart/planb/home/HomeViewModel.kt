package fr.enorart.planb.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.enorart.planb.core.engine.JourneyAlerts
import fr.enorart.planb.core.engine.Recommendation
import fr.enorart.planb.core.model.Journey
import fr.enorart.planb.core.model.OptionPlan
import fr.enorart.planb.core.model.TrackedTrip
import fr.enorart.planb.core.source.DisruptionsSnapshot
import fr.enorart.planb.core.source.PassagesSnapshot
import fr.enorart.planb.core.source.fetchDisruptions
import fr.enorart.planb.core.source.fetchSnapshot
import fr.enorart.planb.AppContainer
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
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

    /** Dernières données reçues (partagées avec le widget et le suivi) : réutilisées tant qu'elles sont récentes. */
    private val latest get() = container.latestData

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
        // Appui sur un widget : son déplacement est affiché.
        viewModelScope.launch {
            container.requestedJourneyId.filterNotNull().collect { id ->
                val journeys = container.journeyStore.journeys.filterNotNull().first()
                journeys.firstOrNull { it.id == id }?.let { selectJourney(it) }
                container.requestedJourneyId.value = null
            }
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
     * @return false si les données étaient déjà à jour (aucun appel) : l'écran le dit (« Déjà à jour »).
     */
    fun refresh(): Boolean {
        val journey = _state.value.journey ?: return true
        return reuseOrFetch(journey, MANUAL_MIN_INTERVAL)
    }

    /**
     * Données de l'accueil encore assez récentes pour démarrer un suivi sans nouvel appel (moins de 60 s) ;
     * null sinon. Le suivi vérifie lui-même qu'elles couvrent ses gares et ses lignes.
     */
    fun freshData(): Pair<PassagesSnapshot, DisruptionsSnapshot?>? =
        latest.fresh(container.clock.instant(), SNAPSHOT_MAX_AGE)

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
            val freshTraffic = traffic.await()
            latest.update(fresh, freshTraffic)
            // Le déplacement affiché a pu changer pendant l'appel (sélection, modification dans les Paramètres).
            val current = _state.value.journey ?: journey
            if (fresh.covers(current) && freshTraffic.covers(current)) {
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
        reuseOrFetch(journey, SNAPSHOT_MAX_AGE)
    }

    /**
     * Données partagées de moins de [maxAge] couvrant le déplacement (gares et lignes) : recalcul seul ; sinon appel.
     * @return true si un appel est lancé (ou déjà en cours), false pour un recalcul seul.
     */
    private fun reuseOrFetch(journey: Journey, maxAge: Duration): Boolean {
        val now = container.clock.instant()
        val passages = latest.passagesFor(journey, now, maxAge)
        if (passages != null && latest.disruptionsFor(journey, now, maxAge) != null) {
            compute(journey, passages)
            return false
        }
        fetch()
        return true
    }

    /** Moteur + sélection : calcul pur, sans réseau. Seul le prochain itinéraire de chaque option est affiché. */
    private fun compute(journey: Journey, snapshot: PassagesSnapshot) {
        val now = container.clock.instant()
        val advice = container.advisor.advise(journey, snapshot, latest.disruptions, now)
        _state.update {
            it.copy(
                loading = false,
                recommendation = advice.recommendation,
                plans = advice.plans,
                stopErrors = snapshot.errors,
                fetchedAt = snapshot.fetchedAt,
                alerts = advice.alerts,
            )
        }
        // Les widgets profitent des données reçues (aucun appel).
        container.widgets.renderAll()
        // Rattrapage : chaque conseil est gardé (aucun appel en plus). Le fichier est relu : le widget y écrit aussi.
        viewModelScope.launch {
            history = container.recentDepartures.merge(container.recentDeparturesRepository.load(), history)
            history = container.recentDepartures.record(history, journey.id, advice.plans, now)
            container.recentDeparturesRepository.save(history)
            updateRecentDepartures()
        }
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
