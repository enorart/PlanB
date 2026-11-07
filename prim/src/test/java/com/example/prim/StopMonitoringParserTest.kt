package com.example.prim

import com.example.core.config.HardcodedJourneys.Lines
import com.example.core.config.HardcodedJourneys.Stops
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class StopMonitoringParserTest {

    @Test
    fun `taverny - champs principaux et doublons supprimes`() {
        val visits = StopMonitoringParser.parse(Fixtures.read(Fixtures.TAVERNY), Stops.TAVERNY)

        assertEquals(12, visits.size) // 13 passages bruts dont 1 doublon
        assertTrue(visits.all { it.lineRef == Lines.H && it.stopRef == Stops.TAVERNY })
        val v = visits.single { it.journeyRef!!.contains("1fd601c3") }
        assertEquals("Paris Gare du Nord", v.destinationName)
        assertEquals(Instant.parse("2026-11-07T15:31:00Z"), v.expectedDeparture)
        assertEquals(Instant.parse("2026-11-07T15:31:00Z"), v.aimedDeparture)
        assertEquals(Instant.parse("2026-11-07T15:30:20Z"), v.expectedArrival)
        assertFalse(v.cancelled)
        assertEquals("2", v.platform)
    }

    @Test
    fun `gare du nord - plusieurs lignes, annulations, terminus sans depart`() {
        val visits = StopMonitoringParser.parse(Fixtures.read(Fixtures.GARE_DU_NORD), Stops.GARE_DU_NORD)

        assertTrue(visits.any { it.lineRef == Lines.H })
        assertTrue(visits.any { it.lineRef == Lines.RER_D })
        assertTrue(visits.any { it.cancelled })
        // Le H 1fd601c3 termine à Gare du Nord : arrivée sans départ.
        val h = visits.first { it.journeyRef!!.contains("1fd601c3") }
        assertEquals(Instant.parse("2026-11-07T16:02:10Z"), h.arrivalTime)
        assertNull(h.departureTime)
    }

    @Test
    fun `json tolerant - champs absents, texte nu et cles inconnues`() {
        val body = """
            {"Siri":{"ServiceDelivery":{"Inconnu":1,"StopMonitoringDelivery":[{"MonitoredStopVisit":[
              {"MonitoredVehicleJourney":{"LineRef":"L","DestinationName":{"value":"X"},
                "MonitoredCall":{"ExpectedDepartureTime":"2026-11-07T16:00:00+01:00","DepartureStatus":"cancelled"}}},
              {"MonitoredVehicleJourney":{"MonitoredCall":{}}}
            ]}]}}}
        """.trimIndent()
        val visits = StopMonitoringParser.parse(body, "S")
        assertEquals(1, visits.size) // le passage sans LineRef est ignoré
        val v = visits.single()
        assertEquals("X", v.destinationName)
        assertNull(v.journeyRef)
        assertEquals(Instant.parse("2026-11-07T15:00:00Z"), v.expectedDeparture)
        assertTrue(v.cancelled)
    }

    @Test
    fun `reponse vide`() {
        assertTrue(StopMonitoringParser.parse("{}", "S").isEmpty())
    }
}
