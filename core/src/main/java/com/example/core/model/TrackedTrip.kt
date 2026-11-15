package com.example.core.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.time.Instant

// Suivi du trajet en cours (« Suivre ce trajet »), enregistré dans un fichier (config/TrackedTripCodec) pour
// survivre à l'arrêt de l'application. Les @SerialName figent les noms des champs dans le fichier.

/**
 * Trajet suivi : une option figée au moment du clic (une modification ultérieure de l'option ne casse pas le suivi)
 * et les trains choisis, mis à jour à chaque rafraîchissement par [com.example.core.engine.TripTracker].
 */
@Serializable
data class TrackedTrip(
    /** Déplacement d'origine (« aller », « retour »). */
    @SerialName("journey_id") val journeyId: String,
    @SerialName("option") val option: RouteOption,
    @SerialName("started_at") @Serializable(with = InstantIsoSerializer::class) val startedAt: Instant,
    /** Heure de départ du point A : suit le premier train tant qu'on n'est pas parti, figée ensuite. */
    @SerialName("leave_at") @Serializable(with = InstantIsoSerializer::class) val leaveAt: Instant,
    /** Arrivée prévue au moment du clic : référence pour afficher le retard. */
    @SerialName("planned_arrival") @Serializable(with = InstantIsoSerializer::class) val plannedArrival: Instant,
    /** Un élément par segment Ride de l'option, dans l'ordre. */
    @SerialName("rides") val rides: List<TrackedRide>,
    /** Changements de train survenus pendant le suivi, du plus ancien au plus récent. */
    @SerialName("changes") val changes: List<TripChange> = emptyList(),
) {
    fun ride(segmentIndex: Int): TrackedRide? = rides.firstOrNull { it.segmentIndex == segmentIndex }
}

/** Train choisi pour un segment Ride : heures prévues au départ du suivi, et dernières valeurs connues. */
@Serializable
data class TrackedRide(
    /** Index du segment dans [RouteOption.segments]. */
    @SerialName("segment_index") val segmentIndex: Int,
    /** Train suivi ; null pour un départ estimé par fréquence (métro hors temps réel) ou à choisir à nouveau. */
    @SerialName("journey_ref") val journeyRef: String?,
    @SerialName("planned_departure") @Serializable(with = InstantIsoSerializer::class) val plannedDeparture: Instant,
    @SerialName("planned_arrival") @Serializable(with = InstantIsoSerializer::class) val plannedArrival: Instant,
    /** Dernier départ connu (un train parti n'est plus listé à sa gare de montée : on garde la dernière valeur). */
    @SerialName("departure") @Serializable(with = InstantIsoSerializer::class) val departure: Instant,
    /** Dernière arrivée connue (même raison, une fois le train arrivé). */
    @SerialName("arrival") @Serializable(with = InstantIsoSerializer::class) val arrival: Instant,
    @SerialName("departure_estimated") val departureEstimated: Boolean = false,
    @SerialName("arrival_estimated") val arrivalEstimated: Boolean = false,
    @SerialName("platform") val platform: String? = null,
    @SerialName("stays_on_board") val staysOnBoard: Boolean = false,
    /** Ne pas prendre de train avant cette heure (« J'ai raté ce train »). */
    @SerialName("not_before") @Serializable(with = InstantIsoSerializer::class) val notBefore: Instant? = null,
    /** Train à choisir à nouveau au prochain calcul, pour cette raison (« J'ai raté ce train »). */
    @SerialName("pending_change") val pendingChange: ChangeReason? = null,
)

@Serializable
enum class ChangeReason {
    /** Le train choisi est supprimé. */
    @SerialName("cancelled") CANCELLED,

    /** Le train précédent arrive trop tard pour la correspondance. */
    @SerialName("missed_connection") MISSED_CONNECTION,

    /** L'utilisatrice a indiqué avoir raté le train. */
    @SerialName("missed_by_user") MISSED_BY_USER,
}

/** Remplacement d'un train pendant le suivi. [newDeparture] null : aucun autre train trouvé. */
@Serializable
data class TripChange(
    @SerialName("at") @Serializable(with = InstantIsoSerializer::class) val at: Instant,
    @SerialName("segment_index") val segmentIndex: Int,
    @SerialName("line_label") val lineLabel: String,
    @SerialName("reason") val reason: ChangeReason,
    @SerialName("previous_departure") @Serializable(with = InstantIsoSerializer::class) val previousDeparture: Instant,
    @SerialName("new_departure") @Serializable(with = InstantIsoSerializer::class) val newDeparture: Instant?,
)

/** Instant stocké en ISO-8601 UTC (« 2026-11-15T16:31:58Z »), lisible dans le fichier. */
object InstantIsoSerializer : KSerializer<Instant> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("com.example.core.InstantIso", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: Instant) = encoder.encodeString(value.toString())

    override fun deserialize(decoder: Decoder): Instant = Instant.parse(decoder.decodeString())
}
