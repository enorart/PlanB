package fr.enorart.planb.widget

import fr.enorart.planb.core.engine.Advice
import fr.enorart.planb.core.engine.TripStatus
import fr.enorart.planb.core.model.InstantIsoSerializer
import fr.enorart.planb.core.model.Journey
import fr.enorart.planb.core.model.Leg
import fr.enorart.planb.core.engine.TripPhase
import fr.enorart.planb.tracking.headline
import fr.enorart.planb.tracking.arrivalDelayText
import fr.enorart.planb.ui.hhmm
import fr.enorart.planb.core.model.RouteOption
import fr.enorart.planb.core.model.Segment
import fr.enorart.planb.core.config.autoName
import fr.enorart.planb.core.source.PassagesSnapshot
import fr.enorart.planb.home.missedText
import fr.enorart.planb.home.shownBreakdown
import fr.enorart.planb.home.shownDuration
import fr.enorart.planb.home.stopErrorMessages
import fr.enorart.planb.tracking.departureText
import fr.enorart.planb.tracking.notificationText
import fr.enorart.planb.tracking.notificationTitle
import fr.enorart.planb.tracking.upcomingRide
import fr.enorart.planb.ui.count
import fr.enorart.planb.ui.pretty
import fr.enorart.planb.ui.text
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
        /** Logos à la place du nom (vide : nom affiché). */
        val lines: List<WidgetLine> = emptyList(),
        /** « Arrivée 18:45 · +3 min ». */
        val title: String,
        /** Où en est-on (ou le problème du suivi). */
        val phase: String,
        /** Prochain train : « RER D 18:13 voie 2 ». */
        val next: String?,
        /** Heure à laquelle partir, tant qu'on n'est pas parti (compte à rebours) ; null ensuite. */
        @Serializable(with = InstantIsoSerializer::class) val leaveAt: Instant? = null,
        /** Arrivée à jour. */
        @Serializable(with = InstantIsoSerializer::class) val arrival: Instant? = null,
        /** « à l'heure », « +3 min », « 2 min d'avance ». */
        val delay: String = "",
        /** En retard (orange) plutôt qu'à l'heure ou en avance (vert). */
        val late: Boolean = false,
        /** Ce qu'il faut faire maintenant : « Prends le H de 18:02 », « Descends à Gare du Nord ». */
        val action: String = "",
        /** Sa précision : « à Taverny · voie 2 · dans 4 min ». */
        val actionDetail: String? = null,
        /** Où descendre du prochain train (null à bord : l'action le dit déjà) : « Descends à Gare du Nord · 18:31 ». */
        val alight: String? = null,
        /** Étape suivante, sans Plan B : « Ensuite : RER E 18:36 voie 44 » (null à bord : voir [train]). */
        val then: String? = null,
        /** Plan B de [train], affiché juste en dessous : « Plan B : Suivant à 18:46 (+10 min) ». */
        val planB: String? = null,
        /** Le train à prendre (à bord : la correspondance, [trainIsNext]), avec son heure ; son Plan B dessous. */
        val train: WidgetTrain? = null,
        /** [train] est la correspondance après le train où l'on est (« Ensuite »). */
        val trainIsNext: Boolean = false,
        /** Problème du suivi (train supprimé, plus de train…), affiché en évidence. */
        val problem: String? = null,
    ) : WidgetContent
}

/** Un train à prendre : logo de sa ligne, heure de départ, gare et voie (« Saint-Denis · voie 2 »). */
@Serializable
data class WidgetTrain(
    val line: WidgetLine,
    @Serializable(with = InstantIsoSerializer::class) val departure: Instant,
    val where: String?,
    /** Départ estimé (métro au-delà du temps réel) : « au plus tard ». */
    val estimated: Boolean = false,
)

/** Une ligne d'une option, pour afficher son logo (identifiant PRIM, nom en repli). */
@Serializable
data class WidgetLine(val ref: String, val label: String)

/**
 * Lignes d'une option pour le widget : ses trains dans l'ordre. Vide si l'utilisatrice a renommé l'option : son nom
 * est alors affiché (une seule ligne de texte dans le widget).
 */
