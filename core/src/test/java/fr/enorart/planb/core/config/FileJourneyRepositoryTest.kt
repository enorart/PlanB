package fr.enorart.planb.core.config

import fr.enorart.planb.core.model.Journey
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class FileJourneyRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val clock = Clock.fixed(Instant.parse("2026-11-09T08:00:00Z"), ZoneOffset.UTC)
    private val defaults = SampleJourneys.ALL

    private fun repo(file: File) = FileJourneyRepository(file, clock) { defaults }

    @Test
    fun `premier lancement - trajets par defaut enregistres`() = runBlocking {
        val file = File(tmp.root, "journeys.json")
        assertEquals(defaults, repo(file).load())
        assertTrue(file.exists())
        assertEquals(defaults, JourneyConfigCodec.decode(file.readText()))
    }

    @Test
    fun `persistance - une nouvelle instance relit les modifications`() = runBlocking {
        val file = File(tmp.root, "journeys.json")
        val edited = listOf(Journey("aller", "Aller", defaults.first().options.take(1)))
        repo(file).save(edited)
        assertEquals(edited, repo(file).load())
    }

    @Test
    fun `ecriture atomique - pas de fichier temporaire residuel`() = runBlocking {
        val file = File(tmp.root, "journeys.json")
        repo(file).save(defaults)
        repo(file).save(defaults.take(1))
        assertFalse(File(tmp.root, "journeys.json.tmp").exists())
        assertEquals(defaults.take(1), repo(file).load())
    }

    @Test
    fun `fichier corrompu - mis de cote, jamais ecrase, trajets par defaut charges`() = runBlocking {
        val file = File(tmp.root, "journeys.json")
        file.writeText("{ contenu abîmé")
        assertEquals(defaults, repo(file).load())
        val aside = File(tmp.root, "journeys.json.corrupt-${clock.millis()}")
        assertTrue(aside.exists())
        assertEquals("{ contenu abîmé", aside.readText())
        assertEquals(defaults, JourneyConfigCodec.decode(file.readText()))
    }
}
