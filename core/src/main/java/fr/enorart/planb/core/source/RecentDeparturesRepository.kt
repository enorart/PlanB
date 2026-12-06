package fr.enorart.planb.core.source

import fr.enorart.planb.core.model.TrackedTrip

/** Historique des départs conseillés récemment (rattrapage « Déjà en route ? »). */
interface RecentDeparturesRepository {
    suspend fun load(): List<TrackedTrip>
    suspend fun save(trips: List<TrackedTrip>)
}
