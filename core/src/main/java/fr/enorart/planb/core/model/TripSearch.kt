package fr.enorart.planb.core.model

import java.time.Instant

/** Lieu trouvé par la recherche (gare, adresse, point d'intérêt), point de départ ou d'arrivée d'un déplacement. */
data class Place(
    val id: String,
    val name: String,
    val kind: Kind,
    val lon: Double,
    val lat: Double,
    // Détails pour l'affichage d'un résultat de recherche (facultatifs, aucun appel en plus).
    /** Nom sans la commune : « Palais Royal - Musée du Louvre », « 10 Rue de Rivoli ». */
    val shortName: String? = null,
    /** Arrondissement (région administrative de niveau 9) : « Paris 1er Arrondissement ». */
    val district: String? = null,
    /** Commune (niveau 8) : « Paris ». */
    val city: String? = null,
    /** Code postal le plus précis connu : « 75001 ». */
    val postalCode: String? = null,
    /** Catégorie d'un point d'intérêt : « Musée ». */
    val category: String? = null,
    /** Lignes qui desservent un arrêt, hors bus, triées par mode puis par nom. */
    val lines: List<PlaceLine> = emptyList(),
) {
    enum class Kind { STOP_AREA, ADDRESS, POI, OTHER }
}

/** Ligne qui dessert un arrêt trouvé par la recherche : libellé comme dans les options (« M1 », « RER A », « H »). */
data class PlaceLine(
    val label: String,
    val mode: TransitMode,
    /** Couleur de la ligne, "RRGGBB" (null si inconnue). */
    val color: String?,
)

/**
 * Option proposée par le calculateur d'itinéraires, prête à être enregistrée dans un [Journey].
 * [departure], [arrival] et [transfers] décrivent l'itinéraire d'exemple ayant servi à la construire
 * (affichage uniquement : le moteur recalcule tout en temps réel).
 */
data class TripProposal(
    val option: RouteOption,
    val departure: Instant,
    val arrival: Instant,
    val transfers: Int,
)

/** Familles de lignes proposées (les bus sont toujours exclus pour l'instant). */
@kotlinx.serialization.Serializable
enum class TransitMode(val label: String) {
    TRAIN("Trains (Transilien, TER)"),
    RER("RER"),
    METRO("Métros"),
    TRAM("Trams"),
}

/**
 * Ligne que l'utilisateur peut exclure des recherches. [refs] : identifiants Plan B ("STIF:Line::C01737:") ;
 * plusieurs quand des lignes portent le même libellé (les TER de différentes régions s'affichent tous « TER »).
 */
data class TransitLine(
    val label: String,
    val mode: TransitMode,
    val refs: Set<String>,
    /** Couleur de la ligne, "RRGGBB" (null si inconnue). */
    val color: String? = null,
)

/** Filtres d'une recherche d'options : familles entières et lignes particulières à éviter. Sans limite. */
data class SearchFilters(
    val excludedModes: Set<TransitMode> = emptySet(),
    val excludedLineRefs: Set<String> = emptySet(),
) {
    val isEmpty: Boolean get() = excludedModes.isEmpty() && excludedLineRefs.isEmpty()
}

/**
 * Gare (ou station) desservie par une ligne, pour composer une option à la main.
 * [stopRef] : zone d'arrêt de stop-monitoring ("STIF:StopArea:SP:43078:") ; [searchId] : identifiant à donner au
 * calculateur pour vérifier un trajet (zone Navitia, qui couvre les quais des deux sens).
 */
data class LineStop(
    val name: String,
    val stopRef: String,
    val searchId: String,
)

/** Résultat de la vérification d'un trajet sur une seule ligne, sans changement. */
sealed interface RideCheck {
    /** Trajet possible : [ride] est prêt à être enregistré (durée, libellés, filtre de direction) ; horaires d'exemple. */
    data class Ok(val ride: Segment.Ride, val departure: Instant, val arrival: Instant) : RideCheck

    /** Aucun train de cette ligne ne va de la gare de montée à la gare de descente. */
    data class Impossible(val reason: String) : RideCheck
}

/** Quota d'appels lu dans les en-têtes de la dernière réponse (null si absent). */
data class ApiQuota(
    val remainingToday: Int?,
    val limitPerDay: Int?,
)
