package fr.enorart.planb.prim

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// DTO Navitia (calculateur d'itinéraires PRIM), limités aux champs utilisés. Tout est nullable :
// la réponse est volumineuse et ses champs varient selon le type de section ou de lieu.

@Serializable
internal data class NavitiaErrorDto(
    @SerialName("id") val id: String? = null,
    @SerialName("message") val message: String? = null,
)

@Serializable
internal data class CoordDto(
    // Navitia envoie les coordonnées sous forme de chaînes ("49.025446").
    @SerialName("lon") val lon: String? = null,
    @SerialName("lat") val lat: String? = null,
)

@Serializable
internal data class CodeDto(
    @SerialName("type") val type: String? = null,
    @SerialName("value") val value: String? = null,
)

@Serializable
internal data class EmbeddedDto(
    @SerialName("id") val id: String? = null,
    @SerialName("name") val name: String? = null,
    @SerialName("coord") val coord: CoordDto? = null,
    @SerialName("codes") val codes: List<CodeDto> = emptyList(),
    // Détails d'un résultat de `places` (affichage) :
    @SerialName("administrative_regions") val administrativeRegions: List<AdminRegionDto> = emptyList(),
    /** Lignes d'un arrêt (`stop_area`), bus compris. */
    @SerialName("lines") val lines: List<NavitiaLineDto> = emptyList(),
    /** Catégorie d'un point d'intérêt (`poi`). */
    @SerialName("poi_type") val poiType: PoiTypeDto? = null,
)

/** Région administrative : niveau 8 = commune, 9 = arrondissement, 10 = quartier ; code postal parfois une plage. */
@Serializable
internal data class AdminRegionDto(
    @SerialName("name") val name: String? = null,
    @SerialName("level") val level: Int? = null,
    @SerialName("zip_code") val zipCode: String? = null,
)

@Serializable
internal data class PoiTypeDto(
    @SerialName("name") val name: String? = null,
)

/** Lieu Navitia : l'objet détaillé est dans le champ nommé par [embeddedType]. */
@Serializable
internal data class NavitiaPlaceDto(
    @SerialName("id") val id: String? = null,
    @SerialName("name") val name: String? = null,
    @SerialName("embedded_type") val embeddedType: String? = null,
    @SerialName("stop_area") val stopArea: EmbeddedDto? = null,
    @SerialName("stop_point") val stopPoint: EmbeddedDto? = null,
    @SerialName("address") val address: EmbeddedDto? = null,
    @SerialName("poi") val poi: EmbeddedDto? = null,
    @SerialName("administrative_region") val administrativeRegion: EmbeddedDto? = null,
) {
    val embedded: EmbeddedDto?
        get() = when (embeddedType) {
            "stop_area" -> stopArea
            "stop_point" -> stopPoint
            "address" -> address
            "poi" -> poi
            "administrative_region" -> administrativeRegion
            else -> null
        }
}

@Serializable
internal data class PlacesResponseDto(
    @SerialName("places") val places: List<NavitiaPlaceDto> = emptyList(),
    @SerialName("error") val error: NavitiaErrorDto? = null,
)

@Serializable
internal data class LinkDto(
    @SerialName("id") val id: String? = null,
    @SerialName("type") val type: String? = null,
)

@Serializable
internal data class DisplayInformationsDto(
    @SerialName("commercial_mode") val commercialMode: String? = null,
    @SerialName("code") val code: String? = null,
    @SerialName("label") val label: String? = null,
    @SerialName("direction") val direction: String? = null,
)

@Serializable
internal data class SectionDto(
    /** public_transport, street_network, transfer, waiting, crow_fly, stay_in… */
    @SerialName("type") val type: String? = null,
    @SerialName("transfer_type") val transferType: String? = null,
    @SerialName("duration") val duration: Long = 0,
    @SerialName("from") val from: NavitiaPlaceDto? = null,
    @SerialName("to") val to: NavitiaPlaceDto? = null,
    @SerialName("display_informations") val displayInformations: DisplayInformationsDto? = null,
    @SerialName("links") val links: List<LinkDto> = emptyList(),
    /** Heure locale (Europe/Paris), format 20261109T080540. */
    @SerialName("departure_date_time") val departureDateTime: String? = null,
    @SerialName("arrival_date_time") val arrivalDateTime: String? = null,
    /** Gares traversées dans l'ordre, montée et descente comprises. */
    @SerialName("stop_date_times") val stopDateTimes: List<StopDateTimeDto> = emptyList(),
)

