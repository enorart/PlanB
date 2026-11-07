package com.example.planb.debug

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.config.HardcodedJourneys
import com.example.core.engine.Recommendation
import com.example.core.model.Journey
import com.example.core.model.OptionPlan
import com.example.core.source.fetchSnapshot
import com.example.planb.AppContainer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant

data class DebugUiState(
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

    init {
        refresh()
    }

    fun refresh() {
        if (_state.value.loading) return
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            val journey = _state.value.journey
            val snapshot = container.passagesSource.fetchSnapshot(journey, container.clock)
            val now = container.clock.instant()
            // Seul le prochain itinéraire de chaque option est affiché.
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
    }
}
