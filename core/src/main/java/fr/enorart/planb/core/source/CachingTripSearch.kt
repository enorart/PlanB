package fr.enorart.planb.core.source

import fr.enorart.planb.core.model.LineStop
import fr.enorart.planb.core.model.TransitLine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Garde en mémoire, le temps que l'application reste ouverte, les données du réseau qui ne changent pas d'une heure à
 * l'autre : la liste des lignes et les gares de chaque ligne. Rouvrir l'écran des propositions ou l'éditeur ne coûte
 * donc plus d'appel. Les recherches d'itinéraires et les vérifications passent toujours par [source].
 * Un échec n'est pas mémorisé : l'appel suivant réessaie.
 */
class CachingTripSearch(private val source: TripSearchSource) : TripSearchSource by source {

    private val mutex = Mutex()
    private var lines: List<TransitLine>? = null
    private val stopsByLine = mutableMapOf<String, List<LineStop>>()

    // Verrou tenu pendant l'appel : deux demandes simultanées ne font qu'un appel.
    override suspend fun listLines(): List<TransitLine> = mutex.withLock {
        lines ?: source.listLines().also { lines = it }
    }

    override suspend fun lineStops(lineRef: String): List<LineStop> = mutex.withLock {
        stopsByLine[lineRef] ?: source.lineStops(lineRef).also { stopsByLine[lineRef] = it }
    }
}
