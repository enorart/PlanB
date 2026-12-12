package fr.enorart.planb.prim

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

    /** Erreur levée par [block], qui doit échouer. */
    private suspend fun errorOf(block: suspend () -> Unit): PrimException {
        val e = runCatching { block() }.exceptionOrNull()
        assertTrue("PrimException attendue, obtenu $e", e is PrimException)
        assertFalse(e!!.message!!.contains(fakeKey))
        assertFalse(e.message!!.contains("Exception"))   // jamais de nom de classe technique
        return e as PrimException
    }

    @Test
    fun `statut HTTP - cle refusee, quota, serveur, sans divulguer la cle`() = runTest {
        assertEquals(PrimError.KEY_REFUSED, errorOf { client(HttpStatusCode.Unauthorized).nextVisits("X") }.error)
        assertEquals(PrimError.KEY_REFUSED, errorOf { client(HttpStatusCode.Forbidden).nextVisits("X") }.error)
        assertEquals(PrimError.QUOTA_REACHED, errorOf { client(HttpStatusCode.TooManyRequests).nextVisits("X") }.error)
        assertEquals(PrimError.SERVER, errorOf { client(HttpStatusCode.InternalServerError).nextVisits("X") }.error)
        assertEquals(PrimError.BAD_RESPONSE, errorOf { client(HttpStatusCode.OK, "<html>").nextVisits("X") }.error)
    }

    @Test
    fun `sans cle - aucune requete envoyee`() = runTest {
        var requests = 0
        for (key in listOf(null, "", "   ")) {
            val e = errorOf { client(HttpStatusCode.OK, keys = { key }) { requests++ }.nextVisits("X") }
            assertEquals(PrimError.MISSING_KEY, e.error)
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
        assertEquals(KeyCheck.Rejected, client(HttpStatusCode.OK).checkKey("  "))
    }

    private fun failingClient(error: Throwable) = PrimClient(
        apiKey = { fakeKey },
        httpClient = HttpClient(MockEngine { throw error }),
    )

    @Test
    fun `reseau lent - message lisible`() = runTest {
        for (error in listOf(
            java.net.SocketTimeoutException("timeout"),
            java.io.InterruptedIOException("timeout"),         // délai dépassé côté OkHttp
            java.io.IOException("unexpected end", java.net.SocketTimeoutException("Read timed out")),
        )) {
            assertEquals("$error", PrimError.TIMEOUT, errorOf { failingClient(error).nextVisits("X") }.error)
        }
    }

    @Test
    fun `pas de reseau - message lisible`() = runTest {
        for (error in listOf(java.net.UnknownHostException("prim.iledefrance-mobilites.fr"), java.net.ConnectException("refused"))) {
            assertEquals(PrimError.OFFLINE, errorOf { failingClient(error).nextVisits("X") }.error)
        }
        assertEquals(PrimError.NETWORK, errorOf { failingClient(java.io.IOException("reset")).nextVisits("X") }.error)
    }

    @Test
    fun `test de cle sans reseau ou serveur en erreur - non verifiable, message lisible`() = runTest {
        val timeout = failingClient(java.net.SocketTimeoutException("timeout")).checkKey("une-cle")
        assertEquals(KeyCheck.Unreachable(PrimError.TIMEOUT.message), timeout)
        assertEquals(KeyCheck.Unreachable(PrimError.SERVER.message), client(HttpStatusCode.InternalServerError).checkKey("x"))
    }
}
