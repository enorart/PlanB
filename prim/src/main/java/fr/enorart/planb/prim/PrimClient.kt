package fr.enorart.planb.prim

import fr.enorart.planb.core.model.Visit
import fr.enorart.planb.core.source.PassagesSource
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText

/**
 * Client « Prochains passages — requête unitaire » (stop-monitoring) de PRIM.
 * La compression gzip est gérée automatiquement par OkHttp.
 */
class PrimClient(
    private val apiKey: ApiKeyProvider,
    private val httpClient: HttpClient = defaultHttpClient(),
    private val baseUrl: String = "https://prim.iledefrance-mobilites.fr/marketplace",
) : PassagesSource {

    override suspend fun nextVisits(stopRef: String): List<Visit> {
        val response = httpClient.primGet("$baseUrl/stop-monitoring", apiKey) {
            parameter("MonitoringRef", stopRef)
        }
        response.ensurePrimSuccess()
        val body = response.bodyAsText()
        return decodePrim { StopMonitoringParser.parse(body, stopRef) }
    }

    /**
     * Teste une clé proposée par l'utilisateur, avant de l'enregistrer : 1 appel stop-monitoring sur une gare connue.
     * La clé testée n'est envoyée qu'au serveur PRIM, dans l'en-tête.
     */
    suspend fun checkKey(key: String): KeyCheck {
        val error = try {
            val response = httpClient.primGet("$baseUrl/stop-monitoring", { key }) { parameter("MonitoringRef", KEY_CHECK_STOP) }
            PrimError.ofStatus(response.status.value)
        } catch (e: PrimException) {
            e.error
        }
        return when (error) {
            null -> KeyCheck.Valid(quotaReached = false)
            PrimError.QUOTA_REACHED -> KeyCheck.Valid(quotaReached = true)   // clé reconnue, quota du jour épuisé
            PrimError.MISSING_KEY, PrimError.KEY_REFUSED -> KeyCheck.Rejected
            else -> KeyCheck.Unreachable(error.message)
        }
    }

    companion object {
        /** Gare interrogée pour tester une clé (Épinay - Villetaneuse, zone d'arrêt vérifiée). */
        internal const val KEY_CHECK_STOP = "STIF:StopArea:SP:43078:"

        fun defaultHttpClient(): HttpClient = HttpClient(OkHttp) {
            install(HttpTimeout) {
                connectTimeoutMillis = 10_000
                requestTimeoutMillis = 15_000
            }
        }
    }
}
