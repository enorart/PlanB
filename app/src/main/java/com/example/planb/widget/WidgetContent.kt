package com.example.planb.widget

import com.example.core.engine.Advice
import com.example.core.engine.TripStatus
import com.example.core.model.InstantIsoSerializer
import com.example.core.model.Journey
import com.example.core.source.PassagesSnapshot
import com.example.planb.home.missedText
import com.example.planb.home.shownBreakdown
import com.example.planb.home.shownDuration
import com.example.planb.home.stopErrorMessages
import com.example.planb.tracking.departureText
import com.example.planb.tracking.notificationText
import com.example.planb.tracking.notificationTitle
import com.example.planb.tracking.upcomingRide
import com.example.planb.ui.count
import com.example.planb.ui.pretty
import com.example.planb.ui.text
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant

// ---------------------------------------------------------------------------------------------
// Contenu d'un widget : données prêtes à afficher, calculées par WidgetRefresher et enregistrées avec le widget
// (le système peut redessiner le widget à tout moment, même application fermée). Fonctions pures, testées.
// Les heures restent des Instant : « dans 7 min » et « données anciennes » se décident à l'affichage.
// ---------------------------------------------------------------------------------------------

@Serializable
sealed interface WidgetContent {

    /** Rien à calculer : pas de clé, aucun trajet, pas encore de données. Un appui ouvre l'application. */
    @Serializable
    @SerialName("message")
    data class Message(val title: String, val text: String) : WidgetContent

    /** Quand partir, et par quelle option. */
    @Serializable
    @SerialName("departure")
    data class Departure(
        val journeyId: String,
        /** « Aller », « Retour ». */
        val journeyLabel: String,
        /** Meilleure option ; null si aucune option n'est possible (voir [problem]). */
        val best: BestOption?,
        /** Autres options possibles, de la meilleure à la moins bonne (au plus 3). */
        val others: List<OtherOption>,
        /** Pourquoi aucune option n'est possible. */
        val problem: String?,
        /** Erreur réseau ou PRIM (dernier affichage gardé). */
        val error: String?,
        @Serializable(with = InstantIsoSerializer::class) val fetchedAt: Instant,
    ) : WidgetContent

    /** Trajet suivi (« Suivre ce trajet ») : affiché par tous les widgets pendant le suivi. */
    @Serializable
    @SerialName("tracking")
    data class Tracking(
        val optionName: String,
        /** « Arrivée 18:45 · +3 min ». */
        val title: String,
        /** Où en est-on (ou le problème du suivi). */
        val phase: String,
        /** Prochain train : « RER D 18:13 voie 2 ». */
        val next: String?,
    ) : WidgetContent
}

@Serializable
data class BestOption(
    val name: String,
    @Serializable(with = InstantIsoSerializer::class) val leaveAt: Instant,
    @Serializable(with = InstantIsoSerializer::class) val arrival: Instant,
    /** « 53 min ». */
    val duration: String,
    /** « marche 12 min · transport 35 min · attente 6 min ». */
    val breakdown: String,
    /** « direct », « 1 correspondance ». */
    val changes: String,
    /** « Plan B : Suivant à 08:46 (+10 min) » (premier train). */
    val planB: String?,
    /** Une perturbation actuelle touche cette option. */
    val alert: Boolean,
    /** Départ estimé (métro hors temps réel) : « au plus tard ». */
    val estimated: Boolean,
)

@Serializable
data class OtherOption(
    val name: String,
    @Serializable(with = InstantIsoSerializer::class) val leaveAt: Instant,
    @Serializable(with = InstantIsoSerializer::class) val arrival: Instant,
)

/** Conseil de [advice] pour [journey], avec les données [passages] qui l'ont produit. */
internal fun departureContent(journey: Journey, advice: Advice, passages: PassagesSnapshot, now: Instant): WidgetContent.Departure {
    val recommendation = advice.recommendation
    val best = recommendation?.let { rec ->
        val itinerary = rec.itinerary
        val breakdown = itinerary.shownBreakdown()
        BestOption(
            name = rec.plan.option.name,
            leaveAt = itinerary.leaveAt,
            arrival = itinerary.arrival,
            duration = itinerary.shownDuration.pretty(),
            breakdown = listOfNotNull(
                "marche ${breakdown.walk.pretty()}".takeIf { !breakdown.walk.isZero },
                "transport ${breakdown.ride.pretty()}",
                "attente ${(breakdown.wait + breakdown.transfer).pretty()}".takeIf { !(breakdown.wait + breakdown.transfer).isZero },
            ).joinToString(" · "),
            changes = if (itinerary.changeCount == 0) "direct" else count(itinerary.changeCount, "correspondance"),
            planB = itinerary.rideLegs.firstOrNull()?.missedText(),
            alert = advice.alerts.byOption[rec.plan.option.id].orEmpty().isNotEmpty(),
            estimated = itinerary.isEstimated,
        )
    }
    val others = advice.plans
        .filter { it !== recommendation?.plan }
        .mapNotNull { plan -> plan.itineraries.firstOrNull { it.leaveAt >= now }?.let { OtherOption(plan.option.name, it.leaveAt, it.arrival) } }
        .take(MAX_OTHERS)
    return WidgetContent.Departure(
        journeyId = journey.id,
        journeyLabel = journey.name,
        best = best,
        others = others,
        problem = if (best == null) advice.plans.firstOrNull()?.problems?.firstOrNull()?.text() else null,
        error = stopErrorMessages(journey, passages.errors).firstOrNull(),
        fetchedAt = passages.fetchedAt,
    )
}

/** Trajet suivi, avec les textes de la notification du suivi. */
internal fun trackingContent(status: TripStatus, now: Instant) = WidgetContent.Tracking(
    optionName = status.trip.option.name,
    title = status.notificationTitle(),
    phase = status.notificationText(now),
    next = status.upcomingRide()?.departureText(),
)

internal fun noKeyContent() = WidgetContent.Message("Plan B", "Ouvre Plan B pour saisir ta clé PRIM.")

internal fun noJourneyContent(label: String) = WidgetContent.Message(label, "Aucun trajet paramétré : ouvre Plan B pour le créer.")

internal fun emptyContent() = WidgetContent.Message("Plan B", "Appuie sur ↻ pour afficher le prochain départ.")

/** Au-delà, les heures affichées sont grisées et l'heure des données rappelée. */
internal val STALE_AFTER: java.time.Duration = java.time.Duration.ofMinutes(15)

internal fun WidgetContent.Departure.isStale(now: Instant): Boolean = java.time.Duration.between(fetchedAt, now) > STALE_AFTER

private const val MAX_OTHERS = 3

/** Enregistrement du contenu avec le widget. Illisible (ancienne version de l'app) : contenu vide. */
internal object WidgetContentCodec {
    private val json = Json { ignoreUnknownKeys = true; classDiscriminator = "type" }

    fun encode(content: WidgetContent): String = json.encodeToString(WidgetContent.serializer(), content)

    fun decode(text: String): WidgetContent? = try {
        json.decodeFromString(WidgetContent.serializer(), text)
    } catch (e: Exception) {
        null
    }
}
