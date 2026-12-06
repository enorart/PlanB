package fr.enorart.planb.core.config

import fr.enorart.planb.core.model.Journey
import fr.enorart.planb.core.model.JourneyPlace
import fr.enorart.planb.core.model.RouteOption
import fr.enorart.planb.core.model.Segment
import java.time.Duration

/** Trajets fictifs pour les tests du stockage (couvrent tous les champs, y compris optionnels). */
object SampleJourneys {
    private fun min(m: Long) = Duration.ofMinutes(m)

    val ALL: List<Journey> = listOf(
        Journey(
            "aller", "Aller",
            listOf(
                RouteOption(
                    "train-metro", "Train + Métro",
                    listOf(
                        Segment.Walk(min(8), "Domicile → Gare A"),
                        Segment.Ride("L:TRAIN", "T", "S:A", "S:B", "Gare A", "Gare B", min(20)),
                        Segment.Ride(
                            "L:METRO", "M", "S:B2", "S:C", "Gare B", "Station C", min(4),
                            transferMargin = min(3), directionFilter = "C", fallbackHeadway = min(4),
                        ),
                        Segment.Walk(min(5), "Station C → Travail"),
                    ),
                ),
            ),
            origin = JourneyPlace("Domicile", 2.2218, 49.0254),
            destination = JourneyPlace("Travail", 2.356, 48.92),
        ),
        Journey("retour", "Retour", emptyList()),
    )
}
