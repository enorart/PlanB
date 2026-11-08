package com.example.prim

import com.example.core.model.ApiQuota
import com.example.core.model.LineStop
import com.example.core.model.Place
import com.example.core.model.RideCheck
import com.example.core.model.SearchFilters
import com.example.core.model.TransitLine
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

    override suspend fun findOptions(from: Place, to: Place, at: Instant, filters: SearchFilters): List<TripProposal> {
        val response = httpClient.primGet("$baseUrl/journeys", apiKey) {
            parameter("from", from.coordParam())
            parameter("to", to.coordParam())
            parameter("datetime", DATETIME.format(at.atZone(zone)))
            parameter("min_nb_journeys", 5)
            // Horaire théorique : une perturbation passagère ne doit pas faire disparaître le trajet habituel.
            parameter("data_freshness", "base_schedule")
            // Sans les tracés, la réponse passe d'environ 1,4 Mo à 0,4 Mo.
            parameter("disable_geojson", true)
            ALWAYS_FORBIDDEN.forEach { parameter("forbidden_uris[]", it) }
            forbiddenUris(filters).forEach { parameter("forbidden_uris[]", it) }
        }
        val body = read(response, allowNotFound = true)
        val parsed = decode { NavitiaJourneyMapper.parseJourneys(body) }
        val error = parsed.error
        when {
            error != null && error.id in NO_RESULT_ERRORS -> return emptyList()
            error != null -> throw PrimException("Erreur Navitia : ${error.id ?: "inconnue"}")
            response.status.value == 404 -> throw PrimException("Erreur PRIM (HTTP 404)")
        }
        val proposals = NavitiaJourneyMapper.toProposals(parsed, from.name, to.name, zone)
        // Uniquement de la marche : Navitia n'a pas pu relier l'un des lieux au réseau (point d'adresse rattaché
        // à une voie non piétonne, ex. une adresse près de l'A86). Vérifié le 08/11/2026.
        if (proposals.isEmpty() && parsed.journeys.isNotEmpty() &&
            parsed.journeys.none { j -> j.sections.any { it.type == "public_transport" } }
        ) {
            throw PrimException(WALK_ONLY_MESSAGE)
        }
        return proposals
    }

    override suspend fun listLines(): List<TransitLine> {
        val response = httpClient.primGet("$baseUrl/lines", apiKey) {
            parameter("count", 200)
            // Sans les parcours détaillés : environ 10 Ko au lieu de 75 Ko (vérifié le 08/11/2026, 59 lignes).
            parameter("depth", 0)
            parameter("disable_geojson", true)
            ALWAYS_FORBIDDEN.forEach { parameter("forbidden_uris[]", it) }
        }
        val body = read(response, allowNotFound = false)
        return decode { NavitiaJourneyMapper.toLines(NavitiaJourneyMapper.parseLines(body)) }
    }

    override suspend fun lineStops(lineRef: String): List<LineStop> {
        val line = lineRef.toNavitiaLine() ?: throw PrimException("Ligne inconnue : $lineRef")
        val response = httpClient.primGet("$baseUrl/lines/$line/stop_points", apiKey) {
            parameter("count", 200)
            parameter("depth", 1)   // nécessaire pour les codes et la zone de chaque arrêt
        }
        val body = read(response, allowNotFound = false)
        return decode { NavitiaJourneyMapper.toLineStops(NavitiaJourneyMapper.parseStopPoints(body)) }
    }

    override suspend fun checkRide(lineRef: String, board: LineStop, alight: LineStop, at: Instant): RideCheck {
        val line = lineRef.toNavitiaLine() ?: throw PrimException("Ligne inconnue : $lineRef")
        val response = httpClient.primGet("$baseUrl/journeys", apiKey) {
            parameter("from", board.searchId)
            parameter("to", alight.searchId)
            parameter("datetime", DATETIME.format(at.atZone(zone)))
            parameter("data_freshness", "base_schedule")
            parameter("disable_geojson", true)
            // Une seule ligne, aucun changement, pas d'itinéraire à pied : le train dessert-il les deux gares dans ce sens ?
            parameter("allowed_id[]", line)
            parameter("max_nb_transfers", 0)
            parameter("direct_path", "none")
        }
        val body = read(response, allowNotFound = true)
        val parsed = decode { NavitiaJourneyMapper.parseJourneys(body) }
        val error = parsed.error
        return when {
            error != null && error.id in NO_RESULT_ERRORS ->
                RideCheck.Impossible("Aucun train de cette ligne ne va de ${board.name} à ${alight.name} sans changement.")
            error != null -> throw PrimException("Erreur Navitia : ${error.id ?: "inconnue"}")
            response.status.value == 404 -> throw PrimException("Erreur PRIM (HTTP 404)")
            else -> NavitiaJourneyMapper.toRideCheck(parsed, lineRef, board, alight, zone)
        }
    }

    /** Familles exclues → modes physiques ; lignes exclues → lignes Navitia (bus toujours exclus à part). */
    internal fun forbiddenUris(filters: SearchFilters): List<String> =
        filters.excludedModes.sortedBy { it.ordinal }
            .flatMap { NavitiaJourneyMapper.PHYSICAL_MODES.getValue(it) }.map { "physical_mode:$it" } +
            filters.excludedLineRefs.sorted().mapNotNull { it.toNavitiaLine() }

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

    /** "STIF:Line::C01728:" → "line:IDFM:C01728" (null si le format est inconnu). */
    private fun String.toNavitiaLine(): String? =
        removePrefix("STIF:Line::").removeSuffix(":").takeIf { it != this && it.isNotBlank() }?.let { "line:IDFM:$it" }

    private fun Place.coordParam() = String.format(Locale.ROOT, "%.6f;%.6f", lon, lat)

    internal companion object {
        val PLACE_TYPES = listOf("stop_area", "address", "poi")
        /** Bus exclus pour l'instant (choix produit) : seuls train, RER, métro et tram sont proposés. */
        val ALWAYS_FORBIDDEN = listOf("physical_mode:Bus")
        const val WALK_ONLY_MESSAGE = "Aucun itinéraire en transport : le calculateur ne parvient pas à relier " +
            "le départ ou l'arrivée au réseau à pied. Choisis plutôt l'arrêt le plus proche ou une adresse voisine."
        val DATETIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
        val NO_RESULT_ERRORS = setOf("no_solution", "no_origin", "no_destination", "no_origin_nor_destination")
    }
}
