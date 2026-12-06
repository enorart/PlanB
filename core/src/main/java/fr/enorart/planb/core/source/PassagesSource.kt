package fr.enorart.planb.core.source

import fr.enorart.planb.core.model.Visit

/** Fournit les prochains passages à un arrêt (implémentée par :prim). */
interface PassagesSource {
    /** Prochains passages à [stopRef], toutes lignes confondues. Lève une exception en cas d'échec. */
    suspend fun nextVisits(stopRef: String): List<Visit>
}
