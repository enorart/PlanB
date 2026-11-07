package com.example.core.config

import com.example.core.model.Journey
import com.example.core.model.RouteOption
import com.example.core.model.Segment
import java.time.Duration

/**
 * Trajets de l'utilisateur, en dur pour la v1.
 * Identifiants : gares SNCF interrogées par zone d'arrêt (StopArea), les StopPoint (quais) ne renvoient rien.
 */
object HardcodedJourneys {

    object Lines {
        const val H = "STIF:Line::C01737:"       // branche de Taverny
        const val RER_D = "STIF:Line::C01728:"
    }

    object Stops {
        const val TAVERNY = "STIF:StopArea:SP:43206:"
        const val GARE_DU_NORD = "STIF:StopArea:SP:462394:"
        const val STADE_DE_FRANCE = "STIF:StopArea:SP:43204:"   // Stade de France Saint-Denis
    }

    val ALLER_H_RER_D = RouteOption(
        id = "aller-h-rerd",
        name = "H + RER D",
        segments = listOf(
            // TODO marche domicile → gare de Taverny (non intégrée pour l'instant)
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
                transferMargin = Duration.ofMinutes(5), // TODO ajuster : correspondance H (surface) → RER D (souterrain)
            ),
            // TODO marche gare Stade de France → travail
        ),
    )

    val ALLER = Journey(id = "aller", name = "Aller", options = listOf(ALLER_H_RER_D))

    val ALL: List<Journey> = listOf(ALLER)
}
