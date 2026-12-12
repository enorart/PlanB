package fr.enorart.planb.core.config

import fr.enorart.planb.core.model.LineVisuals
import fr.enorart.planb.core.source.LineVisualsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Format du fichier des visuels de lignes : `{ "version": 1, "visuals": { … } }`. Un fichier illisible ou d'une autre
 * version donne un cache vide : les logos sont simplement retéléchargés (1 appel), pas de migration.
 */
object LineVisualsCodec {

    const val CURRENT_VERSION = 1

    private val json = Json {
        encodeDefaults = false
        ignoreUnknownKeys = true
    }

    fun encode(visuals: LineVisuals): String = json.encodeToString(
        JsonObject.serializer(),
        buildJsonObject {
            put("version", CURRENT_VERSION)
            put("visuals", json.encodeToJsonElement(LineVisuals.serializer(), visuals))
        },
    )

    fun decode(text: String): LineVisuals = try {
        val document = json.parseToJsonElement(text).jsonObject
        if (document["version"]?.jsonPrimitive?.int != CURRENT_VERSION) LineVisuals()
        else json.decodeFromJsonElement(LineVisuals.serializer(), document.getValue("visuals"))
    } catch (e: Exception) {
        LineVisuals()
    }
}

/** Visuels des lignes dans un fichier JSON privé ([LineVisualsCodec]), écriture atomique. Exclu des sauvegardes. */
class FileLineVisualsRepository(private val file: File) : LineVisualsRepository {

    private val mutex = Mutex()

    override suspend fun load(): LineVisuals = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (!file.exists()) LineVisuals() else LineVisualsCodec.decode(file.readText(Charsets.UTF_8))
        }
    }

    override suspend fun save(visuals: LineVisuals) {
        mutex.withLock {
            withContext(Dispatchers.IO) {
                file.parentFile?.mkdirs()
                val tmp = File(file.path + ".tmp")
                tmp.writeText(LineVisualsCodec.encode(visuals), Charsets.UTF_8)
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            }
        }
    }
}
