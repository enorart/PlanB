package com.example.core.model

import java.time.Instant

/** Lieu trouvé par la recherche (gare, adresse, point d'intérêt), point de départ ou d'arrivée d'un déplacement. */
data class Place(
    val id: String,
    val name: String,
    val kind: Kind,
    val lon: Double,
    val lat: Double,
) {
    enum class Kind { STOP_AREA, ADDRESS, POI, OTHER }
}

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

/** Quota d'appels lu dans les en-têtes de la dernière réponse (null si absent). */
data class ApiQuota(
    val remainingToday: Int?,
    val limitPerDay: Int?,
)
