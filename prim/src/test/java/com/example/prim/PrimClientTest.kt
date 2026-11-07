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

    private fun client(status: HttpStatusCode, body: String = "{}", onRequest: (io.ktor.client.request.HttpRequestData) -> Unit = {}) =
        PrimClient(
            apiKey = fakeKey,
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
}
