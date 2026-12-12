package fr.enorart.planb.core.source

import fr.enorart.planb.core.model.Journey

/**
 * Stockage des déplacements configurés par l'utilisateur.
 * Implémentation actuelle : fichier JSON versionné (config/FileJourneyRepository). Remplaçable
 * (Room, synchronisation…) sans toucher au reste de l'application.
 */
interface JourneyRepository {
    suspend fun load(): List<Journey>
    suspend fun save(journeys: List<Journey>)
}
