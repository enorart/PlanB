package fr.enorart.planb.prim

import fr.enorart.planb.core.model.ApiQuota
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpHeaders
import kotlin.coroutines.cancellation.CancellationException

/**
 * Fournit la clé PRIM de l'utilisateur au moment de chaque appel (null tant qu'aucune n'est enregistrée).
 * Relue à chaque requête : une clé remplacée dans les Paramètres sert dès l'appel suivant.
 */
fun interface ApiKeyProvider {
    fun apiKey(): String?
}

/**
 * GET authentifié vers PRIM (stop-monitoring ou Navitia : même clé, même en-tête).
 * Sans clé, rien n'est envoyé ([PrimError.MISSING_KEY]). Une requête qui n'aboutit pas devient une erreur réseau
 * ([PrimError.ofNetworkFailure]) ; l'annulation de la coroutine est propagée. Le statut HTTP n'est pas vérifié ici.
 */
internal suspend fun HttpClient.primGet(url: String, keys: ApiKeyProvider, block: HttpRequestBuilder.() -> Unit): HttpResponse {
    val apiKey = keys.apiKey()?.takeIf { it.isNotBlank() } ?: throw PrimException(PrimError.MISSING_KEY)
    return try {
        get(url) {
            header("apikey", apiKey)
            header(HttpHeaders.Accept, "application/json")
            block()
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        throw PrimException(PrimError.ofNetworkFailure(e), e)
    }
}

/** Lève une [PrimException] si le statut HTTP n'est pas un succès (sauf codes [allowed]). */
internal fun HttpResponse.ensurePrimSuccess(allowed: Set<Int> = emptySet()) {
    if (status.value in allowed) return
    PrimError.ofStatus(status.value)?.let { throw PrimException(it) }
}

/** Décode le corps d'une réponse : un contenu inattendu devient [PrimError.BAD_RESPONSE]. */
internal inline fun <T> decodePrim(decode: () -> T): T = try {
    decode()
} catch (e: Exception) {
    throw PrimException(PrimError.BAD_RESPONSE, e)
}

/** Quota journalier annoncé par PRIM dans les en-têtes (compteurs distincts par API). */
internal fun HttpResponse.primQuota(): ApiQuota = ApiQuota(
    remainingToday = headers["x-ratelimit-remaining-day"]?.trim()?.toIntOrNull(),
    limitPerDay = headers["x-ratelimit-limit-day"]?.trim()?.toIntOrNull(),
)
