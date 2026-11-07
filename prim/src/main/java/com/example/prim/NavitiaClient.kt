package com.example.prim

import com.example.core.model.ApiQuota
import com.example.core.model.Place
import com.example.core.model.TripProposal
import com.example.core.source.TripSearchSource
import io.ktor.client.HttpClient
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Calculateur d'itinéraires Navitia de PRIM (même clé que stop-monitoring, quota séparé de 1 000/jour).
 * Sert uniquement à configurer les options : aucun appel automatique.
 */
class NavitiaClient(
    private val apiKey: String,
    private val httpClient: HttpClient = PrimClient.defaultHttpClient(),
    private val baseUrl: String = "https://prim.iledefrance-mobilites.fr/marketplace/v2/navitia",
    private val zone: ZoneId = ZoneId.of("Europe/Paris"),
) : TripSearchSource {

    @Volatile
    override var lastQuota: ApiQuota? = null
        private set

    override suspend fun searchPlaces(query: String): List<Place> {
        val response = httpClient.primGet("$baseUrl/places", apiKey) {
            parameter("q", query)
            PLACE_TYPES.forEach { parameter("type[]", it) }
        }
        val body = read(response, allowNotFound = false)
        return decode { NavitiaJourneyMapper.toPlaces(NavitiaJourneyMapper.parsePlaces(body)) }
    }

    override suspend fun findOptions(from: Place, to: Place, at: Instant, forbiddenUris: List<String>): List<TripProposal> {
        val response = httpClient.primGet("$baseUrl/journeys", apiKey) {
            parameter("from", from.coordParam())
            parameter("to", to.coordParam())
            parameter("datetime", DATETIME.format(at.atZone(zone)))
            parameter("min_nb_journeys", 5)
            // Horaire théorique : une perturbation passagère ne doit pas faire disparaître le trajet habituel.
            parameter("data_freshness", "base_schedule")
            // Sans les tracés, la réponse passe d'environ 1,4 Mo à 0,4 Mo.
            parameter("disable_geojson", true)
            forbiddenUris.forEach { parameter("forbidden_uris[]", it) }
        }
        val body = read(response, allowNotFound = true)
        val parsed = decode { NavitiaJourneyMapper.parseJourneys(body) }
        val error = parsed.error
        when {
            error != null && error.id in NO_RESULT_ERRORS -> return emptyList()
            error != null -> throw PrimException("Erreur Navitia : ${error.id ?: "inconnue"}")
            response.status.value == 404 -> throw PrimException("Erreur PRIM (HTTP 404)")
        }
        return NavitiaJourneyMapper.toProposals(parsed, from.name, to.name, zone)
    }

    /** Quota, statut HTTP puis corps. Navitia répond 404 avec un corps d'erreur quand il n'y a aucune solution. */
    private suspend fun read(response: HttpResponse, allowNotFound: Boolean): String {
        lastQuota = response.primQuota()
        response.ensurePrimSuccess(allowed = if (allowNotFound) setOf(404) else emptySet())
        return response.bodyAsText()
    }

    private inline fun <T> decode(block: () -> T): T = try {
        block()
    } catch (e: Exception) {
        throw PrimException("Réponse Navitia illisible : ${e.message}", e)
    }

    private fun Place.coordParam() = String.format(Locale.ROOT, "%.6f;%.6f", lon, lat)

    private companion object {
        val PLACE_TYPES = listOf("stop_area", "address", "poi")
        val DATETIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
        val NO_RESULT_ERRORS = setOf("no_solution", "no_origin", "no_destination", "no_origin_nor_destination")
    }
}
