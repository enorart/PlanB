package com.example.prim

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrimClientTest {

    private val fakeKey = "fake-test-key"

    private fun client(
        status: HttpStatusCode,
        body: String = "{}",
        keys: ApiKeyProvider = ApiKeyProvider { fakeKey },
        onRequest: (io.ktor.client.request.HttpRequestData) -> Unit = {},
    ) =
        PrimClient(
            apiKey = keys,
            httpClient = HttpClient(MockEngine { request ->
                onRequest(request)
                respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
            }),
        )

    @Test
    fun `envoie la cle en en-tete et l'arret en parametre`() = runTest {
        var seen: io.ktor.client.request.HttpRequestData? = null
        val visits = client(HttpStatusCode.OK, Fixtures.read(Fixtures.TAVERNY)) { seen = it }
            .nextVisits("STIF:StopArea:SP:43206:")

        assertEquals(fakeKey, seen!!.headers["apikey"])
        assertEquals("STIF:StopArea:SP:43206:", seen!!.url.parameters["MonitoringRef"])
        assertTrue(seen!!.url.toString().startsWith("https://prim.iledefrance-mobilites.fr/marketplace/stop-monitoring"))
        assertEquals(12, visits.size)
    }

    @Test
    fun `401 - cle refusee, sans divulguer la cle`() = runTest {
        val e = runCatching { client(HttpStatusCode.Unauthorized).nextVisits("X") }.exceptionOrNull()
        assertTrue(e is PrimException)
        assertTrue(e!!.message!!.contains("Clé API refusée"))
        assertFalse(e.message!!.contains(fakeKey))
    }

    @Test
    fun `429 - quota atteint`() = runTest {
        val e = runCatching { client(HttpStatusCode.TooManyRequests).nextVisits("X") }.exceptionOrNull()
        assertTrue(e!!.message!!.contains("Quota"))
    }

    @Test
    fun `sans cle - aucune requete envoyee`() = runTest {
        var requests = 0
        for (key in listOf(null, "", "   ")) {
            val e = runCatching { client(HttpStatusCode.OK, keys = { key }) { requests++ }.nextVisits("X") }.exceptionOrNull()
            assertTrue(e is MissingApiKeyException)
            assertTrue(e!!.message!!.contains("Paramètres"))
        }
        assertEquals(0, requests)
    }

    @Test
    fun `cle relue a chaque appel - une cle remplacee sert aussitot`() = runTest {
        var current = "ancienne-cle"
        val sent = mutableListOf<String?>()
        val c = client(HttpStatusCode.OK, Fixtures.read(Fixtures.TAVERNY), keys = { current }) { sent += it.headers["apikey"] }
        c.nextVisits("X")
        current = "nouvelle-cle"
        c.nextVisits("X")
        assertEquals(listOf("ancienne-cle", "nouvelle-cle"), sent)
    }

    @Test
    fun `test d'une cle - acceptee, refusee, quota atteint, serveur en erreur`() = runTest {
        var seen: io.ktor.client.request.HttpRequestData? = null
        // La clé testée est celle proposée, pas celle enregistrée (aucune ici).
        val ok = client(HttpStatusCode.OK, keys = { null }) { seen = it }.checkKey("cle-proposee")
        assertEquals(KeyCheck.Valid(quotaReached = false), ok)
        assertEquals("cle-proposee", seen!!.headers["apikey"])
        assertEquals(PrimClient.KEY_CHECK_STOP, seen!!.url.parameters["MonitoringRef"])
        assertEquals(KeyCheck.Rejected, client(HttpStatusCode.Unauthorized).checkKey("x"))
        assertEquals(KeyCheck.Rejected, client(HttpStatusCode.Forbidden).checkKey("x"))
        assertEquals(KeyCheck.Valid(quotaReached = true), client(HttpStatusCode.TooManyRequests).checkKey("x"))
        assertTrue(client(HttpStatusCode.InternalServerError).checkKey("x") is KeyCheck.Unreachable)
        assertEquals(KeyCheck.Rejected, client(HttpStatusCode.OK).checkKey("  "))
    }

    @Test
    fun `test d'une cle - pas de reseau`() = runTest {
        val offline = PrimClient(
            apiKey = { fakeKey },
            httpClient = HttpClient(MockEngine { throw java.io.IOException("hors ligne") }),
        )
        val result = offline.checkKey("x")
        assertTrue(result is KeyCheck.Unreachable)
        assertTrue((result as KeyCheck.Unreachable).message.contains("réseau"))
    }
}