internal fun RouteOption.widgetLines(): List<WidgetLine> =
    if (name != autoName()) emptyList()
    else segments.filterIsInstance<Segment.Ride>().map { WidgetLine(it.lineRef, it.lineLabel) }

@Serializable
data class BestOption(
    val name: String,
    /** Logos à la place du nom (vide : nom affiché). */
    val lines: List<WidgetLine> = emptyList(),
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
    /** Logos à la place du nom (vide : nom affiché). */
    val lines: List<WidgetLine> = emptyList(),
)


/** Conseil de [advice] pour [journey], avec les données [passages] qui l'ont produit. */
internal fun departureContent(journey: Journey, advice: Advice, passages: PassagesSnapshot, now: Instant): WidgetContent.Departure {
    val recommendation = advice.recommendation
    val best = recommendation?.let { rec ->
        val itinerary = rec.itinerary
        val breakdown = itinerary.shownBreakdown()
        BestOption(
            name = rec.plan.option.name,
            lines = rec.plan.option.widgetLines(),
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
        .mapNotNull { plan -> plan.itineraries.firstOrNull { it.leaveAt >= now }?.let { OtherOption(plan.option.name, it.leaveAt, it.arrival, plan.option.widgetLines()) } }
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

/**
 * Trajet suivi, avec les textes de l'écran « Trajet en cours » : quand partir et quand on arrive (avec le retard) en
 * évidence, puis l'action du moment, l'arrêt où descendre, l'étape suivante et le Plan B du prochain train.
 */
internal fun trackingContent(status: TripStatus, now: Instant): WidgetContent.Tracking {
    val legs = status.itinerary.legs
    val currentRide = status.currentLegIndex?.let { legs[it] as? Leg.RideLeg }
    val onBoard = status.phase == TripPhase.ON_BOARD
    // Train concerné : celui où l'on est, sinon le prochain à prendre.
    val ride = (if (onBoard) currentRide else null) ?: status.upcomingRide()
    val rideIndex = ride?.let { legs.indexOf(it) } ?: -1
    // Train d'après (correspondance), sans compter un train où l'on reste à bord.
    val following = legs.drop(rideIndex + 1).filterIsInstance<Leg.RideLeg>().firstOrNull()
    val headline = status.headline(now)
    val delay = status.arrivalDelayText
    // Train affiché avec son heure, et son Plan B juste dessous : à bord, la correspondance ; sinon le prochain à prendre
    // (sauf si l'on y reste à bord : rien à prendre).
    val shown = (if (onBoard) following else ride)?.takeIf { !it.staysOnBoard }
    val arrived = status.phase == TripPhase.ARRIVED
    return WidgetContent.Tracking(
        optionName = status.trip.option.name,
        lines = status.trip.option.widgetLines(),
        title = status.notificationTitle(),
        phase = status.notificationText(now),
        next = status.upcomingRide()?.departureText(),
        leaveAt = status.itinerary.leaveAt.takeIf { status.phase == TripPhase.NOT_LEFT },
        arrival = status.itinerary.arrival,
        delay = delay,
        late = delay.startsWith("+"),
        action = headline.title,
        actionDetail = headline.detail,
        alight = ride?.takeIf { !onBoard && !arrived }
            ?.let { "Descends à ${it.segment.alightLabel} · ${it.arrival.hhmm()}" },
        then = when {
            arrived || ride == null || onBoard -> null
            following != null -> "Ensuite : ${following.departureText()}"
            else -> "Ensuite : arrivée à ${status.itinerary.arrival.hhmm()}"
        },
        planB = shown?.missedText(),
        train = shown?.takeIf { !arrived }?.let {
            WidgetTrain(
                WidgetLine(it.segment.lineRef, it.segment.lineLabel),
                it.departure,
                listOfNotNull(it.segment.boardLabel, it.platform?.let { p -> "voie $p" }).joinToString(" · "),
                it.departureEstimated,
            )
        },
        trainIsNext = onBoard && shown != null,
        problem = status.problem?.text(),
    )
}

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
