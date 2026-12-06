package fr.enorart.planb.core.model

import java.time.Instant

/**
 * Perturbation publiée par IDFM (info trafic, travaux), telle que reçue pour une ligne.
 * Les zones sont des identifiants Navitia (`stop_area:IDFM:N`, zones de correspondance), à comparer avec
 * [Segment.Ride.via].
 */
data class Disruption(
    val id: String,
    /** Titre court, ex. « Ligne H : Trafic ralenti ». */
    val title: String,
    /** Texte complet, sans HTML (null si seul le titre existe). */
    val message: String?,
    val effect: DisruptionEffect,
    /** Travaux programmés (cause « travaux »), par opposition à un incident. */
    val isWorks: Boolean,
    /** Panne d'ascenseur ou d'escalier mécanique : jamais affichée (choix produit). */
    val accessibilityOnly: Boolean,
    /** Plages d'application, triées par début. */
    val periods: List<Period>,
    val impacts: List<Impact>,
    val updatedAt: Instant?,
) {
    data class Period(val begin: Instant, val end: Instant)

    /** Ce que la perturbation touche. */
    sealed interface Impact {
        /** Toute la ligne, sans précision de section. */
        data class WholeLine(val lineRef: String) : Impact

        /** Section d'une ligne, entre deux zones (sens non significatif). */
        data class Section(val lineRef: String, val fromZone: String, val toZone: String) : Impact

        /** Un arrêt : zone Navitia et / ou zone d'arrêt stop-monitoring (`STIF:StopArea:SP:N:`). */
        data class Stop(val zone: String?, val stopRef: String?) : Impact
    }
}

/** Effet de la perturbation, du plus grave au moins grave (l'ordre sert au tri). */
enum class DisruptionEffect {
    NO_SERVICE,
    REDUCED_SERVICE,
    DELAYS,
    DETOUR,
    OTHER,
}
