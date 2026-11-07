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
        const val EPINAY_VILLETANEUSE = "STIF:StopArea:SP:43078:"
        const val SAINT_DENIS = "STIF:StopArea:SP:412743:"     // gare de Saint-Denis (ligne H)
    }

    private const val HOME_TO_TAVERNY = "Domicile → Gare de Taverny"
    private const val STADE_DE_FRANCE_TO_WORK = "Stade de France → Travail"
    private const val PLEYEL_TO_WORK = "Saint-Denis Pleyel → Travail"
    private const val SAINT_DENIS_TO_WORK = "Saint-Denis → Travail"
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

    /**
     * H jusqu'à Épinay-Villetaneuse, puis un autre H qui s'arrête à Saint-Denis.
     * En semaine aux heures de pointe, les H venant de Taverny (missions AREP, AREV) ne s'arrêtent pas
     * à Saint-Denis (vérifié dans les horaires théoriques GTFS du lundi 09/11/2026) : il faut changer
     * pour une autre mission (AOSA, AFOI, ADDO…, souvent voie 4). Aucune règle spéciale : le moteur ne
     * retient que les trains présents dans les données de Saint-Denis. Quand le H de Taverny s'y arrête
     * (samedi, heures creuses), le moteur propose de rester à bord.
     */
    val ALLER_H_EPINAY_H = RouteOption(
        id = "aller-h-epinay-h",
        name = "H + H",
        segments = listOf(
            Segment.Walk(Duration.ofMinutes(8), HOME_TO_TAVERNY),
            Segment.Ride(
                lineRef = Lines.H,
                lineLabel = "H",
                boardStopRef = Stops.TAVERNY,
                alightStopRef = Stops.EPINAY_VILLETANEUSE,
                boardLabel = "Taverny",
                alightLabel = "Épinay-Villetaneuse",
                typicalRide = Duration.ofMinutes(20),
            ),
            Segment.Ride(
                lineRef = Lines.H,
                lineLabel = "H",
                boardStopRef = Stops.EPINAY_VILLETANEUSE,
                alightStopRef = Stops.SAINT_DENIS,
                boardLabel = "Épinay-Villetaneuse",
                alightLabel = "Saint-Denis",
                typicalRide = Duration.ofMinutes(3),
                transferMargin = Duration.ofMinutes(2),
            ),
            Segment.Walk(Duration.ofMinutes(20), SAINT_DENIS_TO_WORK),
        ),
    )

    val ALLER = Journey(
        id = "aller",
        name = "Aller",
        options = listOf(ALLER_H_RER_D, ALLER_H_RER_C_M14, ALLER_H_EPINAY_H),
    )

    // ------------------------------------------------------------------------------------------
    // Retour : mêmes options en sens inverse. Départs de gares différentes, arrivée commune à Taverny :
    // chaque option a son propre « Partir à ».
    // symétriques avec l'Aller.
    // ------------------------------------------------------------------------------------------

    private const val TAVERNY_TO_HOME = "Gare de Taverny → Domicile"
    private const val WORK_TO_STADE_DE_FRANCE = "Travail → Stade de France"
    private const val WORK_TO_PLEYEL = "Travail → Saint-Denis Pleyel"
    private const val WORK_TO_SAINT_DENIS = "Travail → Saint-Denis"

    val RETOUR_RER_D_H = RouteOption(
        id = "retour-rerd-h",
        name = "RER D + H",
        segments = listOf(
            Segment.Walk(Duration.ofMinutes(15), WORK_TO_STADE_DE_FRANCE),
            Segment.Ride(
                lineRef = Lines.RER_D,
                lineLabel = "RER D",
                boardStopRef = Stops.STADE_DE_FRANCE,
                alightStopRef = Stops.GARE_DU_NORD,
                boardLabel = "Stade de France",
                alightLabel = "Gare du Nord",
                typicalRide = Duration.ofMinutes(5),
            ),
            Segment.Ride(
                lineRef = Lines.H,
                lineLabel = "H",
                boardStopRef = Stops.GARE_DU_NORD,
                alightStopRef = Stops.TAVERNY,
                boardLabel = "Gare du Nord",
                alightLabel = "Taverny",
                typicalRide = Duration.ofMinutes(31),
                transferMargin = Duration.ofMinutes(4),
            ),
            Segment.Walk(Duration.ofMinutes(8), TAVERNY_TO_HOME),
        ),
    )

    val RETOUR_M14_RER_C_H = RouteOption(
        id = "retour-m14-rerc-h",
        name = "M14 + RER C + H",
        segments = listOf(
            Segment.Walk(Duration.ofMinutes(5), WORK_TO_PLEYEL),
            Segment.Ride(
                lineRef = Lines.M14,
                lineLabel = "M14",
                boardStopRef = Stops.SAINT_DENIS_PLEYEL_M14,
                alightStopRef = Stops.SAINT_OUEN_M14,
                boardLabel = "Saint-Denis Pleyel",
                alightLabel = "Saint-Ouen",
                typicalRide = Duration.ofMinutes(4),
                // Pas de filtre de direction : Pleyel est le terminus, tous les départs vont vers le sud.
                fallbackHeadway = Duration.ofMinutes(4),
            ),
            Segment.Ride(
                lineRef = Lines.RER_C,
                lineLabel = "RER C",
                boardStopRef = Stops.SAINT_OUEN_RER,
                alightStopRef = Stops.ERMONT_EAUBONNE,
                boardLabel = "Saint-Ouen",
                alightLabel = "Ermont-Eaubonne",
                typicalRide = Duration.ofMinutes(15),
                transferMargin = Duration.ofMinutes(4),
            ),
            Segment.Ride(
                lineRef = Lines.H,
                lineLabel = "H",
                boardStopRef = Stops.ERMONT_EAUBONNE,
                alightStopRef = Stops.TAVERNY,
                boardLabel = "Ermont-Eaubonne",
                alightLabel = "Taverny",
                typicalRide = Duration.ofMinutes(11),
                transferMargin = Duration.ofMinutes(2),
            ),
            Segment.Walk(Duration.ofMinutes(8), TAVERNY_TO_HOME),
        ),
    )

    /** H jusqu'à Épinay-Villetaneuse, puis un H qui s'arrête à Taverny (ou rester à bord s'il y va). */
    val RETOUR_H_EPINAY_H = RouteOption(
        id = "retour-h-epinay-h",
        name = "H + H",
        segments = listOf(
            Segment.Walk(Duration.ofMinutes(20), WORK_TO_SAINT_DENIS),
            Segment.Ride(
                lineRef = Lines.H,
                lineLabel = "H",
                boardStopRef = Stops.SAINT_DENIS,
                alightStopRef = Stops.EPINAY_VILLETANEUSE,
                boardLabel = "Saint-Denis",
                alightLabel = "Épinay-Villetaneuse",
                typicalRide = Duration.ofMinutes(3),
            ),
            Segment.Ride(
                lineRef = Lines.H,
                lineLabel = "H",
                boardStopRef = Stops.EPINAY_VILLETANEUSE,
                alightStopRef = Stops.TAVERNY,
                boardLabel = "Épinay-Villetaneuse",
                alightLabel = "Taverny",
                typicalRide = Duration.ofMinutes(20),
                transferMargin = Duration.ofMinutes(2),
            ),
            Segment.Walk(Duration.ofMinutes(8), TAVERNY_TO_HOME),
        ),
    )

    val RETOUR = Journey(
        id = "retour",
        name = "Retour",
        options = listOf(RETOUR_RER_D_H, RETOUR_M14_RER_C_H, RETOUR_H_EPINAY_H),
    )

    val ALL: List<Journey> = listOf(ALLER, RETOUR)
}
