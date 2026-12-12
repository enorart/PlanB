package fr.enorart.planb.prim

import fr.enorart.planb.core.model.ApiQuota
import fr.enorart.planb.core.model.LineStop
import fr.enorart.planb.core.model.Place
import fr.enorart.planb.core.model.RideCheck
import fr.enorart.planb.core.model.SearchFilters
import fr.enorart.planb.core.model.TransitMode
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
        apiKey = { fakeKey },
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
        assertEquals("Domicile → Taverny", (proposals.single().option.segments.first() as fr.enorart.planb.core.model.Segment.Walk).label)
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
    fun `gares d'une ligne - une par zone d'arret, zone Navitia pour la recherche`() = runTest {
        var seen: HttpRequestData? = null
        // Vraies réponses (08/11/2026) : H = 50 gares ; M14 = 42 arrêts, 2 quais par station.
        val h = client(HttpStatusCode.OK, Fixtures.read("navitia/stop_points_ligne-H.json")) { seen = it }
            .lineStops("STIF:Line::C01737:")
        assertTrue(seen!!.url.encodedPath.endsWith("/lines/line:IDFM:C01737/stop_points"))
        assertEquals("1", seen!!.url.parameters["depth"])
        assertEquals(50, h.size)
        assertEquals(LineStop("Épinay - Villetaneuse", "STIF:StopArea:SP:43078:", "stop_area:IDFM:65227"), h.single { it.name.startsWith("Épinay") })
        assertEquals("Auvers-sur-Oise", h.first().name)   // triées par nom

        val m14 = client(HttpStatusCode.OK, Fixtures.read("navitia/stop_points_ligne-M14.json")).lineStops("STIF:Line::C01384:")
        assertEquals(21, m14.size)   // une entrée par station, pas par quai
        assertEquals("STIF:StopArea:SP:480289:", m14.single { it.name == "Saint-Ouen" }.stopRef)
    }

    private val taverny = LineStop("Taverny", "STIF:StopArea:SP:43206:", "stop_area:IDFM:66557")
    private val epinay = LineStop("Épinay - Villetaneuse", "STIF:StopArea:SP:43078:", "stop_area:IDFM:65227")
    private val saintDenis = LineStop("Saint-Denis", "STIF:StopArea:SP:412743:", "stop_area:IDFM:72323")

    @Test
    fun `verification d'un trajet - une ligne, sans changement, trajet pret a enregistrer`() = runTest {
        var seen: HttpRequestData? = null
        val check = client(HttpStatusCode.OK, Fixtures.read("navitia/journeys_segment_taverny_epinay_H.json")) { seen = it }
            .checkRide("STIF:Line::C01737:", taverny, epinay, monday8h)
        val params = seen!!.url.parameters
        assertEquals("stop_area:IDFM:66557", params["from"])
        assertEquals("stop_area:IDFM:65227", params["to"])
        assertEquals(listOf("line:IDFM:C01737"), params.getAll("allowed_id[]"))
        assertEquals("0", params["max_nb_transfers"])
        assertEquals("none", params["direct_path"])
        assertEquals("base_schedule", params["data_freshness"])

        val ok = check as RideCheck.Ok
        assertEquals(Instant.parse("2026-11-09T07:05:40Z"), ok.departure)   // 08:05:40 à Paris
        assertEquals(Instant.parse("2026-11-09T07:27:00Z"), ok.arrival)
        assertEquals("H", ok.ride.lineLabel)
        assertEquals("STIF:StopArea:SP:43206:", ok.ride.boardStopRef)
        assertEquals("STIF:StopArea:SP:43078:", ok.ride.alightStopRef)
        assertEquals(java.time.Duration.ofSeconds(1280), ok.ride.typicalRide)
        assertNull(ok.ride.directionFilter)   // train : sens déduit du temps réel
    }

    @Test
    fun `H + H via Epinay - le second H trouve a l'heure de la correspondance`() = runTest {
        // Arrivée à Épinay 08:27 ; segment 2 cherché à partir de 08:28 (vraie réponse).
        val check = client(HttpStatusCode.OK, Fixtures.read("navitia/journeys_segment_epinay_saint-denis_H_0828.json"))
            .checkRide("STIF:Line::C01737:", epinay, saintDenis, Instant.parse("2026-11-09T07:28:00Z")) as RideCheck.Ok
        assertEquals(Instant.parse("2026-11-09T07:33:30Z"), check.departure)
        assertEquals(Instant.parse("2026-11-09T07:36:20Z"), check.arrival)
    }

    @Test
    fun `verification d'un trajet metro - filtre de direction et frequence de secours`() = runTest {
        val saintOuen = LineStop("Saint-Ouen", "STIF:StopArea:SP:480289:", "stop_area:IDFM:72126")
        val pleyel = LineStop("Saint-Denis - Pleyel", "STIF:StopArea:SP:490775:", "stop_area:IDFM:490784")
        val ok = client(HttpStatusCode.OK, Fixtures.read("navitia/journeys_segment_saint-ouen_pleyel_M14.json"))
            .checkRide("STIF:Line::C01384:", saintOuen, pleyel, monday8h) as RideCheck.Ok
        assertEquals("M14", ok.ride.lineLabel)
        assertEquals("Saint-Denis - Pleyel", ok.ride.directionFilter)
        assertEquals(java.time.Duration.ofMinutes(5), ok.ride.fallbackHeadway)
    }

    @Test
    fun `verification d'un trajet - ligne qui ne dessert pas la gare, impossible sans exception`() = runTest {
        val gareDuNord = LineStop("Gare du Nord", "STIF:StopArea:SP:462394:", "stop_area:IDFM:71410")
        val check = client(HttpStatusCode.NotFound, Fixtures.read("navitia/journeys_segment_taverny_gare-du-nord_RER-D_no-solution.json"))
            .checkRide("STIF:Line::C01728:", taverny, gareDuNord, monday8h)
        assertTrue(check is RideCheck.Impossible)
        assertTrue((check as RideCheck.Impossible).reason.contains("Taverny"))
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
        assertError(PrimError.KEY_REFUSED) { client(HttpStatusCode.Unauthorized).findOptions(home, work, monday8h) }
        assertError(PrimError.QUOTA_REACHED) { client(HttpStatusCode.TooManyRequests).searchPlaces("x") }
        assertError(PrimError.BAD_RESPONSE) { client(HttpStatusCode.OK, "<html>").findOptions(home, work, monday8h) }
        assertError(PrimError.SERVER) { client(HttpStatusCode.NotFound, "{}").findOptions(home, work, monday8h) }
        assertError(PrimError.SERVER) { client(HttpStatusCode.NotFound).searchPlaces("x") }
        val outOfBounds = assertError(PrimError.SERVER) {
            client(HttpStatusCode.NotFound, """{"error": {"id": "date_out_of_bounds"}}""").findOptions(home, work, monday8h)
        }
        assertTrue(outOfBounds.cause!!.message!!.contains("date_out_of_bounds"))   // détail gardé pour le débogage
    }

    @Test
    fun `marche seule - message explicite au lieu d'une liste vide`() = runTest {
        // Vraie réponse (08/11/2026) : Vaucelles → « une adresse près de l'A86 », point non relié au réseau à pied.
        assertError(PrimError.WALK_ONLY) {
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

    private suspend fun assertError(expected: PrimError, block: suspend () -> Unit): PrimException {
        try {
            block()
        } catch (e: PrimException) {
            assertEquals(expected, e.error)
            assertFalse(e.message!!.contains(fakeKey))
            return e
        }
        fail("Erreur attendue : $expected")
        error("inaccessible")
    }
}
