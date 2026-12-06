package fr.enorart.planb.core.config

import fr.enorart.planb.core.model.DurationSecondsSerializer
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalTime

// Réglages des widgets d'écran d'accueil, enregistrés dans files/widgets.json (WidgetConfigCodec).
// Les @SerialName figent les noms des champs dans le fichier.

/** Réglages d'un widget posé ([widgetId] : identifiant donné par Android). Tous facultatifs. */
@Serializable
data class WidgetConfig(
    @SerialName("widget_id") val widgetId: Int,
    @SerialName("journey") val journey: WidgetJourney = WidgetJourney.AUTO,
    /** Mode [WidgetJourney.AUTO] : Retour à partir de cette heure, Aller avant. */
    @SerialName("switch_at") @Serializable(with = LocalTimeSerializer::class) val switchAt: LocalTime = DEFAULT_SWITCH_AT,
    @SerialName("refresh") val refresh: RefreshPlan = RefreshPlan(),
) {
    companion object {
        val DEFAULT_SWITCH_AT: LocalTime = LocalTime.of(13, 0)
    }
}

/** Déplacement affiché par un widget. */
@Serializable
enum class WidgetJourney {
    @SerialName("outbound") OUTBOUND,
    @SerialName("return") RETURN,

    /** Aller ou Retour selon l'heure ([WidgetConfig.switchAt]). */
    @SerialName("auto") AUTO,
}

/** Plage horaire d'une même journée, [start] inclus, [end] exclu. */
@Serializable
data class TimeWindow(
    @SerialName("start") @Serializable(with = LocalTimeSerializer::class) val start: LocalTime,
    @SerialName("end") @Serializable(with = LocalTimeSerializer::class) val end: LocalTime,
) {
    init {
        require(start < end) { "Plage horaire vide ou à cheval sur minuit : $start → $end" }
    }
}

/**
 * Rafraîchissement d'un widget : manuel ([auto] faux, défaut) ou automatique toutes les [every] dans les [windows]
 * (au plus 2, ex. aller et retour), les jours [days] seulement (ex. sans les jours de télétravail).
 */
@Serializable
data class RefreshPlan(
    @SerialName("auto") val auto: Boolean = false,
    @SerialName("windows") val windows: List<TimeWindow> = listOf(MORNING),
    @SerialName("days") val days: Set<@Serializable(with = DayOfWeekSerializer::class) DayOfWeek> = WEEKDAYS,
    @SerialName("every_s") @Serializable(with = DurationSecondsSerializer::class) val every: Duration = Duration.ofMinutes(10),
) {
    companion object {
        const val MAX_WINDOWS = 2
        val MORNING = TimeWindow(LocalTime.of(7, 0), LocalTime.of(9, 0))
        val EVENING = TimeWindow(LocalTime.of(17, 0), LocalTime.of(19, 30))
        val WEEKDAYS: Set<DayOfWeek> = DayOfWeek.entries.take(5).toSet()
        val FREQUENCIES: List<Duration> = listOf(5L, 10L, 15L).map { Duration.ofMinutes(it) }
    }
}

/** Heure stockée en « HH:mm » (lisible dans le fichier). */
object LocalTimeSerializer : KSerializer<LocalTime> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("fr.enorart.planb.core.LocalTimeHhMm", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: LocalTime) =
        encoder.encodeString("%02d:%02d".format(value.hour, value.minute))

    override fun deserialize(decoder: Decoder): LocalTime = LocalTime.parse(decoder.decodeString())
}

/** Jour stocké par son nom anglais (« MONDAY »). */
object DayOfWeekSerializer : KSerializer<DayOfWeek> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("fr.enorart.planb.core.DayOfWeek", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: DayOfWeek) = encoder.encodeString(value.name)

    override fun deserialize(decoder: Decoder): DayOfWeek = DayOfWeek.valueOf(decoder.decodeString())
}
