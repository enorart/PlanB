package com.example.prim

import com.example.core.model.Visit
import com.example.core.source.PassagesSource
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess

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
        return try {
            StopMonitoringParser.parse(body, stopRef)
        } catch (e: Exception) {
            throw PrimException("Réponse PRIM illisible : ${e.message}", e)
        }
    }

    /**
     * Teste une clé proposée par l'utilisateur, avant de l'enregistrer : 1 appel stop-monitoring sur une gare connue.
     * La clé testée n'est envoyée qu'au serveur PRIM, dans l'en-tête.
     */
    suspend fun checkKey(key: String): KeyCheck {
        val response = try {
            httpClient.primGet("$baseUrl/stop-monitoring", { key }) { parameter("MonitoringRef", KEY_CHECK_STOP) }
        } catch (e: MissingApiKeyException) {
            return KeyCheck.Rejected
        } catch (e: PrimException) {
            return KeyCheck.Unreachable(e.message ?: "Erreur réseau")
        }
        val code = response.status.value
        return when {
            code == 401 || code == 403 -> KeyCheck.Rejected
            code == 429 -> KeyCheck.Valid(quotaReached = true)   // clé reconnue, quota du jour épuisé
            response.status.isSuccess() -> KeyCheck.Valid(quotaReached = false)
            else -> KeyCheck.Unreachable("Erreur PRIM (HTTP $code)")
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
