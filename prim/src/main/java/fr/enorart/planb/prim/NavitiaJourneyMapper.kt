package fr.enorart.planb.prim

import fr.enorart.planb.core.config.stableId
import fr.enorart.planb.core.model.LineStop
import fr.enorart.planb.core.model.Place
import fr.enorart.planb.core.model.PlaceLine
import fr.enorart.planb.core.model.RideCheck
import fr.enorart.planb.core.model.RideStop
import fr.enorart.planb.core.model.RouteOption
import fr.enorart.planb.core.model.Segment
import fr.enorart.planb.core.model.TransitLine
import fr.enorart.planb.core.model.TransitMode
import fr.enorart.planb.core.model.TripProposal
import kotlinx.serialization.json.Json
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Convertit les réponses Navitia en objets de :core. Fonction pure, sans réseau.
 *
 * Point clé : chaque arrêt Navitia (`stop_point`) porte un code `netex_monomodal_stopplace`
 * qui est exactement la zone d'arrêt attendue par stop-monitoring (`STIF:StopArea:SP:<id>:`),
 * pour les gares comme pour les quais de métro, tram ou bus. Les options produites sont donc
 * directement utilisables par le moteur.
 */
object NavitiaJourneyMapper {

    /** Marge minimale de correspondance (Navitia n'en indique parfois aucune dans une même gare). */
    val MIN_TRANSFER_MARGIN: Duration = Duration.ofMinutes(2)

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    internal fun parseJourneys(body: String): JourneysResponseDto = json.decodeFromString(JourneysResponseDto.serializer(), body)
    internal fun parsePlaces(body: String): PlacesResponseDto = json.decodeFromString(PlacesResponseDto.serializer(), body)
    internal fun parseLines(body: String): LinesResponseDto = json.decodeFromString(LinesResponseDto.serializer(), body)
    internal fun parseStopPoints(body: String): StopPointsResponseDto =
        json.decodeFromString(StopPointsResponseDto.serializer(), body)

    /**
     * Gares d'une ligne, une par zone d'arrêt (le métro a un `stop_point` par quai, même code), triées par nom.
     * Le calculateur est interrogé avec la zone Navitia (`stop_area`), qui couvre les quais des deux sens :
     * vérifié le 08/11/2026 sur le M14 (Saint-Ouen ↔ Saint-Denis - Pleyel) et la H.
     */
    internal fun toLineStops(response: StopPointsResponseDto): List<LineStop> = response.stopPoints
        .mapNotNull { dto ->
            LineStop(
                name = dto.name ?: return@mapNotNull null,
                stopRef = NavitiaIds.stopAreaRef(dto.codes) ?: return@mapNotNull null,
                searchId = dto.stopArea?.id ?: dto.id ?: return@mapNotNull null,
            )
        }
        .distinctBy { it.stopRef }
        .sortedBy { it.name.lowercase() }

    /**
     * Résultat de la vérification d'un trajet (`journeys` limité à une ligne, sans changement) : le premier itinéraire
     * fait d'une seule section en transport sur cette ligne donne le trajet, construit comme pour les propositions.
     */
    internal fun toRideCheck(
        response: JourneysResponseDto,
        lineRef: String,
        board: LineStop,
        alight: LineStop,
        zone: ZoneId = ZoneId.of("Europe/Paris"),
    ): RideCheck {
        for (journey in response.journeys) {
            val sections = journey.sections.filter { it.type == "public_transport" }
            val section = sections.singleOrNull() ?: continue
            val ride = toRide(section) ?: continue
            if (ride.lineRef != lineRef) continue
            val departure = section.departureDateTime?.toInstant(zone) ?: continue
            val arrival = section.arrivalDateTime?.toInstant(zone) ?: continue
            return RideCheck.Ok(ride, departure, arrival)
        }
        return impossibleRide(board, alight)
    }

    internal fun impossibleRide(board: LineStop, alight: LineStop) =
        RideCheck.Impossible("Aucun train de cette ligne ne va de ${board.name} à ${alight.name} sans changement.")

