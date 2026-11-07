package com.example.core.source

import com.example.core.model.ApiQuota
import com.example.core.model.Place
import com.example.core.model.TripProposal
import java.time.Instant

/**
 * Calculateur d'itinéraires, utilisé pour CONFIGURER les options (implémenté par :prim avec Navitia).
 * Jamais appelé par le rafraîchissement temps réel : un appel = une recherche lancée par l'utilisateur.
 */
interface TripSearchSource {
    /** Lieux correspondant au texte saisi. Lève une exception en cas d'échec. */
    suspend fun searchPlaces(query: String): List<Place>

    /**
     * Options possibles de [from] à [to] pour un départ à partir de [at], déjà filtrées et dédoublonnées.
     * [excludedLineRefs] : lignes à éviter (identifiants Plan B, ex. "STIF:Line::C01728:") pour obtenir
     * d'autres itinéraires.
     */
    suspend fun findOptions(
        from: Place,
        to: Place,
        at: Instant,
        excludedLineRefs: Set<String> = emptySet(),
    ): List<TripProposal>

    /** Quota lu dans la dernière réponse reçue, null avant le premier appel. */
    val lastQuota: ApiQuota?
}
