package fr.enorart.planb.core.config

import fr.enorart.planb.core.model.Journey
import fr.enorart.planb.core.source.JourneyRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Source unique des déplacements pour toute l'application : l'écran principal et les Paramètres
 * observent le même état, et toute modification est enregistrée puis diffusée.
 */
class JourneyStore(private val repository: JourneyRepository) {

    private val _journeys = MutableStateFlow<List<Journey>?>(null)

    /** Déplacements configurés ; null tant que le stockage n'a pas été lu. */
    val journeys: StateFlow<List<Journey>?> = _journeys.asStateFlow()

    private val mutex = Mutex()

    /** Lit le stockage (une seule fois ; les appels suivants renvoient l'état en mémoire). */
    suspend fun load(): List<Journey> = mutex.withLock {
        _journeys.value ?: repository.load().also { _journeys.value = it }
    }

    /** Modifie les déplacements, enregistre, puis diffuse le nouvel état. */
    suspend fun update(transform: (List<Journey>) -> List<Journey>) {
        load()
        mutex.withLock {
            val updated = transform(_journeys.value.orEmpty())
            repository.save(updated)
            _journeys.value = updated
        }
    }
}