    /** Modes physiques Navitia de chaque famille (les autres modes : navettes, funiculaire… ne sont pas filtrables). */
    internal val PHYSICAL_MODES: Map<TransitMode, List<String>> = mapOf(
        TransitMode.TRAIN to listOf("LocalTrain", "Train"),
        TransitMode.RER to listOf("RapidTransit"),
        TransitMode.METRO to listOf("Metro"),
        TransitMode.TRAM to listOf("Tramway"),
    )

    /**
     * Lignes filtrables, avec le même libellé que dans les options (« RER D », « M14 », « T8 », « H »).
     * Les lignes de même libellé sont regroupées (les 10 lignes TER deviennent « TER »).
     */
    internal fun toLines(response: LinesResponseDto): List<TransitLine> = response.lines
        .mapNotNull { dto ->
            val physical = dto.physicalModes.firstNotNullOfOrNull { it.id?.removePrefix("physical_mode:") } ?: return@mapNotNull null
            val mode = PHYSICAL_MODES.entries.firstOrNull { physical in it.value }?.key ?: return@mapNotNull null
            val ref = dto.id?.let(NavitiaIds::primLineRef) ?: return@mapNotNull null
            val code = dto.code ?: dto.name ?: return@mapNotNull null
            TransitLine(lineLabel(physical, null, code), mode, setOf(ref), dto.color?.takeIf { it.isNotBlank() })
        }
        .groupBy { it.mode to it.label }
        .map { (_, same) -> same.first().copy(refs = same.flatMap { it.refs }.toSet()) }
        .sortedWith(compareBy<TransitLine>({ it.mode.ordinal }, { it.label.naturalKey() }))

    /** Tri naturel : « M3 », « M3B », « M4 »… « M14 » ; « T2 » avant « T10 ». */
    private fun String.naturalKey(): String = replace(Regex("\\d+")) { it.value.padStart(4, '0') }

    /**
     * Lieux affichables (avec coordonnées), dans l'ordre de pertinence de Navitia. Les arrêts desservis seulement par
     * des bus (ou d'autres modes non proposés) sont écartés : l'app ne propose pas les bus pour l'instant.
     */
    internal fun toPlaces(response: PlacesResponseDto): List<Place> = response.places.mapNotNull { dto ->
        if (dto.embeddedType == "stop_area" && dto.embedded?.lines.orEmpty().let { it.isNotEmpty() && toPlaceLines(it).isEmpty() }) {
            return@mapNotNull null
        }
        val coord = dto.embedded?.coord ?: return@mapNotNull null
        val lon = coord.lon?.toDoubleOrNull() ?: return@mapNotNull null
        val lat = coord.lat?.toDoubleOrNull() ?: return@mapNotNull null
        Place(
            id = dto.id ?: return@mapNotNull null,
            name = dto.name ?: dto.embedded?.name ?: return@mapNotNull null,
            kind = when (dto.embeddedType) {
                "stop_area" -> Place.Kind.STOP_AREA
                "address" -> Place.Kind.ADDRESS
                "poi" -> Place.Kind.POI
                else -> Place.Kind.OTHER
            },
            lon = lon,
            lat = lat,
            shortName = dto.embedded?.name?.takeIf { it.isNotBlank() },
            district = dto.embedded?.region(9),
            city = dto.embedded?.region(8),
            postalCode = dto.embedded?.postalCode(),
            category = dto.embedded?.poiType?.name?.takeIf { it.isNotBlank() },
            lines = dto.embedded?.lines.orEmpty().let(::toPlaceLines),
        )
    }

    private fun EmbeddedDto.region(level: Int): String? =
        administrativeRegions.firstOrNull { it.level == level }?.name?.takeIf { it.isNotBlank() }

