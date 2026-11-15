package com.example.core.config

import com.example.core.model.TrackedTrip
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Format du fichier du trajet suivi : `{ "version": 1, "trip": { … } }`.
 * Fichier temporaire par nature (un trajet dure au plus quelques heures) : un fichier illisible ou d'une version
 * inconnue est simplement ignoré (pas de migration), le suivi est alors perdu.
 */
object TrackedTripCodec {

    const val CURRENT_VERSION = 1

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
}
