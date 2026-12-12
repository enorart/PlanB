package fr.enorart.planb.core.config

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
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
 * Format du fichier des widgets : `{ "version": 1, "widgets": [ … ] }`. Un fichier illisible ou d'une autre version
 * donne une liste vide : les widgets reprennent leurs réglages par défaut (rien de grave, pas de migration).
 */
object WidgetConfigCodec {

    const val CURRENT_VERSION = 1

    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    private val listSerializer = ListSerializer(WidgetConfig.serializer())

    fun encode(configs: List<WidgetConfig>): String = json.encodeToString(
        JsonObject.serializer(),
        buildJsonObject {
            put("version", CURRENT_VERSION)
            put("widgets", json.encodeToJsonElement(listSerializer, configs))
        },
    )

    fun decode(text: String): List<WidgetConfig> = try {
        val document = json.parseToJsonElement(text).jsonObject
        if (document["version"]?.jsonPrimitive?.int != CURRENT_VERSION) emptyList()
        else json.decodeFromJsonElement(listSerializer, document.getValue("widgets"))
    } catch (e: Exception) {
        emptyList()
    }
}

/** Réglages des widgets posés, dans un fichier JSON ([WidgetConfigCodec]), écriture atomique. */
class FileWidgetConfigRepository(private val file: File) {

    private val mutex = Mutex()

    suspend fun load(): List<WidgetConfig> = mutex.withLock { read() }

    /** Réglages de [widgetId], ou les réglages par défaut s'il n'en a pas (configuration facultative). */
    suspend fun get(widgetId: Int): WidgetConfig = load().firstOrNull { it.widgetId == widgetId } ?: WidgetConfig(widgetId)

    /** Enregistre (ou remplace) les réglages d'un widget. */
    suspend fun save(config: WidgetConfig) = update { list -> list.filter { it.widgetId != config.widgetId } + config }

    /** Ne garde que les widgets encore posés ([widgetIds]). */
    suspend fun retain(widgetIds: Set<Int>) = update { list -> list.filter { it.widgetId in widgetIds } }

    /** Restauration d'une sauvegarde : Android donne de nouveaux identifiants aux widgets. */
    suspend fun remap(oldIds: IntArray, newIds: IntArray) = update { list ->
        val mapping = oldIds.zip(newIds).toMap()
        list.map { c -> mapping[c.widgetId]?.let { c.copy(widgetId = it) } ?: c }
    }

    private suspend fun update(change: (List<WidgetConfig>) -> List<WidgetConfig>) = mutex.withLock {
        val updated = change(read())
        withContext(Dispatchers.IO) {
            file.parentFile?.mkdirs()
            val tmp = File(file.path + ".tmp")
            tmp.writeText(WidgetConfigCodec.encode(updated), Charsets.UTF_8)
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        }
    }

    private suspend fun read(): List<WidgetConfig> = withContext(Dispatchers.IO) {
        if (!file.exists()) emptyList() else WidgetConfigCodec.decode(file.readText(Charsets.UTF_8))
    }
}
