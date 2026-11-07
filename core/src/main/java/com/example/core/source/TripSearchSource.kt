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
     * [forbiddenUris] exclut des lignes ou des modes (ex. "line:IDFM:C01728", "physical_mode:Bus").
     */
    suspend fun findOptions(
        from: Place,
        to: Place,
        at: Instant,
        forbiddenUris: List<String> = emptyList(),
    ): List<TripProposal>

    /** Quota lu dans la dernière réponse reçue, null avant le premier appel. */
    val lastQuota: ApiQuota?
}