@Serializable
internal data class NavitiaJourneyDto(
    @SerialName("duration") val duration: Long = 0,
    @SerialName("nb_transfers") val nbTransfers: Int = 0,
    /** Heure locale (Europe/Paris), format 20261109T080435. */
    @SerialName("departure_date_time") val departureDateTime: String? = null,
    @SerialName("arrival_date_time") val arrivalDateTime: String? = null,
    @SerialName("sections") val sections: List<SectionDto> = emptyList(),
)

@Serializable
internal data class JourneysResponseDto(
    @SerialName("journeys") val journeys: List<NavitiaJourneyDto> = emptyList(),
    @SerialName("error") val error: NavitiaErrorDto? = null,
)

@Serializable
internal data class NavitiaLineDto(
    @SerialName("id") val id: String? = null,
    @SerialName("code") val code: String? = null,
    @SerialName("name") val name: String? = null,
    @SerialName("color") val color: String? = null,
    @SerialName("physical_modes") val physicalModes: List<LinkDto> = emptyList(),
)

@Serializable
internal data class LinesResponseDto(
    @SerialName("lines") val lines: List<NavitiaLineDto> = emptyList(),
    @SerialName("error") val error: NavitiaErrorDto? = null,
)

/** Arrêt d'une ligne (`lines/{id}/stop_points`) : un par quai pour le métro, d'où le regroupement par code. */
@Serializable
internal data class StopPointDto(
    @SerialName("id") val id: String? = null,
    @SerialName("name") val name: String? = null,
    @SerialName("codes") val codes: List<CodeDto> = emptyList(),
    @SerialName("stop_area") val stopArea: EmbeddedDto? = null,
)

@Serializable
internal data class StopPointsResponseDto(
    @SerialName("stop_points") val stopPoints: List<StopPointDto> = emptyList(),
    @SerialName("error") val error: NavitiaErrorDto? = null,
)

/** Gare traversée d'une section (`stop_date_times`) ; la zone n'est présente qu'avec `depth=2`. */
@Serializable
internal data class StopDateTimeDto(
    @SerialName("stop_point") val stopPoint: StopPointDto? = null,
)

// Info trafic (`lines/{id}/line_reports`), vérifiée le 14/11/2026 sur H, RER C, RER D et M14.

@Serializable
internal data class LineReportsResponseDto(
    @SerialName("disruptions") val disruptions: List<DisruptionDto> = emptyList(),
    @SerialName("error") val error: NavitiaErrorDto? = null,
)

@Serializable
internal data class DisruptionDto(
    /** Identifiant de l'impact (une perturbation peut en avoir plusieurs). */
    @SerialName("id") val id: String? = null,
    @SerialName("disruption_id") val disruptionId: String? = null,
    /** "travaux", "perturbation"… */
    @SerialName("cause") val cause: String? = null,
    /** Ex. ["Ascenseur"], ["Actualité"]. */
    @SerialName("tags") val tags: List<String>? = null,
    @SerialName("severity") val severity: SeverityDto? = null,
    @SerialName("application_periods") val applicationPeriods: List<PeriodDto> = emptyList(),
    @SerialName("messages") val messages: List<MessageDto> = emptyList(),
    @SerialName("impacted_objects") val impactedObjects: List<ImpactedObjectDto> = emptyList(),
    /** Heure locale, format 20261114T154849. */
    @SerialName("updated_at") val updatedAt: String? = null,
)

@Serializable
internal data class SeverityDto(
    /** NO_SERVICE, REDUCED_SERVICE, SIGNIFICANT_DELAYS, DETOUR, OTHER_EFFECT… */
    @SerialName("effect") val effect: String? = null,
)

@Serializable
internal data class PeriodDto(
    @SerialName("begin") val begin: String? = null,
    @SerialName("end") val end: String? = null,
)

@Serializable
internal data class MessageDto(
    @SerialName("text") val text: String? = null,
    @SerialName("channel") val channel: ChannelDto? = null,
)

@Serializable
internal data class ChannelDto(
    @SerialName("name") val name: String? = null,
    /** "title", "web", "notification", "email", "sms", "pids"… */
    @SerialName("types") val types: List<String> = emptyList(),
)

@Serializable
internal data class ImpactedObjectDto(
    /** Ligne, zone (`stop_area`) ou quai (`stop_point`). */
    @SerialName("pt_object") val ptObject: NavitiaPlaceDto? = null,
    @SerialName("impacted_section") val impactedSection: ImpactedSectionDto? = null,
    @SerialName("impacted_rail_section") val impactedRailSection: ImpactedSectionDto? = null,
)

/** Section touchée, entre deux zones (`stop_area:IDFM:N`). Les `routes` (très volumineuses) ne sont pas lues. */
@Serializable
internal data class ImpactedSectionDto(
    @SerialName("from") val from: NavitiaPlaceDto? = null,
    @SerialName("to") val to: NavitiaPlaceDto? = null,
)
