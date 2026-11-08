package com.example.prim

import com.example.core.model.ApiQuota
import com.example.core.model.Place
import com.example.core.model.SearchFilters
import com.example.core.model.TransitMode
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.Instant

class NavitiaClientTest {

    private val fakeKey = "fake-test-key"
    private val home = Place("h", "Domicile", Place.Kind.ADDRESS, 2.221793, 49.025446)
    private val work = Place("w", "Travail", Place.Kind.ADDRESS, 2.356, 48.92)
    private val monday8h = Instant.parse("2026-11-09T07:00:00Z")   // 08:00 heure de Paris

    private fun client(
        status: HttpStatusCode,
        body: String = "{}",
        quota: Boolean = true,
        onRequest: (HttpRequestData) -> Unit = {},
    ) = NavitiaClient(
        apiKey = fakeKey,
        httpClient = HttpClient(MockEngine { request ->
            onRequest(request)
            val headers = buildList {
                add(HttpHeaders.ContentType to listOf("application/json"))
                if (quota) {
                    add("x-ratelimit-limit-day" to listOf("1000"))
                    add("x-ratelimit-remaining-day" to listOf("991"))
                }
            }
            respond(body, status, headersOf(*headers.toTypedArray()))
        }),
    )

    @Test
    fun `itineraires - cle en en-tete, parametres, quota lu`() = runTest {
        var seen: HttpRequestData? = null
        val navitia = client(HttpStatusCode.OK, Fixtures.read("navitia/journeys_taverny_stade-de-france.json")) { seen = it }
        assertNull(navitia.lastQuota)

        val proposals = navitia.findOptions(home, work, monday8h, SearchFilters(excludedLineRefs = setOf("STIF:Line::C01743:")))

        val request = seen!!
        assertEquals(fakeKey, request.headers["apikey"])
        assertTrue(request.url.toString().startsWith("https://prim.iledefrance-mobilites.fr/marketplace/v2/navitia/journeys"))
        val params = request.url.parameters
        assertEquals("2.221793;49.025446", params["from"])   // lon;lat
        assertEquals("2.356000;48.920000", params["to"])
        assertEquals("20261109T080000", params["datetime"])   // heure locale de Paris
        assertEquals("base_schedule", params["data_freshness"])
        assertEquals("true", params["disable_geojson"])
        // Bus toujours exclus, puis les lignes demandées converties au format Navitia.
        assertEquals(listOf("physical_mode:Bus", "line:IDFM:C01743"), params.getAll("forbidden_uris[]"))
        assertFalse(request.url.toString().contains(fakeKey))   // la clé ne part jamais dans l'URL

        assertEquals(listOf("H + RER D"), proposals.map { it.option.name })
        assertEquals("Domicile → Taverny", (proposals.single().option.segments.first() as com.example.core.model.Segment.Walk).label)
        assertEquals(ApiQuota(remainingToday = 991, limitPerDay = 1000), navitia.lastQuota)
    }

    @Test
    fun `filtres - familles en modes physiques, lignes en lignes Navitia, sans limite`() = runTest {
        var seen: HttpRequestData? = null
        val filters = SearchFilters(
            excludedModes = setOf(TransitMode.TRAM, TransitMode.TRAIN),
            excludedLineRefs = setOf("STIF:Line::C01728:", "STIF:Line::C01384:"),
        )
        client(HttpStatusCode.NotFound, """{"error": {"id": "no_solution"}}""") { seen = it }
            .findOptions(home, work, monday8h, filters)
        assertEquals(
            listOf(
                "physical_mode:Bus",
                "physical_mode:LocalTrain", "physical_mode:Train", "physical_mode:Tramway",
                "line:IDFM:C01384", "line:IDFM:C01728",
            ),
            seen!!.url.parameters.getAll("forbidden_uris[]"),
        )
    }

