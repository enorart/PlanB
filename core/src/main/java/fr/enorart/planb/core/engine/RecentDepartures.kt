package fr.enorart.planb.core.engine

import fr.enorart.planb.core.model.OptionPlan
import fr.enorart.planb.core.model.TrackedTrip
import java.time.Duration
import java.time.Instant

/**
 * Rattrapage (« Déjà en route ? ») : historique des itinéraires conseillés par l'accueil, pour suivre un trajet
 * commencé sans avoir appuyé sur « Suivre ce trajet ». Un train parti n'est plus listé à sa gare de montée : le trajet
 * ne peut pas être retrouvé dans les données temps réel, seulement dans ce que l'app avait calculé avant le départ.
 *
 * Chaque entrée est un [TrackedTrip] prêt à suivre (créé par [TripTracker.start]). Fonctions pures.
 */
class RecentDepartures(
    private val tracker: TripTracker,
    /** Un départ reste proposé pendant cette durée. */
    private val window: Duration = Duration.ofMinutes(90),
    /** Les entrées plus anciennes sont supprimées de l'historique. */
    private val keep: Duration = Duration.ofHours(2),
) {
    /**
     * Ajoute le prochain itinéraire de chaque option de [plans]. Un même départ (même option, même premier train)
     * remplace l'ancienne version : la plus récente porte les dernières heures connues avant le départ.
     */
    fun record(history: List<TrackedTrip>, journeyId: String, plans: List<OptionPlan>, now: Instant): List<TrackedTrip> {
        val fresh = plans.mapNotNull { plan ->
            plan.itineraries.firstOrNull()?.let { tracker.start(journeyId, plan.option, it, now) }
        }
        val freshKeys = fresh.map { it.key }.toSet()
        val freshOptions = fresh.map { it.journeyId to it.option.id }.toSet()
        return (history.filter { it.key !in freshKeys && !it.isSupersededEstimate(freshOptions) } + fresh)
            .filter { Duration.between(it.leaveAt, now) <= keep }
            .sortedBy { it.leaveAt }
    }

    /** Fusionne deux historiques ; pour un même départ, celui de [newer] l'emporte. */
    fun merge(older: List<TrackedTrip>, newer: List<TrackedTrip>): List<TrackedTrip> {
        val newerKeys = newer.map { it.key }.toSet()
        return (older.filter { it.key !in newerKeys } + newer).sortedBy { it.leaveAt }
    }

    /**
     * Départs récents de l'option [optionId] : partis dans la fenêtre [window], trajet pas encore terminé, du plus
     * récent au plus ancien.
     */
    fun candidates(history: List<TrackedTrip>, journeyId: String, optionId: String, now: Instant): List<TrackedTrip> =
        history
            .filter { it.journeyId == journeyId && it.option.id == optionId }
            .filter { it.leaveAt <= now && Duration.between(it.leaveAt, now) <= window }
            .filter { now < it.plannedArrival + tracker.finishedAfter }
            .sortedByDescending { it.leaveAt }

    /** Départs récents de chaque option du déplacement [journeyId] (options sans départ récent absentes). */
    fun candidatesByOption(history: List<TrackedTrip>, journeyId: String, now: Instant): Map<String, List<TrackedTrip>> =
        history.filter { it.journeyId == journeyId }.map { it.option.id }.distinct()
            .associateWith { candidates(history, journeyId, it, now) }
            .filterValues { it.isNotEmpty() }

    /**
     * Premier train estimé par fréquence (métro hors temps réel) : pas d'identifiant de train, et le moteur conseille
     * alors de partir aussitôt (heure différente à chaque calcul). Une seule prévision de ce type est gardée par
     * option, la plus récente (sinon un « départ » par rafraîchissement).
     */
    private fun TrackedTrip.isSupersededEstimate(freshOptions: Set<Pair<String, String>>): Boolean =
        rides.firstOrNull()?.journeyRef == null && (journeyId to option.id) in freshOptions

    /** Même départ : même déplacement, même option, même premier train (ou même heure de départ sans train connu). */
    private val TrackedTrip.key: String
        get() = "$journeyId|${option.id}|${rides.firstOrNull()?.journeyRef ?: leaveAt}"
}
