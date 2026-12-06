package fr.enorart.planb.prim

import fr.enorart.planb.core.model.ApiQuota
import fr.enorart.planb.core.model.Disruption
import fr.enorart.planb.core.model.LineStop
import fr.enorart.planb.core.model.Place
import fr.enorart.planb.core.model.RideCheck
import fr.enorart.planb.core.model.SearchFilters
import fr.enorart.planb.core.model.TransitLine
import fr.enorart.planb.core.model.TripProposal
import fr.enorart.planb.core.source.DisruptionsSource
import fr.enorart.planb.core.source.TripSearchSource
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/**
 * Calculateur d'itinéraires Navitia de PRIM (même clé que stop-monitoring, quota séparé de 1 000/jour).
 * Sert à configurer les options, et à l'info trafic des lignes empruntées (à chaque rafraîchissement).
 */
class NavitiaClient(
    private val apiKey: ApiKeyProvider,
    private val httpClient: HttpClient = PrimClient.defaultHttpClient(),
    private val baseUrl: String = "https://prim.iledefrance-mobilites.fr/marketplace/v2/navitia",
    private val zone: ZoneId = ZoneId.of("Europe/Paris"),
) : TripSearchSource, DisruptionsSource {

    @Volatile
    override var lastQuota: ApiQuota? = null
        private set

    override suspend fun searchPlaces(query: String): List<Place> {
        val response = httpClient.primGet("$baseUrl/places", apiKey) {
            parameter("q", query)
            PLACE_TYPES.forEach { parameter("type[]", it) }
        }
        val body = read(response, allowNotFound = false)
        return decodePrim { NavitiaJourneyMapper.toPlaces(NavitiaJourneyMapper.parsePlaces(body)) }
    }

    override suspend fun findOptions(from: Place, to: Place, at: Instant, filters: SearchFilters): List<TripProposal> {
        val parsed = journeys(at) {
            parameter("from", from.coordParam())
            parameter("to", to.coordParam())
            parameter("min_nb_journeys", 5)
            ALWAYS_FORBIDDEN.forEach { parameter("forbidden_uris[]", it) }
            forbiddenUris(filters).forEach { parameter("forbidden_uris[]", it) }
        } ?: return emptyList()
        val proposals = NavitiaJourneyMapper.toProposals(parsed, from.name, to.name, zone)
        // Uniquement de la marche : Navitia n'a pas pu relier l'un des lieux au réseau (point d'adresse rattaché
        // à une voie non piétonne, ex. une adresse près de l'A86). Vérifié le 08/11/2026.
        if (proposals.isEmpty() && parsed.journeys.isNotEmpty() &&
            parsed.journeys.none { j -> j.sections.any { it.type == "public_transport" } }
        ) {
            throw PrimException(PrimError.WALK_ONLY)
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
        return decodePrim { NavitiaJourneyMapper.toLines(NavitiaJourneyMapper.parseLines(body)) }
    }

    override suspend fun lineStops(lineRef: String): List<LineStop> {
        val line = navitiaLine(lineRef)
        val response = httpClient.primGet("$baseUrl/lines/$line/stop_points", apiKey) {
            parameter("count", 200)
            parameter("depth", 1)   // nécessaire pour les codes et la zone de chaque arrêt
        }
        val body = read(response, allowNotFound = false)
        return decodePrim { NavitiaJourneyMapper.toLineStops(NavitiaJourneyMapper.parseStopPoints(body)) }
    }

    override suspend fun checkRide(lineRef: String, board: LineStop, alight: LineStop, at: Instant): RideCheck {
        val line = navitiaLine(lineRef)
        val parsed = journeys(at) {
            parameter("from", board.searchId)
            parameter("to", alight.searchId)
            // Une seule ligne, aucun changement, pas d'itinéraire à pied : le train dessert-il les deux gares dans ce sens ?
            parameter("allowed_id[]", line)
            parameter("max_nb_transfers", 0)
            parameter("direct_path", "none")
        } ?: return NavitiaJourneyMapper.impossibleRide(board, alight)
        return NavitiaJourneyMapper.toRideCheck(parsed, lineRef, board, alight, zone)
    }

    /**
     * Info trafic d'une ligne : 1 appel, à chaque rafraîchissement (choix de l'utilisatrice, 14/11/2026).
     * Réponse lourde (RER C : 2,4 Mo, 150 Ko compressés), surtout à cause des parcours des sections, non lus.
     */
    override suspend fun lineReports(lineRef: String): List<Disruption> {
        val line = navitiaLine(lineRef)
        val response = httpClient.primGet("$baseUrl/lines/$line/line_reports", apiKey) {
            parameter("count", 100)
            parameter("disable_geojson", true)
            parameter("depth", 0)
        }
        val body = read(response, allowNotFound = false)
        return decodePrim { NavitiaDisruptionMapper.toDisruptions(NavitiaDisruptionMapper.parseLineReports(body), zone) }
    }

    /**
     * Appel `journeys` à l'heure [at], horaire théorique, sans tracés. Null si Navitia ne trouve aucune solution
     * (il répond alors 404 avec un corps d'erreur).
     */
    private suspend fun journeys(at: Instant, block: HttpRequestBuilder.() -> Unit): JourneysResponseDto? {
        val response = httpClient.primGet("$baseUrl/journeys", apiKey) {
            parameter("datetime", NavitiaIds.DATETIME.format(at.atZone(zone)))
            // Horaire théorique : une perturbation passagère ne doit pas faire disparaître le trajet habituel.
            parameter("data_freshness", "base_schedule")
            // Sans les tracés, la réponse passe d'environ 1,4 Mo à 0,4 Mo.
            parameter("disable_geojson", true)
            // Zone de chaque gare traversée (stop_date_times), pour savoir si une perturbation touche le trajet.
            parameter("depth", 2)
            block()
        }
        val body = read(response, allowNotFound = true)
        val parsed = decodePrim { NavitiaJourneyMapper.parseJourneys(body) }
        val error = parsed.error
        return when {
            error != null && error.id in NO_RESULT_ERRORS -> null
            // Autre erreur Navitia (ex. date_out_of_bounds), ou 404 sans corps d'erreur : le détail reste dans la cause.
            error != null || response.status.value == 404 ->
                throw PrimException(PrimError.SERVER, IllegalStateException("Navitia : ${error?.id ?: "HTTP 404"}"))
            else -> parsed
        }
    }

    /** Familles exclues → modes physiques ; lignes exclues → lignes Navitia (bus toujours exclus à part). */
    internal fun forbiddenUris(filters: SearchFilters): List<String> =
        filters.excludedModes.sortedBy { it.ordinal }
            .flatMap { NavitiaJourneyMapper.PHYSICAL_MODES.getValue(it) }.map { "physical_mode:$it" } +
            filters.excludedLineRefs.sorted().mapNotNull(NavitiaIds::navitiaLine)

    /** Quota, statut HTTP puis corps. Navitia répond 404 avec un corps d'erreur quand il n'y a aucune solution. */
    private suspend fun read(response: HttpResponse, allowNotFound: Boolean): String {
        lastQuota = response.primQuota()
        response.ensurePrimSuccess(allowed = if (allowNotFound) setOf(404) else emptySet())
        return response.bodyAsText()
    }


    private fun navitiaLine(lineRef: String): String =
        NavitiaIds.navitiaLine(lineRef) ?: throw IllegalArgumentException("Ligne inconnue : $lineRef")

    private fun Place.coordParam() = String.format(Locale.ROOT, "%.6f;%.6f", lon, lat)

    internal companion object {
        val PLACE_TYPES = listOf("stop_area", "address", "poi")
        /** Bus exclus pour l'instant (choix produit) : seuls train, RER, métro et tram sont proposés. */
        val ALWAYS_FORBIDDEN = listOf("physical_mode:Bus")
        val NO_RESULT_ERRORS = setOf("no_solution", "no_origin", "no_destination", "no_origin_nor_destination")
    }
}
