package com.example.planb.debug

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.config.HardcodedJourneys
import com.example.core.engine.Recommendation
import com.example.core.model.Journey
import com.example.core.model.OptionPlan
import com.example.core.source.PassagesSnapshot
import com.example.core.source.fetchSnapshot
import com.example.planb.AppContainer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant

data class DebugUiState(
    val journeys: List<Journey> = HardcodedJourneys.ALL,
    val journey: Journey = HardcodedJourneys.ALLER,
    val loading: Boolean = false,
    /** Meilleure option et itinéraire à suivre (null si aucune option possible). */
    val recommendation: Recommendation? = null,
    /** Options classées de la meilleure à la moins bonne. */
    val plans: List<OptionPlan> = emptyList(),
    /** Arrêts en erreur → message. */
    val stopErrors: Map<String, String> = emptyMap(),
    val fetchedAt: Instant? = null,
)

class DebugViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(DebugUiState())
    val state: StateFlow<DebugUiState> = _state.asStateFlow()

    /** Dernières données reçues : réutilisées tant qu'elles sont récentes (pas d'appel API inutile). */
    private var snapshot: PassagesSnapshot? = null

    init {
        refresh()
    }

    /** Bouton « Rafraîchir » : interroge toujours l'API. */
    fun refresh() {
        if (_state.value.loading) return
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            val journey = _state.value.journey
            val fresh = container.passagesSource.fetchSnapshot(journey, container.clock)
            snapshot = fresh
            compute(journey, fresh)
        }
    }

    /**
     * Bascule Aller / Retour. Les deux trajets utilisent les mêmes gares : si les données sont récentes,
     * on recalcule seulement (sans réseau).
     */
    fun selectJourney(journey: Journey) {
        if (journey == _state.value.journey) return
        _state.update { it.copy(journey = journey) }
        val current = snapshot
        if (current != null && current.canServe(journey, container.clock.instant(), SNAPSHOT_MAX_AGE)) {
            compute(journey, current)
        } else {
            refresh()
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
            )
        }
    }

    private companion object {
        /** Durée de validité des données temps réel (CLAUDE.md : cache 30 à 60 s). */
        val SNAPSHOT_MAX_AGE: Duration = Duration.ofSeconds(60)
    }
}
