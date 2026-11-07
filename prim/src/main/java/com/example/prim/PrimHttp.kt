package com.example.prim

import com.example.core.model.ApiQuota
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import kotlin.coroutines.cancellation.CancellationException

/** Erreur d'appel PRIM. Le message est affichable et ne contient jamais la clé. */
class PrimException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * GET authentifié vers PRIM (stop-monitoring ou Navitia : même clé, même en-tête).
 * Les erreurs réseau deviennent des [PrimException] ; l'annulation de la coroutine est propagée.
 */
internal suspend fun HttpClient.primGet(url: String, apiKey: String, block: HttpRequestBuilder.() -> Unit): HttpResponse =
    try {
        get(url) {
            header("apikey", apiKey)
            header(HttpHeaders.Accept, "application/json")
            block()
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        throw PrimException("Erreur réseau : ${e.javaClass.simpleName}", e)
    }

/** Lève une [PrimException] lisible si le statut HTTP n'est pas un succès (sauf codes [allowed]). */
internal fun HttpResponse.ensurePrimSuccess(allowed: Set<Int> = emptySet()) {
    val code = status.value
    when {
        code in allowed -> Unit
        code == 401 || code == 403 -> throw PrimException("Clé API refusée (HTTP $code)")
        code == 429 -> throw PrimException("Quota PRIM atteint (HTTP 429)")
        !status.isSuccess() -> throw PrimException("Erreur PRIM (HTTP $code)")
    }
}

/** Quota journalier annoncé par PRIM dans les en-têtes (compteurs distincts par API). */
internal fun HttpResponse.primQuota(): ApiQuota = ApiQuota(
    remainingToday = headers["x-ratelimit-remaining-day"]?.trim()?.toIntOrNull(),
    limitPerDay = headers["x-ratelimit-limit-day"]?.trim()?.toIntOrNull(),
)
