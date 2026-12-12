package fr.enorart.planb.prim

import fr.enorart.planb.core.engine.RoutePlanner
import fr.enorart.planb.core.model.ArrivalSource
import fr.enorart.planb.core.model.RouteOption
import fr.enorart.planb.core.model.Segment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

/**
 * Non-régression sur de vraies réponses du samedi 05/12/2026 à 16:01 (15:01 UTC), signalée en suivi : « le départ du
 * M13 reste estimé à moins de 10 min ». Deux causes :
 * - filtre de direction « Saint-Denis - Université » (Navitia) contre « Saint-Denis-Université » (temps réel) :
 *   aucun M13 vers Saint-Denis retenu à Saint-Lazare ;
 * - numéros de train différents d'une gare à l'autre pour le M13 (« 170.A » à Saint-Lazare, « 177.A » à Porte de
 *   Saint-Ouen pour le même train) : le train, absent de la descente, passait pour ne pas s'y arrêter.
 */
class M13NumbersPlanTest {

    private val now = Instant.parse("2026-12-05T15:01:36Z")
    private val m13 = "STIF:Line::C01383:"
    private val saintLazare = "STIF:StopArea:SP:462374:"
    private val porteDeSaintOuen = "STIF:StopArea:SP:44525:"

    private val snapshot = mapOf(
        saintLazare to StopMonitoringParser.parse(Fixtures.read("stop-monitoring_saint-lazare-m13_2026-12-05T1501Z.json"), saintLazare),
        porteDeSaintOuen to StopMonitoringParser.parse(Fixtures.read("stop-monitoring_porte-de-saint-ouen-m13_2026-12-05T1501Z.json"), porteDeSaintOuen),
    )

    /** Le trajet M13 de l'option « M13 + M14 », tel qu'enregistré (filtre et durée venant de Navitia). */
    private val ride = Segment.Ride(
        m13, "M13", saintLazare, porteDeSaintOuen, "Saint-Lazare", "Porte de Saint-Ouen",
        typicalRide = Duration.ofSeconds(413),
        directionFilter = "Saint-Denis - Université",
        fallbackHeadway = Duration.ofMinutes(5),
    )

    @Test
    fun `les numeros ne se retrouvent pas d'une gare a l'autre`() {
        val board = snapshot.getValue(saintLazare).filter { it.lineRef == m13 }.mapNotNull { it.journeyRef }.toSet()
        val alight = snapshot.getValue(porteDeSaintOuen).filter { it.lineRef == m13 }.mapNotNull { it.journeyRef }.toSet()
        assertTrue(board.isNotEmpty() && alight.isNotEmpty())
        assertTrue(board.intersect(alight).isEmpty())
    }

    @Test
    fun `premier M13 vers Saint-Denis - depart temps reel, arrivee lue par l'heure a Porte de Saint-Ouen`() {
        val plan = RoutePlanner().plan(RouteOption("o", "M13", listOf(ride)), snapshot, now)
        val leg = plan.itineraries.first().rideLegs.single()

        assertFalse(leg.departureEstimated)
        assertEquals("Saint-Denis-Université", leg.destinationName)
        assertEquals(Instant.parse("2026-12-05T15:05:11Z"), leg.departure.truncatedTo(java.time.temporal.ChronoUnit.SECONDS))
        // 16:05:11 + 6 min 53 s = 16:12:04 attendu ; le M13 vers Saint-Denis le plus proche arrive à 16:11:32.
        assertEquals(ArrivalSource.REAL_TIME, leg.arrivalSource)
        assertEquals(Instant.parse("2026-12-05T15:11:32Z"), leg.arrival.truncatedTo(java.time.temporal.ChronoUnit.SECONDS))
    }
}
