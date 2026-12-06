package fr.enorart.planb.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.enorart.planb.core.config.JourneyRole
import fr.enorart.planb.core.config.JourneyStore
import fr.enorart.planb.core.config.byRole
import fr.enorart.planb.core.config.signature
import fr.enorart.planb.core.config.withoutOption
import fr.enorart.planb.core.model.Journey
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** « Mes trajets » : Aller et Retour, suppression et réglage des options. Tout passe par [JourneyStore]. */
class JourneysViewModel(private val store: JourneyStore) : ViewModel() {

    /** Déplacements configurés ; null tant que le stockage n'est pas lu. */
    val journeys: StateFlow<List<Journey>?> = store.journeys

    init {
        viewModelScope.launch { store.load() }
    }

    fun deleteJourney(journeyId: String) = viewModelScope.launch {
        store.update { list -> list.filter { it.id != journeyId } }
    }

    fun deleteOption(journeyId: String, optionId: String) =
        edit(journeyId) { it.withoutOption(optionId) }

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
