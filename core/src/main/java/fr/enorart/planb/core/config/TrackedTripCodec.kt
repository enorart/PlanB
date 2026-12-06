package fr.enorart.planb.core.config

import fr.enorart.planb.core.model.TrackedTrip
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Format du fichier du trajet suivi : `{ "version": 2, "trip": { … } }` (et de l'historique du rattrapage).
 * Version 2 (21/11/2026) : état du train en un seul champ `choice` (`RideChoice`).
 * Fichier temporaire par nature (un trajet dure au plus quelques heures) : un fichier illisible ou d'une version
 * inconnue est simplement ignoré (pas de migration), le suivi est alors perdu.
 */
object TrackedTripCodec {

    const val CURRENT_VERSION = 2

    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
        classDiscriminator = "type"
    }

    fun encode(trip: TrackedTrip): String = json.encodeToString(
        JsonObject.serializer(),
        buildJsonObject {
            put("version", CURRENT_VERSION)
            put("trip", json.encodeToJsonElement(TrackedTrip.serializer(), trip))
        },
    )

    /** Null si le texte est illisible ou d'une autre version. */
    fun decode(text: String): TrackedTrip? = try {
        val document = json.parseToJsonElement(text).jsonObject
        if (document["version"]?.jsonPrimitive?.int != CURRENT_VERSION) null
        else json.decodeFromJsonElement(TrackedTrip.serializer(), document.getValue("trip"))
    } catch (e: Exception) {
        null
    }

    private val listSerializer = ListSerializer(TrackedTrip.serializer())

    /** Historique des départs récents (rattrapage) : `{ "version": 1, "trips": [ … ] }`. */
    fun encodeList(trips: List<TrackedTrip>): String = json.encodeToString(
        JsonObject.serializer(),
        buildJsonObject {
            put("version", CURRENT_VERSION)
            put("trips", json.encodeToJsonElement(listSerializer, trips))
        },
    )

    /** Liste vide si le texte est illisible ou d'une autre version. */
    fun decodeList(text: String): List<TrackedTrip> = try {
        val document = json.parseToJsonElement(text).jsonObject
        if (document["version"]?.jsonPrimitive?.int != CURRENT_VERSION) emptyList()
        else json.decodeFromJsonElement(listSerializer, document.getValue("trips"))
    } catch (e: Exception) {
        emptyList()
    }
}
