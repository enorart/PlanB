package fr.enorart.planb.prim

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

// DTO SIRI Lite (stop-monitoring), limités aux champs utiles. Tous nullables / avec défaut :
// le parsing doit tolérer les champs absents ou ajoutés par l'API.
// Les champs texte sont tantôt "x", tantôt {"value":"x"}, tantôt [{"value":"x"}] → JsonElement + text().

@Serializable
internal data class SiriResponseDto(
    @SerialName("Siri") val siri: SiriDto? = null,
)

@Serializable
internal data class SiriDto(
    @SerialName("ServiceDelivery") val serviceDelivery: ServiceDeliveryDto? = null,
)

@Serializable
internal data class ServiceDeliveryDto(
    @SerialName("StopMonitoringDelivery") val stopMonitoringDelivery: List<StopMonitoringDeliveryDto> = emptyList(),
)

@Serializable
internal data class StopMonitoringDeliveryDto(
    @SerialName("MonitoredStopVisit") val monitoredStopVisit: List<MonitoredStopVisitDto> = emptyList(),
)

@Serializable
internal data class MonitoredStopVisitDto(
    @SerialName("MonitoringRef") val monitoringRef: JsonElement? = null,
    @SerialName("MonitoredVehicleJourney") val monitoredVehicleJourney: MonitoredVehicleJourneyDto? = null,
)

@Serializable
internal data class MonitoredVehicleJourneyDto(
    @SerialName("LineRef") val lineRef: JsonElement? = null,
    @SerialName("FramedVehicleJourneyRef") val framedVehicleJourneyRef: FramedVehicleJourneyRefDto? = null,
    @SerialName("DestinationName") val destinationName: JsonElement? = null,
    @SerialName("MonitoredCall") val monitoredCall: MonitoredCallDto? = null,
)

@Serializable
internal data class FramedVehicleJourneyRefDto(
    @SerialName("DatedVehicleJourneyRef") val datedVehicleJourneyRef: String? = null,
)

@Serializable
internal data class MonitoredCallDto(
    @SerialName("AimedArrivalTime") val aimedArrivalTime: String? = null,
    @SerialName("ExpectedArrivalTime") val expectedArrivalTime: String? = null,
    @SerialName("AimedDepartureTime") val aimedDepartureTime: String? = null,
    @SerialName("ExpectedDepartureTime") val expectedDepartureTime: String? = null,
    @SerialName("ArrivalStatus") val arrivalStatus: String? = null,
    @SerialName("DepartureStatus") val departureStatus: String? = null,
    @SerialName("DeparturePlatformName") val departurePlatformName: JsonElement? = null,
    @SerialName("ArrivalPlatformName") val arrivalPlatformName: JsonElement? = null,
)
