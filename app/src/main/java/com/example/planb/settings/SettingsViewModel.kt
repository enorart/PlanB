package com.example.planb.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.config.JourneyStore
import com.example.core.model.Journey
import com.example.core.model.RouteOption
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.LocalTime

/** « Mes trajets » : liste, renommage, suppression et réglage des options. Tout passe par [JourneyStore]. */
class SettingsViewModel(private val store: JourneyStore) : ViewModel() {

    /** Déplacements configurés ; null tant que le stockage n'est pas lu. */
    val journeys: StateFlow<List<Journey>?> = store.journeys

    init {
        viewModelScope.launch { store.load() }
    }

    fun renameJourney(journeyId: String, name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        edit(journeyId) { it.copy(name = trimmed) }
    }

    fun deleteJourney(journeyId: String) = viewModelScope.launch {
        store.update { list -> list.filter { it.id != journeyId } }
    }

    fun deleteOption(journeyId: String, optionId: String) =
        edit(journeyId) { j -> j.copy(options = j.options.filter { it.id != optionId }) }

    /** Remplace une option par sa version modifiée (même identifiant). */
    fun updateOption(journeyId: String, option: RouteOption) =
        edit(journeyId) { j -> j.copy(options = j.options.map { if (it.id == option.id) option else it }) }

    /** Préremplissage de « Créer le retour » (null si les lieux du déplacement sont inconnus). */
    fun returnPrefill(journey: Journey): NewJourneyPrefill? {
        val origin = journey.origin ?: return null
        val destination = journey.destination ?: return null
        return NewJourneyPrefill(
            name = "Retour",
            origin = destination.toPlace(),
            destination = origin.toPlace(),
            time = LocalTime.of(18, 0),
        )
    }

    private fun edit(journeyId: String, change: (Journey) -> Journey) {
        viewModelScope.launch {
            store.update { list -> list.map { if (it.id == journeyId) change(it) else it } }
        }
    }
}