    @Test
    fun `lignes - un appel sans bus, regroupees par famille et libelle`() = runTest {
        var seen: HttpRequestData? = null
        // Vraie réponse (08/11/2026) : 59 lignes hors bus.
        val lines = client(HttpStatusCode.OK, Fixtures.read("navitia/lines_sans-bus.json")) { seen = it }.listLines()
        val params = seen!!.url.parameters
        assertTrue(seen!!.url.encodedPath.endsWith("/lines"))
        assertEquals("0", params["depth"])
        assertEquals(listOf("physical_mode:Bus"), params.getAll("forbidden_uris[]"))

        fun labels(mode: TransitMode) = lines.filter { it.mode == mode }.map { it.label }
        assertEquals(listOf("RER A", "RER B", "RER C", "RER D", "RER E"), labels(TransitMode.RER))
        assertEquals(listOf("H", "J", "K", "L", "N", "P", "R", "TER", "U", "V"), labels(TransitMode.TRAIN))
        assertEquals("M1", labels(TransitMode.METRO).first())
        assertEquals("M14", labels(TransitMode.METRO).last())   // tri naturel : M3B après M3, M14 en dernier
        assertEquals(15, labels(TransitMode.TRAM).size)
        assertEquals(listOf("T1", "T2"), labels(TransitMode.TRAM).take(2))
        // Les 10 lignes TER sont regroupées sous un seul libellé, avec toutes leurs références.
        assertEquals(10, lines.single { it.label == "TER" }.refs.size)
        // Mêmes identifiants que les options : la ligne H est celle de la configuration.
        assertEquals(setOf("STIF:Line::C01737:"), lines.single { it.label == "H" }.refs)
        assertEquals(listOf(TransitMode.TRAIN, TransitMode.RER, TransitMode.METRO, TransitMode.TRAM), lines.map { it.mode }.distinct())
    }

    @Test
    fun `lieux - recherche par texte`() = runTest {
        var seen: HttpRequestData? = null
        val places = client(HttpStatusCode.OK, Fixtures.read("navitia/places_taverny.json")) { seen = it }
            .searchPlaces("Taverny")
        assertEquals("Taverny", seen!!.url.parameters["q"])
        assertEquals(listOf("stop_area", "address", "poi"), seen!!.url.parameters.getAll("type[]"))
        assertEquals("Taverny (Taverny)", places.first().name)
    }

    @Test
    fun `aucune solution - liste vide, pas d'erreur`() = runTest {
        val body = """{"error": {"id": "no_solution", "message": "no solution found for this journey"}}"""
        assertEquals(0, client(HttpStatusCode.NotFound, body).findOptions(home, work, monday8h).size)
    }

    @Test
    fun `erreurs - messages lisibles, sans la cle`() = runTest {
        assertError("Clé API refusée") { client(HttpStatusCode.Unauthorized).findOptions(home, work, monday8h) }
        assertError("Quota PRIM atteint") { client(HttpStatusCode.TooManyRequests).searchPlaces("x") }
        assertError("illisible") { client(HttpStatusCode.OK, "<html>").findOptions(home, work, monday8h) }
        assertError("HTTP 404") { client(HttpStatusCode.NotFound, "{}").findOptions(home, work, monday8h) }
        assertError("HTTP 404") { client(HttpStatusCode.NotFound).searchPlaces("x") }
        assertError("date_out_of_bounds") {
            client(HttpStatusCode.NotFound, """{"error": {"id": "date_out_of_bounds"}}""").findOptions(home, work, monday8h)
        }
    }

    @Test
    fun `marche seule - message explicite au lieu d'une liste vide`() = runTest {
        // Vraie réponse (08/11/2026) : Vaucelles → « une adresse près de l'A86 », point non relié au réseau à pied.
        assertError("relier") {
            client(HttpStatusCode.OK, Fixtures.read("navitia/journeys_vaucelles_saint-denis-pleyel_marche-seule.json"))
                .findOptions(home, work, monday8h)
        }
    }

    @Test
    fun `quota absent des en-tetes - valeurs nulles`() = runTest {
        val navitia = client(HttpStatusCode.OK, """{"places": []}""", quota = false)
        navitia.searchPlaces("x")
        assertEquals(ApiQuota(null, null), navitia.lastQuota)
    }

    private suspend fun assertError(expected: String, block: suspend () -> Unit) {
        try {
            block()
            fail("Erreur attendue : $expected")
        } catch (e: PrimException) {
            assertTrue(e.message, e.message!!.contains(expected))
            assertFalse(e.message!!.contains(fakeKey))
        }
    }
}
