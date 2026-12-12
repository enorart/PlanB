package fr.enorart.planb.core.source

import fr.enorart.planb.core.model.TrackedTrip

/** Stockage du trajet suivi (un seul à la fois), pour qu'il survive à l'arrêt de l'application. */
interface TrackedTripRepository {
    suspend fun load(): TrackedTrip?

    /** Enregistre [trip], ou efface le suivi si null. */
    suspend fun save(trip: TrackedTrip?)
}
