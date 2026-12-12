package fr.enorart.planb.core.source

import fr.enorart.planb.core.model.ApiQuota
import fr.enorart.planb.core.model.LineStop
import fr.enorart.planb.core.model.Place
import fr.enorart.planb.core.model.RideCheck
import fr.enorart.planb.core.model.SearchFilters
import fr.enorart.planb.core.model.TransitLine
import fr.enorart.planb.core.model.TransitMode
import fr.enorart.planb.core.model.TripProposal
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class CachingTripSearchTest {

    private class CountingSource : TripSearchSource {
        val calls = mutableListOf<String>()
        var failNext = false
        override var lastQuota: ApiQuota? = null
        override suspend fun searchPlaces(query: String): List<Place> { calls += "places"; return emptyList() }
        override suspend fun findOptions(from: Place, to: Place, at: Instant, filters: SearchFilters): List<TripProposal> {
            calls += "options"; return emptyList()
        }
        override suspend fun listLines(): List<TransitLine> {
            calls += "lines"
            if (failNext) { failNext = false; error("réseau") }
            lastQuota = ApiQuota(999, 1000)
            return listOf(TransitLine("H", TransitMode.TRAIN, setOf("L:H")))
        }
        override suspend fun lineStops(lineRef: String): List<LineStop> {
            calls += "stops $lineRef"; return listOf(LineStop("Gare $lineRef", "S:$lineRef", "Z:$lineRef"))
        }
        override suspend fun checkRide(lineRef: String, board: LineStop, alight: LineStop, at: Instant): RideCheck {
            calls += "check"; return RideCheck.Impossible("non")
        }
    }

    private val source = CountingSource()
    private val cached = CachingTripSearch(source)

    @Test
    fun `lignes et gares chargees une seule fois, une fois par ligne`() = runBlocking {
        val first = cached.listLines()
        assertEquals(first, cached.listLines())
        cached.lineStops("L:H")
        cached.lineStops("L:H")
        cached.lineStops("L:D")
        assertEquals(listOf("lines", "stops L:H", "stops L:D"), source.calls)
        assertEquals(ApiQuota(999, 1000), cached.lastQuota)   // quota de la source
    }

    @Test
    fun `demandes simultanees - un seul appel`() = runBlocking {
        (1..3).map { async { cached.listLines() } }.awaitAll()
        assertEquals(listOf("lines"), source.calls)
    }

    @Test
    fun `recherches et verifications jamais mises en cache, echec non memorise`() = runBlocking {
        val stop = LineStop("A", "S:A", "Z:A")
        repeat(2) { cached.checkRide("L:H", stop, stop, Instant.EPOCH) }
        repeat(2) { cached.searchPlaces("Taverny") }
        source.failNext = true
        runCatching { cached.listLines() }
        cached.listLines()
        assertEquals(listOf("check", "check", "places", "places", "lines", "lines"), source.calls)
    }
}
