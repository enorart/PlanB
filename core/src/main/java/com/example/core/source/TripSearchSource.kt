package com.example.core.source

import com.example.core.model.ApiQuota
import com.example.core.model.Place
import com.example.core.model.SearchFilters
import com.example.core.model.TransitLine
import com.example.core.model.TripProposal
import java.time.Instant

/**
 * Calculateur d'itinéraires, utilisé pour CONFIGURER les options (implémenté par :prim avec Navitia).
 * Jamais appelé par le rafraîchissement temps réel : un appel = une action de l'utilisateur.
 */
interface TripSearchSource {
    /** Lieux correspondant au texte saisi. Lève une exception en cas d'échec. */
    suspend fun searchPlaces(query: String): List<Place>

    /**
     * Options possibles de [from] à [to] pour un départ à partir de [at], déjà filtrées et dédoublonnées.
     * [filters] : familles de lignes et lignes à éviter (aucune limite : au pire, aucune proposition).
     */
    suspend fun findOptions(
        from: Place,
        to: Place,
        at: Instant,
        filters: SearchFilters = SearchFilters(),
    ): List<TripProposal>

    /** Lignes que l'on peut exclure (train, RER, métro, tram), triées par famille puis par libellé. 1 appel. */
    suspend fun listLines(): List<TransitLine>

    /** Quota lu dans la dernière réponse reçue, null avant le premier appel. */
    val lastQuota: ApiQuota?
}
