package fr.enorart.planb.core.config

import fr.enorart.planb.core.model.Journey
import fr.enorart.planb.core.source.JourneyRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JourneyStoreTest {

    private class MemoryRepository(var stored: List<Journey>) : JourneyRepository {
        var loads = 0
        var saves = 0
        override suspend fun load(): List<Journey> { loads++; return stored }
        override suspend fun save(journeys: List<Journey>) { saves++; stored = journeys }
    }

    @Test
    fun `chargement unique puis etat en memoire`() = runBlocking {
        val repo = MemoryRepository(SampleJourneys.ALL)
        val store = JourneyStore(repo)
        assertNull(store.journeys.value)   // pas encore lu
        assertEquals(SampleJourneys.ALL, store.load())
        assertEquals(SampleJourneys.ALL, store.load())
        assertEquals(1, repo.loads)
        assertEquals(SampleJourneys.ALL, store.journeys.value)
    }

    @Test
    fun `mise a jour - enregistree et diffusee`() = runBlocking {
        val repo = MemoryRepository(SampleJourneys.ALL)
        val store = JourneyStore(repo)
        store.update { list -> list.filter { it.id != "retour" } }
        val expected = SampleJourneys.ALL.take(1)
        assertEquals(expected, repo.stored)
        assertEquals(expected, store.journeys.value)
        assertEquals(1, repo.saves)
    }
}
