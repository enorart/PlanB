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
    companion object {
        /**
         * Anti-rebond des rafraîchissements manuels (« Rafraîchir » de l'accueil, geste du suivi, ↻ du widget) : des
         * données de cet âge ou moins sont réutilisées, sans appel (simple recalcul). Seul endroit où régler ce délai.
         * Seulement pour des données reçues avec succès : après un échec, un nouvel appel part aussitôt.
         */
        val MANUAL_REFRESH_MIN_INTERVAL: Duration = Duration.ofSeconds(10)

        /** Les données reçues à [fetchedAt] sont-elles assez récentes pour ignorer un rafraîchissement manuel ? */
        fun isTooRecentToRefresh(fetchedAt: Instant, now: Instant): Boolean =
            Duration.between(fetchedAt, now) <= MANUAL_REFRESH_MIN_INTERVAL
    }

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