    /**
     * Code postal de la région la plus précise qui en a un seul (« 75001 ») ; une plage (« 75000-75116 », la commune de
     * Paris) est ignorée. Une liste (« 93200;93210 ») donne son premier code.
     */
    private fun EmbeddedDto.postalCode(): String? = administrativeRegions
        .sortedByDescending { it.level ?: 0 }
        .firstNotNullOfOrNull { region ->
            val zip = region.zipCode?.trim().orEmpty()
            if ('-' in zip) null else Regex("\\d{5}").find(zip)?.value
        }

    /** Lignes d'un arrêt, hors bus (et autres modes non proposés), une par libellé, triées comme [toLines]. */
    private fun toPlaceLines(lines: List<NavitiaLineDto>): List<PlaceLine> = lines
        .mapNotNull { dto ->
            val physical = dto.physicalModes.firstNotNullOfOrNull { it.id?.removePrefix("physical_mode:") } ?: return@mapNotNull null
            val mode = PHYSICAL_MODES.entries.firstOrNull { physical in it.value }?.key ?: return@mapNotNull null
            val code = (dto.code ?: dto.name)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            PlaceLine(lineLabel(physical, null, code), mode, dto.color?.takeIf { it.isNotBlank() })
        }
        .distinctBy { it.label }
        .sortedWith(compareBy<PlaceLine>({ it.mode.ordinal }, { it.label.naturalKey() }))

    /**
     * Options proposées, dans l'ordre de Navitia : itinéraires inutilisables écartés,
     * un seul exemplaire par enchaînement (ligne, montée, descente).
     */
    internal fun toProposals(
        response: JourneysResponseDto,
        fromLabel: String,
        toLabel: String,
        zone: ZoneId = ZoneId.of("Europe/Paris"),
    ): List<TripProposal> = response.journeys
        .mapNotNull { toProposal(it, fromLabel, toLabel, zone) }
        .distinctBy { it.option.id }

    internal fun toProposal(journey: NavitiaJourneyDto, fromLabel: String, toLabel: String, zone: ZoneId): TripProposal? {
        val segments = mutableListOf<Segment>()
        val rides = mutableListOf<Segment.Ride>()
        var pendingWalk = Duration.ZERO   // marche cumulée depuis le dernier trajet en transport
        var stayIn = false                // « rester dans le véhicule » entre deux sections

        for (section in journey.sections) {
            when {
                section.type == "public_transport" -> {
                    val ride = toRide(section) ?: return null   // section absurde ou incomplète → itinéraire écarté
                    if (rides.isEmpty()) {
                        if (pendingWalk > Duration.ZERO) {
                            segments += Segment.Walk(pendingWalk.ceilToMinute(), "$fromLabel → ${ride.boardLabel}")
                        }
                        segments += ride
                    } else {
                        val margin = if (stayIn) Duration.ZERO else maxOf(pendingWalk.ceilToMinute(), MIN_TRANSFER_MARGIN)
                        segments += ride.copy(transferMargin = margin)
                    }
                    rides += ride
                    pendingWalk = Duration.ZERO
                    stayIn = false
                }
                section.type == "stay_in" || section.transferType == "stay_in" -> stayIn = true
                section.type in WALK_SECTIONS -> pendingWalk += Duration.ofSeconds(section.duration.coerceAtLeast(0))
                else -> Unit   // waiting, etc. : l'attente est calculée par le moteur
            }
        }
        if (rides.isEmpty()) return null   // marche seule
        if (pendingWalk > Duration.ZERO) {
            segments += Segment.Walk(pendingWalk.ceilToMinute(), "${rides.last().alightLabel} → $toLabel")
        }

        val option = RouteOption("", rides.joinToString(" + ") { it.lineLabel }, segments)
        return TripProposal(
            option = option.copy(id = option.stableId()),
            departure = journey.departureDateTime?.toInstant(zone) ?: return null,
            arrival = journey.arrivalDateTime?.toInstant(zone) ?: return null,
            transfers = journey.nbTransfers,
        )
    }

