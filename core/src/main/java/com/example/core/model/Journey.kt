package com.example.core.model

import java.time.Duration

/** Un déplacement récurrent ("Aller", "Retour") et ses options de trajet. */
data class Journey(
    val id: String,
    val name: String,
    val options: List<RouteOption>,
) {
    /** Arrêts à interroger pour toutes les options (dédoublonnés). */
    val stopRefs: Set<String> get() = options.flatMap { it.stopRefs }.toSet()
}

/** Une façon de faire le déplacement : une suite ordonnée de segments. */
data class RouteOption(
    val id: String,
    val name: String,
    val segments: List<Segment>,
) {
    /** Arrêts à interroger pour cette option (montée et descente de chaque Ride). */
    val stopRefs: Set<String>
        get() = segments.filterIsInstance<Segment.Ride>()
            .flatMap { listOf(it.boardStopRef, it.alightStopRef) }
            .toSet()
}

sealed interface Segment {

    data class Walk(val duration: Duration, val label: String) : Segment

    data class Ride(
        /** Identifiant ligne PRIM, ex. "STIF:Line::C01737:". */
        val lineRef: String,
        /** Libellé affiché, ex. "H", "RER D". */
        val lineLabel: String,
        /** MonitoringRef de l'arrêt de montée (zone d'arrêt pour les gares SNCF). */
        val boardStopRef: String,
        /** MonitoringRef de l'arrêt de descente. */
        val alightStopRef: String,
        val boardLabel: String,
        val alightLabel: String,
        /** Durée théorique, utilisée en repli si l'arrivée n'est pas trouvée en temps réel. */
        val typicalRide: Duration,
        /** Marge avant CE segment quand on arrive d'un autre Ride (correspondance). */
        val transferMargin: Duration = Duration.ZERO,
        /**
         * Filtre optionnel : sous-chaîne attendue dans la destination du train.
         * Inutile quand l'arrêt de descente a des données (le sens est déduit du rapprochement
         * des trains), mais permet d'accepter une arrivée estimée quand elles manquent.
         */
        val directionFilter: String? = null,
        /**
         * Active le repli par fréquence, pour les lignes dont le temps réel ne couvre que quelques minutes
         * (métro : ~4 passages par quai). Si aucun passage connu ne convient, le départ est estimé
         * au pire à « dernier passage connu (ou heure d'arrivée sur le quai) + fréquence ».
         * La fréquence est MESURÉE : plus grand écart entre les départs connus (dans la bonne direction).
         * Cette valeur n'est utilisée que si la mesure est impossible (moins de 2 départs connus).
         * Null = pas de repli (le segment est impossible sans donnée temps réel).
         */
        val fallbackHeadway: Duration? = null,
    ) : Segment
}
