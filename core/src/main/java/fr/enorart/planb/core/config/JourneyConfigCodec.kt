package fr.enorart.planb.core.config

import fr.enorart.planb.core.model.Journey
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Erreur de lecture du fichier de configuration (illisible, ou format plus récent que l'app). */
class JourneyConfigException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Format du fichier de configuration des trajets :
 * ```
 * { "version": 1, "journeys": [ { "id": …, "name": …, "options": [ { …, "segments": [ {"type": "walk", …} ] } ] } ] }
 * ```
 * Fonction pure (texte ↔ objets), testable sans fichier.
 *
 * Faire évoluer le format :
 * - ajouter un champ AVEC valeur par défaut : rien à faire (les anciens fichiers se lisent tels quels) ;
 * - tout autre changement : incrémenter [CURRENT_VERSION] et ajouter dans [migrations] la fonction
 *   qui transforme un fichier de la version précédente, puis ajouter un fichier de référence dans les tests.
 */
object JourneyConfigCodec {

    const val CURRENT_VERSION = 1

    /**
     * Migrations JSON → JSON : la clé N transforme un document de la version N en version N + 1.
     * Exemple futur : 1 to { doc -> /* ajouter "network": "idfm" à chaque trajet */ doc }.
     */
    private val migrations: Map<Int, (JsonObject) -> JsonObject> = emptyMap()

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true      // fichier explicite : toutes les valeurs sont écrites
        ignoreUnknownKeys = true   // un champ ajouté par une version future ne bloque pas la lecture
        classDiscriminator = "type"
    }

    private val journeysSerializer = ListSerializer(Journey.serializer())

    fun encode(journeys: List<Journey>): String {
        val document = buildJsonObject {
            put("version", CURRENT_VERSION)
            put("journeys", json.encodeToJsonElement(journeysSerializer, journeys))
        }
        return json.encodeToString(JsonObject.serializer(), document)
    }

    fun decode(text: String): List<Journey> {
        val document = try {
            json.parseToJsonElement(text).jsonObject
        } catch (e: Exception) {
            throw JourneyConfigException("Fichier de trajets illisible : ${e.message}", e)
        }
        val version = document["version"]?.jsonPrimitive?.int
            ?: throw JourneyConfigException("Fichier de trajets sans numéro de version")
        if (version > CURRENT_VERSION) {
            throw JourneyConfigException(
                "Fichier de trajets en version $version, plus récente que l'application (version $CURRENT_VERSION)",
            )
        }
        var migrated = document
        for (v in version until CURRENT_VERSION) {
            val migration = migrations[v] ?: throw JourneyConfigException("Migration manquante : version $v → ${v + 1}")
            migrated = migration(migrated)
        }
        val journeys = migrated["journeys"] ?: throw JourneyConfigException("Fichier de trajets sans « journeys »")
        return try {
            json.decodeFromJsonElement(journeysSerializer, journeys)
        } catch (e: Exception) {
            throw JourneyConfigException("Trajets invalides : ${e.message}", e)
        }
    }
}
