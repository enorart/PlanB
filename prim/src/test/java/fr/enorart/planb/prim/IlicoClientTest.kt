package fr.enorart.planb.prim

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate

class IlicoClientTest {

    private fun client(status: HttpStatusCode, body: String, key: String? = "fake-test-key", onRequest: (HttpRequestData) -> Unit = {}) =
        IlicoClient(
            apiKey = { key },
            httpClient = HttpClient(MockEngine { request ->
                onRequest(request)
                respond(
                    body, status,
                    headersOf(
                        HttpHeaders.ContentType to listOf("image/svg+xml"),
                        "x-ratelimit-limit-day" to listOf("50"),
                        "x-ratelimit-remaining-day" to listOf("48"),
                    ),
                )
            }),
        )

    @Test
    fun `tous les logos sans bus - chemin, parametres, cle et quota`() = runTest {
        var seen: HttpRequestData? = null
        val ilico = client(HttpStatusCode.OK, Fixtures.read("ilico/sprite_sans-bus_2026-12-05.svg")) { seen = it }

        val icons = ilico.fetchIcons(since = null)

        val request = seen!!
        assertEquals("https://prim.iledefrance-mobilites.fr/marketplace/ilico/getIcon/sprite", request.url.toString().substringBefore('?'))
        assertEquals("fake-test-key", request.headers["apikey"])
        assertEquals(listOf("image/svg+xml"), request.headers.getAll(HttpHeaders.Accept))
        assertEquals("true", request.url.parameters["getAll"])
        assertEquals("metro,tram,train,rer,cable", request.url.parameters["transportMode"])
        assertNull(request.url.parameters["lastUpdate"])
        assertEquals(46, icons.size)
        assertEquals(48, ilico.lastQuota?.remainingToday)
        assertEquals(50, ilico.lastQuota?.limitPerDay)
    }

    @Test
    fun `mise a jour - lastUpdate au format DDMMYYYY`() = runTest {
        var seen: HttpRequestData? = null
        val ilico = client(HttpStatusCode.OK, Fixtures.read("ilico/sprite_depuis-01122026.svg")) { seen = it }

        val icons = ilico.fetchIcons(since = LocalDate.of(2026, 12, 1))

        assertEquals("01122026", seen!!.url.parameters["lastUpdate"])
        assertEquals(2, icons.size)
    }

    @Test
    fun `quota atteint, cle refusee, sans cle`() = runTest {
        for ((status, expected) in listOf(HttpStatusCode.TooManyRequests to PrimError.QUOTA_REACHED, HttpStatusCode.Unauthorized to PrimError.KEY_REFUSED)) {
            try {
                client(status, "{}").fetchIcons(null)
                fail("$status")
            } catch (e: PrimException) {
                assertEquals(expected, e.error)
            }
        }
        var called = false
        try {
            client(HttpStatusCode.OK, "", key = null) { called = true }.fetchIcons(null)
            fail()
        } catch (e: PrimException) {
            assertEquals(PrimError.MISSING_KEY, e.error)
        }
        assertTrue(!called)
    }

    @Test
    fun `reponse illisible`() = runTest {
        try {
            client(HttpStatusCode.OK, "pas du svg").fetchIcons(null)
            fail()
        } catch (e: PrimException) {
            assertEquals(PrimError.BAD_RESPONSE, e.error)
        }
    }
}
