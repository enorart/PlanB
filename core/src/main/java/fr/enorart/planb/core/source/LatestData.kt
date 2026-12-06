package fr.enorart.planb.core.source

import fr.enorart.planb.core.model.Journey
import java.time.Duration
import java.time.Instant

/**
 * Dernières données temps réel reçues, partagées par toute l'application (accueil, widget, démarrage d'un suivi) :
 * des données récentes servent à tous sans nouvel appel (ex. ouvrir l'app juste après un rafraîchissement du widget).
 * Une seule version est gardée : la plus récente.
 */
class LatestData {
    @Volatile
    var passages: PassagesSnapshot? = null
        private set

    @Volatile
    var disruptions: DisruptionsSnapshot? = null
        private set

    /** Enregistre les données d'un rafraîchissement ; une info trafic null garde la précédente. */
    @Synchronized
    fun update(passages: PassagesSnapshot, disruptions: DisruptionsSnapshot?) {
        if (this.passages?.fetchedAt?.isAfter(passages.fetchedAt) != true) this.passages = passages
        if (disruptions != null && this.disruptions?.fetchedAt?.isAfter(disruptions.fetchedAt) != true) {
            this.disruptions = disruptions
        }
    }

    /** Prochains passages utilisables pour [journey] sans appel : toutes ses gares, moins de [maxAge]. */
    fun passagesFor(journey: Journey, now: Instant, maxAge: Duration): PassagesSnapshot? =
        passages?.takeIf { it.canServe(journey, now, maxAge) }

    /** Info trafic utilisable pour [journey] sans appel : toutes ses lignes, moins de [maxAge]. */
    fun disruptionsFor(journey: Journey, now: Instant, maxAge: Duration): DisruptionsSnapshot? =
        disruptions?.takeIf { it.covers(journey) && Duration.between(it.fetchedAt, now) <= maxAge }

    /** Données de moins de [maxAge], quelle que soit leur couverture (le suivi vérifie ses propres gares). */
    fun fresh(now: Instant, maxAge: Duration): Pair<PassagesSnapshot, DisruptionsSnapshot?>? {
        val p = passages?.takeIf { Duration.between(it.fetchedAt, now) <= maxAge } ?: return null
        return p to disruptions?.takeIf { Duration.between(it.fetchedAt, now) <= maxAge }
    }
}
