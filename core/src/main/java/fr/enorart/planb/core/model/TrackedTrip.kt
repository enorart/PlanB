package fr.enorart.planb.core.model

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
 * et les trains choisis, mis à jour à chaque rafraîchissement par [fr.enorart.planb.core.engine.TripTracker].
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
    /** État du choix de train pour ce segment (train identifié, départ estimé, à choisir…). */
    @SerialName("choice") val choice: RideChoice,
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
    /**
     * Correspondance seulement : trains de la même ligne qui desservent la descente, partant après l'arrivée réelle du
     * train précédent mais avant le train choisi (dans la marge), du plus proche du train choisi au plus ancien.
     * Mémorisés tant qu'ils sont listés à la gare de montée (un train parti n'y est plus) : « J'ai pris le train
     * d'avant » reste possible une fois à bord.
     */
    @SerialName("earlier") val earlier: List<EarlierTrain> = emptyList(),
    /**
     * Dernier départ suivant connu (Plan B, « Suivant à … ») : gardé pour les calculs sans données (démarrage,
     * rafraîchissement anti-rebond, gare en erreur), où il ne peut pas être recalculé.
     */
    @SerialName("next_departure") @Serializable(with = InstantIsoSerializer::class) val nextDeparture: Instant? = null,
    @SerialName("next_estimated") val nextEstimated: Boolean = false,
    /**
     * Départ du dernier train signalé raté (« J'ai raté ce train ») : plus aucun train partant à cette heure ou avant
     * n'est choisi pour ce segment, quel que soit le calcul (train à choisir, départ estimé rechoisi, remplacement).
     */
    @SerialName("missed_departure") @Serializable(with = InstantIsoSerializer::class) val missedDeparture: Instant? = null,
) {
    /** Train suivi, s'il est identifié. */
    val journeyRef: String?
        get() = when (choice) {
            is RideChoice.Train -> choice.journeyRef
            is RideChoice.Advance -> choice.journeyRef
            RideChoice.Estimated, is RideChoice.ToChoose -> null
        }

    /** Train indiqué par l'utilisatrice (« J'ai pris le train d'avant »). */
    val takenByUser: Boolean get() = (choice as? RideChoice.Train)?.takenByUser == true
}

/**
 * Choix du train d'un segment pendant le suivi. Chaque cas a sa règle dans [fr.enorart.planb.core.engine.TripTracker] :
 * le train est gardé, rechoisi ou figé selon ce cas, l'heure et les données reçues.
 */
@Serializable
sealed interface RideChoice {
    /**
     * Train identifié, gardé tant qu'il reste valable (sinon remplacé par le suivant). [takenByUser] : indiqué par
     * l'utilisatrice (« J'ai pris le train d'avant »), jamais remplacé pour correspondance ratée.
     */
    @Serializable
    @SerialName("train")
    data class Train(
        @SerialName("journey_ref") val journeyRef: String,
        @SerialName("taken_by_user") val takenByUser: Boolean = false,
    ) : RideChoice

    /**
     * Départ sans train identifié (estimé par fréquence, métro hors temps réel) : rechoisi à chaque calcul, figé une
     * fois l'heure passée.
     */
    @Serializable
    @SerialName("estimated")
    data object Estimated : RideChoice

    /**
     * Train identifié, à avancer si possible : un train d'avant a été pris plus tôt dans le trajet, la correspondance
     * peut être plus tôt. Redevient [Train] au calcul suivant (avancé ou non).
     */
    @Serializable
    @SerialName("advance")
    data class Advance(@SerialName("journey_ref") val journeyRef: String) : RideChoice

    /**
     * Train à choisir à nouveau (« J'ai raté ce train »), pas avant [notBefore] (et jamais le train raté :
     * [TrackedRide.missedDeparture]). [reason] : changement à noter quand le choix est fait ; null s'il a déjà été noté
     * (aucun train trouvé, nouvel essai au calcul suivant).
     */
    @Serializable
    @SerialName("to_choose")
    data class ToChoose(
        @SerialName("reason") val reason: ChangeReason?,
        @SerialName("not_before") @Serializable(with = InstantIsoSerializer::class) val notBefore: Instant? = null,
    ) : RideChoice
}

/** Train plus tôt que le train choisi, attrapable si la correspondance est plus rapide que la marge. */
@Serializable
data class EarlierTrain(
    @SerialName("journey_ref") val journeyRef: String,
    @SerialName("departure") @Serializable(with = InstantIsoSerializer::class) val departure: Instant,
    @SerialName("arrival") @Serializable(with = InstantIsoSerializer::class) val arrival: Instant,
    @SerialName("arrival_estimated") val arrivalEstimated: Boolean = false,
    @SerialName("platform") val platform: String? = null,
)

@Serializable
enum class ChangeReason {
    /** Le train choisi est supprimé. */
    @SerialName("cancelled") CANCELLED,

    /** Le train précédent arrive trop tard pour la correspondance. */
    @SerialName("missed_connection") MISSED_CONNECTION,

    /** L'utilisatrice a indiqué avoir raté le train. */
    @SerialName("missed_by_user") MISSED_BY_USER,

    /** L'utilisatrice a indiqué avoir pris un train plus tôt que celui prévu (correspondance plus rapide que la marge). */
    @SerialName("taken_earlier") TAKEN_EARLIER,

    /** Correspondance avancée grâce à un train d'avant pris plus tôt dans le trajet. */
    @SerialName("earlier_connection") EARLIER_CONNECTION,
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
        PrimitiveSerialDescriptor("fr.enorart.planb.core.InstantIso", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: Instant) = encoder.encodeString(value.toString())

    override fun deserialize(decoder: Decoder): Instant = Instant.parse(decoder.decodeString())
}
