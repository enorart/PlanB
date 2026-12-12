package fr.enorart.planb.core.config

import fr.enorart.planb.core.model.TrackedTrip
import fr.enorart.planb.core.source.RecentDeparturesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Historique du rattrapage dans un fichier JSON ([TrackedTripCodec.encodeList]), écriture atomique.
 * Survit à l'arrêt de l'application entre le moment où l'on consulte l'accueil et celui où l'on veut suivre.
 * Fichier illisible = historique vide.
 */
class FileRecentDeparturesRepository(private val file: File) : RecentDeparturesRepository {

    private val mutex = Mutex()

    override suspend fun load(): List<TrackedTrip> = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (!file.exists()) emptyList() else TrackedTripCodec.decodeList(file.readText(Charsets.UTF_8))
        }
    }

    override suspend fun save(trips: List<TrackedTrip>) {
        mutex.withLock {
            withContext(Dispatchers.IO) {
                file.parentFile?.mkdirs()
                val tmp = File(file.path + ".tmp")
                tmp.writeText(TrackedTripCodec.encodeList(trips), Charsets.UTF_8)
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            }
        }
    }
}
