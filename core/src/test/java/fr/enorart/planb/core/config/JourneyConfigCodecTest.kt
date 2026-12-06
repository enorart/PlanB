package fr.enorart.planb.core.config

import fr.enorart.planb.core.model.Segment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.Duration

class JourneyConfigCodecTest {

    private fun read(name: String) = javaClass.getResource("/$name")!!.readText(Charsets.UTF_8)

    @Test
    fun `aller-retour - les trajets sont restitues a l'identique`() {
        val text = JourneyConfigCodec.encode(SampleJourneys.ALL)
        assertEquals(SampleJourneys.ALL, JourneyConfigCodec.decode(text))
        assertTrue(text.contains("\"version\": 1"))
    }

    @Test
    fun `fichier de reference v1 - toujours lisible`() {
        // Ce fichier représente des données d'utilisateurs déjà enregistrées : ne pas le modifier.
        // S'il ne se lit plus, c'est qu'un changement de code casse la compatibilité → écrire une migration.
        val journeys = JourneyConfigCodec.decode(read("journeys_v1.json"))
        val option = journeys.single().options.single()
        assertEquals("H + RER C + M14", option.name)
        assertEquals(null, journeys.single().origin)   // champ ajouté après coup : absent = null, sans migration
        val walk = option.segments[0] as Segment.Walk
        assertEquals(Duration.ofMinutes(8), walk.duration)
        val metro = option.segments[2] as Segment.Ride
        assertEquals("STIF:Line::C01384:", metro.lineRef)
        assertEquals(Duration.ofMinutes(4), metro.transferMargin)
        assertEquals("Pleyel", metro.directionFilter)
        assertEquals(Duration.ofMinutes(4), metro.fallbackHeadway)
        assertEquals(null, (option.segments[1] as Segment.Ride).fallbackHeadway)
    }

    @Test
    fun `champs optionnels absents - valeurs par defaut`() {
        val text = """
            {"version": 1, "journeys": [{"id": "aller", "name": "Aller", "options": [{"id": "o", "name": "O", "segments": [
              {"type": "ride", "line_ref": "L", "line_label": "L", "board_stop_ref": "A", "alight_stop_ref": "B",
               "board_label": "A", "alight_label": "B", "typical_ride_s": 300}
            ]}]}]}
        """.trimIndent()
        val ride = JourneyConfigCodec.decode(text).single().options.single().segments.single() as Segment.Ride
        assertEquals(Duration.ZERO, ride.transferMargin)
        assertEquals(null, ride.directionFilter)
        assertEquals(null, ride.fallbackHeadway)
    }

    @Test
    fun `champ inconnu (version future compatible) - ignore`() {
        val text = """{"version": 1, "nouveau": true, "journeys": [{"id": "aller", "name": "Aller", "couleur": "bleu", "options": []}]}"""
        assertEquals("Aller", JourneyConfigCodec.decode(text).single().name)
    }

    @Test
    fun `version plus recente que l'application - erreur explicite`() {
        assertConfigError("""{"version": 99, "journeys": []}""", "plus récente")
    }

    @Test
    fun `fichier illisible ou sans version - erreur explicite`() {
        assertConfigError("pas du json", "illisible")
        assertConfigError("""{"journeys": []}""", "version")
    }

    private fun assertConfigError(text: String, expected: String) {
        try {
            JourneyConfigCodec.decode(text)
            fail("Erreur attendue")
        } catch (e: JourneyConfigException) {
            assertTrue(e.message, e.message!!.contains(expected))
        }
    }
}
