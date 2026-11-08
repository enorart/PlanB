package com.example.planb.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.config.JourneyRole
import com.example.core.config.JourneyStore
import com.example.core.config.byRole
import com.example.core.config.signature
import com.example.core.model.Journey
import com.example.core.model.RouteOption
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** « Mes trajets » : Aller et Retour, suppression et réglage des options. Tout passe par [JourneyStore]. */
class SettingsViewModel(private val store: JourneyStore) : ViewModel() {

    /** Déplacements configurés ; null tant que le stockage n'est pas lu. */
    val journeys: StateFlow<List<Journey>?> = store.journeys

    init {
        viewModelScope.launch { store.load() }
    }

    fun deleteJourney(journeyId: String) = viewModelScope.launch {
        store.update { list -> list.filter { it.id != journeyId } }
    }

    fun deleteOption(journeyId: String, optionId: String) =
        edit(journeyId) { j -> j.copy(options = j.options.filter { it.id != optionId }) }

    /** Remplace une option par sa version modifiée (même identifiant). */
    fun updateOption(journeyId: String, option: RouteOption) =
        edit(journeyId) { j -> j.copy(options = j.options.map { if (it.id == option.id) option else it }) }

    private fun edit(journeyId: String, change: (Journey) -> Journey) {
        viewModelScope.launch {
            store.update { list -> list.map { if (it.id == journeyId) change(it) else it } }
        }
    }
}

/**
 * Création de l'Aller ou du Retour : lieux inversés depuis l'autre trajet s'il les connaît,
 * sinon champs vides (saisis par l'utilisateur).
 */
fun createRequest(role: JourneyRole, journeys: List<Journey>): JourneyRequest {
    val other = journeys.byRole(role.opposite)
    return JourneyRequest(
        role = role,
        origin = other?.destination?.toPlace(),
        destination = other?.origin?.toPlace(),
    )
}

/** Ajout d'options à un trajet : ses lieux (s'ils sont connus) et les options déjà présentes, à ne pas reproposer. */
fun addOptionsRequest(role: JourneyRole, journey: Journey): JourneyRequest = JourneyRequest(
    role = role,
    addToExisting = true,
    origin = journey.origin?.toPlace(),
    destination = journey.destination?.toPlace(),
    knownSignatures = journey.options.map { it.signature }.toSet(),
)
