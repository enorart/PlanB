package com.example.core.config

import com.example.core.model.Journey
import com.example.core.model.RouteOption
import com.example.core.model.Segment
import java.time.Duration

/**
 * Trajets de l'utilisateur, en dur pour la v1.
 * Identifiants : gares SNCF interrogées par zone d'arrêt (StopArea, type railStation) ;
 * les StopPoint (quais) SNCF ne renvoient rien. Métro : zone d'arrêt de type metroStation.
 */
object HardcodedJourneys {

    object Lines {
        const val H = "STIF:Line::C01737:"       // branche de Taverny
        const val RER_C = "STIF:Line::C01727:"
        const val RER_D = "STIF:Line::C01728:"
        const val M14 = "STIF:Line::C01384:"
    }

    object Stops {
        const val TAVERNY = "STIF:StopArea:SP:43206:"
        const val ERMONT_EAUBONNE = "STIF:StopArea:SP:47898:"   // gare (473092 = arrêt de bus)
        const val GARE_DU_NORD = "STIF:StopArea:SP:462394:"
        const val STADE_DE_FRANCE = "STIF:StopArea:SP:43204:"   // Stade de France Saint-Denis
        const val SAINT_OUEN_RER = "STIF:StopArea:SP:43203:"
        const val SAINT_OUEN_M14 = "STIF:StopArea:SP:480289:"
        const val SAINT_DENIS_PLEYEL_M14 = "STIF:StopArea:SP:490775:"
    }

    private const val HOME_TO_TAVERNY = "Domicile → Gare de Taverny"
    private const val STADE_DE_FRANCE_TO_WORK = "Stade de France → Travail"
    private const val PLEYEL_TO_WORK = "Saint-Denis Pleyel → Travail"
    val ALLER_H_RER_D = RouteOption(
        id = "aller-h-rerd",
        name = "H + RER D",
        segments = listOf(
            Segment.Walk(Duration.ofMinutes(8), HOME_TO_TAVERNY),
            Segment.Ride(
                lineRef = Lines.H,
                lineLabel = "H",
                boardStopRef = Stops.TAVERNY,
                alightStopRef = Stops.GARE_DU_NORD,
                boardLabel = "Taverny",
                alightLabel = "Gare du Nord",
                typicalRide = Duration.ofMinutes(31),
            ),
            Segment.Ride(
                lineRef = Lines.RER_D,
                lineLabel = "RER D",
                boardStopRef = Stops.GARE_DU_NORD,
                alightStopRef = Stops.STADE_DE_FRANCE,
                boardLabel = "Gare du Nord",
                alightLabel = "Stade de France",
                typicalRide = Duration.ofMinutes(5),
                transferMargin = Duration.ofMinutes(4),
            ),
            Segment.Walk(Duration.ofMinutes(15), STADE_DE_FRANCE_TO_WORK),
        ),
    )

    val ALLER_H_RER_C_M14 = RouteOption(
        id = "aller-h-rerc-m14",
        name = "H + RER C + M14",
        segments = listOf(
            Segment.Walk(Duration.ofMinutes(8), HOME_TO_TAVERNY),
            Segment.Ride(
                lineRef = Lines.H,
                lineLabel = "H",
                boardStopRef = Stops.TAVERNY,
                alightStopRef = Stops.ERMONT_EAUBONNE,
                boardLabel = "Taverny",
                alightLabel = "Ermont-Eaubonne",
                typicalRide = Duration.ofMinutes(11),
            ),
            Segment.Ride(
                lineRef = Lines.RER_C,
                lineLabel = "RER C",
                boardStopRef = Stops.ERMONT_EAUBONNE,
                alightStopRef = Stops.SAINT_OUEN_RER,
                boardLabel = "Ermont-Eaubonne",
                alightLabel = "Saint-Ouen",
                typicalRide = Duration.ofMinutes(15),
                transferMargin = Duration.ofMinutes(2),
            ),
            Segment.Ride(
                lineRef = Lines.M14,
                lineLabel = "M14",
                boardStopRef = Stops.SAINT_OUEN_M14,
                alightStopRef = Stops.SAINT_DENIS_PLEYEL_M14,
                boardLabel = "Saint-Ouen",
                alightLabel = "Saint-Denis Pleyel",
                typicalRide = Duration.ofMinutes(4),
                transferMargin = Duration.ofMinutes(4),
                // Indispensable : un métro en sens inverse déjà reparti de Pleyel n'y est plus listé,
                // le rapprochement ne peut donc pas l'écarter.
                directionFilter = "Pleyel",
                // Le temps réel métro ne couvre que ~10 min : au-delà, départ estimé au pire une fréquence
                // après le dernier passage connu. Fréquence = plus grand écart entre les prochains départs ;
                // cette valeur ne sert que si elle ne peut pas être mesurée (moins de 2 départs connus).
                fallbackHeadway = Duration.ofMinutes(4),
            ),
            Segment.Walk(Duration.ofMinutes(5), PLEYEL_TO_WORK),
        ),
    )

    val ALLER = Journey(
        id = "aller",
        name = "Aller",
        options = listOf(ALLER_H_RER_D, ALLER_H_RER_C_M14),
    )

    val ALL: List<Journey> = listOf(ALLER)
}
