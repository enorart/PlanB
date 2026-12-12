package fr.enorart.planb.prim

import fr.enorart.planb.core.model.ApiQuota
import fr.enorart.planb.core.model.LineIcon
import fr.enorart.planb.core.source.LineIconSource
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Logos officiels des lignes : API IDFM « Signalétique » (génération des indices de lignes), même clé PRIM.
 *
 * Vérifié le 05/12/2026 sur de vraies réponses, la documentation est inexacte sur deux points :
 * - le sprite se demande sur `…/ilico/getIcon/sprite` (`/icons/sprite` et `/getSprite` : 404) ; il partage le quota
 *   de getIcon, **50 appels/jour** ;
 * - `lastUpdate` attend une date `DDMMYYYY` (pas ISO 8601).
 * Sans les bus : 46 lignes, 57 Ko (15 Ko compressés) ; depuis une date : seulement les logos modifiés.
 */
class IlicoClient(
    private val apiKey: ApiKeyProvider,
    private val httpClient: HttpClient = PrimClient.defaultHttpClient(),
    private val baseUrl: String = "https://prim.iledefrance-mobilites.fr/marketplace/ilico",
) : LineIconSource {

    @Volatile
    var lastQuota: ApiQuota? = null
        private set

    override suspend fun fetchIcons(since: LocalDate?): Map<String, LineIcon> {
        val response = httpClient.primGet("$baseUrl/getIcon/sprite", apiKey) {
            headers.remove(HttpHeaders.Accept)
            header(HttpHeaders.Accept, "image/svg+xml")
            parameter("getAll", true)
            parameter("transportMode", TRANSPORT_MODES)
            since?.let { parameter("lastUpdate", LAST_UPDATE.format(it)) }
        }
        lastQuota = response.primQuota()
        response.ensurePrimSuccess()
        val body = response.bodyAsText()
        return decodePrim { SpriteParser.parse(body) }
    }

    internal companion object {
        /** Tous les modes sauf les bus (pas affichés par Plan B). */
        const val TRANSPORT_MODES = "metro,tram,train,rer,cable"

        val LAST_UPDATE: DateTimeFormatter = DateTimeFormatter.ofPattern("ddMMyyyy")
    }
}
