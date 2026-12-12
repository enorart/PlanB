package fr.enorart.planb.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Duration

// Modèle persistant (fichier JSON, voir config/JourneyConfigCodec). Les @SerialName figent les noms
// des champs dans le fichier : renommer une propriété Kotlin ne casse pas les données enregistrées.
// Toute modification incompatible du format demande une migration (JourneyConfigCodec).

/** Un déplacement récurrent ("Aller", "Retour") et ses options de trajet. */
@Serializable
data class Journey(
    @SerialName("id") val id: String,
    @SerialName("name") val name: String,
    @SerialName("options") val options: List<RouteOption>,
    /** Lieu de départ choisi à la création (null pour un trajet saisi à la main) : sert à « Créer le retour ». */
    @SerialName("origin") val origin: JourneyPlace? = null,
    /** Lieu d'arrivée choisi à la création. */
    @SerialName("destination") val destination: JourneyPlace? = null,
) {
    /** Arrêts à interroger pour toutes les options (dédoublonnés). */
    val stopRefs: Set<String> get() = options.flatMap { it.stopRefs }.toSet()
}

/** Lieu (adresse, gare…) d'un déplacement, mémorisé pour relancer une recherche. */
@Serializable
data class JourneyPlace(
    @SerialName("name") val name: String,
    @SerialName("lon") val lon: Double,
    @SerialName("lat") val lat: Double,
)

/** Une façon de faire le déplacement : une suite ordonnée de segments. */
@Serializable
data class RouteOption(
    @SerialName("id") val id: String,
    @SerialName("name") val name: String,
    @SerialName("segments") val segments: List<Segment>,
) {
    /** Arrêts à interroger pour cette option (montée et descente de chaque Ride). */
    val stopRefs: Set<String>
        get() = segments.filterIsInstance<Segment.Ride>()
            .flatMap { listOf(it.boardStopRef, it.alightStopRef) }
            .toSet()

    /** Index du premier segment en transport (-1 si l'option n'est faite que de marche). */
    val firstRideIndex: Int get() = segments.indexOfFirst { it is Segment.Ride }

    /** Marches avant le premier transport (du point A au premier quai). */
    val walksBeforeFirstRide: List<Segment.Walk>
        get() = segments.take(maxOf(firstRideIndex, 0)).filterIsInstance<Segment.Walk>()

    /** Durée totale de [walksBeforeFirstRide] : partir à = départ du premier train − cette durée. */
    val walkBeforeFirstRide: Duration get() = walksBeforeFirstRide.fold(Duration.ZERO) { acc, w -> acc + w.duration }
}

/** Segment d'une option. Dans le fichier, le champ "type" vaut "walk" ou "ride". */
@Serializable
sealed interface Segment {

    @Serializable
    @SerialName("walk")
    data class Walk(
        @SerialName("duration_s") @Serializable(with = DurationSecondsSerializer::class) val duration: Duration,
        @SerialName("label") val label: String,
    ) : Segment

    @Serializable
    @SerialName("ride")
    data class Ride(
        /** Identifiant ligne PRIM, ex. "STIF:Line::C01737:". */
        @SerialName("line_ref") val lineRef: String,
        /** Libellé affiché, ex. "H", "RER D". */
        @SerialName("line_label") val lineLabel: String,
        /** MonitoringRef de l'arrêt de montée (zone d'arrêt pour les gares SNCF). */
        @SerialName("board_stop_ref") val boardStopRef: String,
        /** MonitoringRef de l'arrêt de descente. */
        @SerialName("alight_stop_ref") val alightStopRef: String,
        @SerialName("board_label") val boardLabel: String,
        @SerialName("alight_label") val alightLabel: String,
        /** Durée théorique, utilisée en repli si l'arrivée n'est pas trouvée en temps réel. */
        @SerialName("typical_ride_s") @Serializable(with = DurationSecondsSerializer::class) val typicalRide: Duration,
        /** Marge avant CE segment quand on arrive d'un autre Ride (correspondance). */
        @SerialName("transfer_margin_s") @Serializable(with = DurationSecondsSerializer::class)
        val transferMargin: Duration = Duration.ZERO,
        /**
         * Filtre optionnel : sous-chaîne attendue dans la destination du train.
         * Inutile quand l'arrêt de descente a des données (le sens est déduit du rapprochement
         * des trains), mais permet d'accepter une arrivée estimée quand elles manquent.
         */
        @SerialName("direction_filter") val directionFilter: String? = null,
        /**
         * Active le repli par fréquence, pour les lignes dont le temps réel ne couvre que quelques minutes
         * (métro : ~4 passages par quai). Si aucun passage connu ne convient, le départ est estimé
         * au pire à « dernier passage connu (ou heure d'arrivée sur le quai) + fréquence ».
         * La fréquence est MESURÉE : plus grand écart entre les départs connus (dans la bonne direction).
         * Cette valeur n'est utilisée que si la mesure est impossible (moins de 2 départs connus).
         * Null = pas de repli (le segment est impossible sans donnée temps réel).
         */
        @SerialName("fallback_headway_s") @Serializable(with = DurationSecondsSerializer::class)
        val fallbackHeadway: Duration? = null,
        /**
         * Gares traversées dans l'ordre, de la montée à la descente comprises (fourni par Navitia à la configuration).
         * Sert seulement à savoir si une perturbation touche ce trajet. Vide = inconnu (option plus ancienne).
         */
        @SerialName("via") val via: List<RideStop> = emptyList(),
    ) : Segment
}

/** Gare traversée par un trajet. */
@Serializable
data class RideStop(
    /** Zone Navitia, ex. "stop_area:IDFM:65227" (format des sections de perturbation). */
    @SerialName("zone") val zone: String,
    /** Zone d'arrêt stop-monitoring, ex. "STIF:StopArea:SP:43078:" (null si inconnue). */
    @SerialName("stop_ref") val stopRef: String? = null,
)
