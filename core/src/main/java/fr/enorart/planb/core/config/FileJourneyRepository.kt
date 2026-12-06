package fr.enorart.planb.core.config

import fr.enorart.planb.core.model.Journey
import fr.enorart.planb.core.source.JourneyRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Clock

/**
 * Déplacements stockés dans un fichier JSON (format : [JourneyConfigCodec]).
 *
 * - Premier lancement (fichier absent) : les trajets par défaut [defaults] sont enregistrés puis renvoyés.
 * - Écriture atomique : fichier temporaire puis renommage (une coupure ne corrompt pas le fichier).
 * - Fichier illisible : jamais écrasé en silence. Il est mis de côté (`<nom>.corrupt-<horodatage>`)
 *   et les trajets par défaut sont chargés.
 */
class FileJourneyRepository(
    private val file: File,
    private val clock: Clock = Clock.systemUTC(),
    private val defaults: () -> List<Journey>,
) : JourneyRepository {

    private val mutex = Mutex()

    override suspend fun load(): List<Journey> = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (!file.exists()) return@withContext defaults().also { write(it) }
            try {
                JourneyConfigCodec.decode(file.readText(Charsets.UTF_8))
            } catch (e: JourneyConfigException) {
                setAside()
                defaults().also { write(it) }
            }
        }
    }

    override suspend fun save(journeys: List<Journey>) = mutex.withLock {
        withContext(Dispatchers.IO) { write(journeys) }
    }

    private fun write(journeys: List<Journey>) {
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writeText(JourneyConfigCodec.encode(journeys), Charsets.UTF_8)
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    private fun setAside() {
        val target = File(file.path + ".corrupt-" + clock.millis())
        Files.move(file.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }
}