    private fun toRide(section: SectionDto): Segment.Ride? {
        if (section.duration <= 0) return null
        val from = section.from?.stopPoint ?: return null
        val to = section.to?.stopPoint ?: return null
        if (from.id == null || from.id == to.id) return null
        val boardRef = NavitiaIds.stopAreaRef(from.codes) ?: return null
        val alightRef = NavitiaIds.stopAreaRef(to.codes) ?: return null
        val lineRef = section.links.firstOrNull { it.type == "line" }?.id?.let(NavitiaIds::primLineRef) ?: return null
        val mode = section.links.firstOrNull { it.type == "physical_mode" }?.id?.removePrefix("physical_mode:")
        if (mode in EXCLUDED_MODES) return null   // bus : pas encore pris en charge, itinéraire écarté
        val info = section.displayInformations
        val code = info?.code ?: info?.label ?: return null
        val isTrain = mode in TRAIN_MODES
        return Segment.Ride(
            lineRef = lineRef,
            lineLabel = lineLabel(mode, info?.commercialMode, code),
            boardStopRef = boardRef,
            alightStopRef = alightRef,
            boardLabel = from.name ?: boardRef,
            alightLabel = to.name ?: alightRef,
            typicalRide = Duration.ofSeconds(section.duration),
            // Trains : le sens se déduit du rapprochement par journeyRef, pas besoin de filtre ni de fréquence.
            directionFilter = if (isTrain) null else info?.direction?.withoutCommune(),
            fallbackHeadway = if (isTrain) null else FALLBACK_HEADWAY[mode] ?: DEFAULT_FALLBACK_HEADWAY,
            via = viaOf(section),
        )
    }

    /**
     * Gares traversées, dans l'ordre (info trafic). Vide si une zone manque (réponse sans `depth=2`) :
     * un parcours incomplet ferait croire qu'une section n'est pas sur le trajet.
     */
    private fun viaOf(section: SectionDto): List<RideStop> {
        val stops = section.stopDateTimes.map { it.stopPoint }
        val via = stops.mapNotNull { sp -> sp?.stopArea?.id?.let { RideStop(it, NavitiaIds.stopAreaRef(sp.codes)) } }
        return if (via.size == stops.size && via.size >= 2) via else emptyList()
    }

    /** Libellé court : « H », « RER D », « M14 », « T8 », « Bus 153 ». */
    private fun lineLabel(mode: String?, commercialMode: String?, code: String): String = when (mode) {
        "RapidTransit" -> "RER $code"
        "LocalTrain", "Train", "LongDistanceTrain" -> code
        "Metro" -> "M$code"
        "Tramway" -> if (code.startsWith("T")) code else "T$code"
        "Bus" -> "Bus $code"
        else -> listOfNotNull(commercialMode, code).joinToString(" ")
    }

    /** "Saint-Denis - Pleyel (Saint-Denis)" → "Saint-Denis - Pleyel", comme le DestinationName SIRI. */
    private fun String.withoutCommune(): String = substringBefore(" (").trim()

    private fun String.toInstant(zone: ZoneId): Instant? =
        runCatching { LocalDateTime.parse(this, NavitiaIds.DATETIME).atZone(zone).toInstant() }.getOrNull()

    private fun Duration.ceilToMinute(): Duration {
        val minutes = (seconds + 59) / 60
        return Duration.ofMinutes(minutes)
    }

    private val WALK_SECTIONS = setOf("street_network", "crow_fly", "transfer")
    /** Modes non proposés pour l'instant (choix produit), même si Navitia en renvoie. */
    private val EXCLUDED_MODES = setOf("Bus", "Coach")
    private val TRAIN_MODES = setOf("RapidTransit", "LocalTrain", "Train", "LongDistanceTrain")

    /**
     * Fréquence de repli prudente par mode. Le moteur mesure d'abord l'écart réel entre les passages
     * connus ; cette valeur ne sert que si la mesure est impossible. Modifiable par option.
     */
    private val FALLBACK_HEADWAY = mapOf(
        "Metro" to Duration.ofMinutes(5),
        "Tramway" to Duration.ofMinutes(8),
    )
    private val DEFAULT_FALLBACK_HEADWAY: Duration = Duration.ofMinutes(15)
}
