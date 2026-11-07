package com.example.prim

import com.example.core.model.Visit
import com.example.core.source.PassagesSource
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
    private val apiKey: String,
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

    companion object {
        fun defaultHttpClient(): HttpClient = HttpClient(OkHttp) {
            install(HttpTimeout) {
                connectTimeoutMillis = 10_000
                requestTimeoutMillis = 15_000
            }
        }
    }
}
