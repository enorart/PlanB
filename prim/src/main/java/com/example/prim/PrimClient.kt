package com.example.prim

import com.example.core.model.Visit
import com.example.core.source.PassagesSource
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import kotlin.coroutines.cancellation.CancellationException

/** Erreur d'appel PRIM. Le message est affichable et ne contient jamais la clé. */
class PrimException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Client « Prochains passages — requête unitaire » (stop-monitoring) de PRIM.
 * La compression gzip est gérée automatiquement par OkHttp.
 */
class PrimClient(
    private val apiKey: String,
    private val httpClient: HttpClient = defaultHttpClient(),
    private val baseUrl: String = "https://prim.iledefrance-mobilites.fr/marketplace",
) : PassagesSource {

    override suspend fun nextVisits(stopRef: String): List<Visit> {
        val response = try {
            httpClient.get("$baseUrl/stop-monitoring") {
                parameter("MonitoringRef", stopRef)
                header("apikey", apiKey)
                header(HttpHeaders.Accept, "application/json")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw PrimException("Erreur réseau : ${e.javaClass.simpleName}", e)
        }
        val code = response.status.value
        when {
            code == 401 || code == 403 -> throw PrimException("Clé API refusée (HTTP $code)")
            code == 429 -> throw PrimException("Quota PRIM atteint (HTTP 429)")
            !response.status.isSuccess() -> throw PrimException("Erreur PRIM (HTTP $code)")
        }
        val body = response.bodyAsText()
        return try {
            StopMonitoringParser.parse(body, stopRef)
        } catch (e: Exception) {
            throw PrimException("Réponse PRIM illisible : ${e.message}", e)
        }
    }

    companion object {
        fun defaultHttpClient(): HttpClient = HttpClient(OkHttp) {
            install(HttpTimeout) {
                connectTimeoutMillis = 10_000
                requestTimeoutMillis = 15_000
            }
        }
    }
}
