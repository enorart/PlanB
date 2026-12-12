package fr.enorart.planb

import fr.enorart.planb.core.config.JourneyConfigCodec
import fr.enorart.planb.core.config.JourneyRole
import fr.enorart.planb.core.model.Segment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Vérifie l'asset des trajets de premier lancement (tests JVM, répertoire de travail = module app).
 */
class DefaultJourneysAssetTest {

    private val debugAsset = File("src/debug/assets/${DefaultJourneys.ASSET}")

    /** Trajets du développeur ; l'asset est facultatif (ignoré par git) : test sauté s'il est absent. */
    private fun debugAssetText(): String {
        assumeTrue("asset debug absent (facultatif)", debugAsset.exists())
        return debugAsset.readText(Charsets.UTF_8)
    }

    @Test
    fun `asset debug - lisible et conforme au format courant`() {
        val journeys = JourneyConfigCodec.decode(debugAssetText())
        // Exactement l'Aller puis le Retour (identifiants de rôle), comme les crée l'application.
        assertEquals(JourneyRole.entries.map { it.id }, journeys.map { it.id })
        assertEquals(JourneyRole.entries.map { it.label }, journeys.map { it.name })
        assertTrue(journeys.all { it.options.isNotEmpty() })
        // Chaque option commence et finit par une marche, avec au moins un trajet en transport.
        journeys.flatMap { it.options }.forEach { option ->
            assertTrue(option.name, option.segments.first() is Segment.Walk)
            assertTrue(option.name, option.segments.last() is Segment.Walk)
            assertTrue(option.name, option.segments.any { it is Segment.Ride })
            // Gares traversées connues (info trafic), de la montée à la descente.
            option.segments.filterIsInstance<Segment.Ride>().forEach { ride ->
                assertEquals(option.name, ride.boardStopRef, ride.via.first().stopRef)
                assertEquals(option.name, ride.alightStopRef, ride.via.last().stopRef)
            }
        }
        // Identifiants d'options uniques (clé de l'état déplié à l'écran).
        val ids = journeys.flatMap { it.options }.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun `asset debug - aller-retour encodage sans perte`() {
        val journeys = JourneyConfigCodec.decode(debugAssetText())
        assertEquals(journeys, JourneyConfigCodec.decode(JourneyConfigCodec.encode(journeys)))
    }

    @Test
    fun `version release - aucun trajet embarque`() {
        // Les trajets du développeur ne doivent jamais partir dans la version publiée.
        assertFalse(File("src/main/assets/${DefaultJourneys.ASSET}").exists())
        assertFalse(File("src/release/assets/${DefaultJourneys.ASSET}").exists())
    }
}
