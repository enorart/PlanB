package fr.enorart.planb.core.source

import fr.enorart.planb.core.model.ApiQuota
import fr.enorart.planb.core.model.LineStop
import fr.enorart.planb.core.model.Place
import fr.enorart.planb.core.model.RideCheck
import fr.enorart.planb.core.model.SearchFilters
import fr.enorart.planb.core.model.TransitLine
import fr.enorart.planb.core.model.TripProposal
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

    /** Gares d'une ligne ([lineRef] au format Plan B), triées par nom, une par zone d'arrêt. 1 appel. */
    suspend fun lineStops(lineRef: String): List<LineStop>

    /**
     * Vérifie qu'un train de [lineRef] va de [board] à [alight] sans changement, au départ de [at] ou après. 1 appel.
     * Ne lève pas d'exception pour « aucun train » ([RideCheck.Impossible]), seulement pour les erreurs réseau / API.
     */
    suspend fun checkRide(lineRef: String, board: LineStop, alight: LineStop, at: Instant): RideCheck

    /** Quota lu dans la dernière réponse reçue, null avant le premier appel. */
    val lastQuota: ApiQuota?
}
