package fr.enorart.planb.core.config

import fr.enorart.planb.core.model.TrackedTrip
import fr.enorart.planb.core.source.TrackedTripRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Fichier JSON ([TrackedTripCodec]), écriture atomique comme [FileJourneyRepository]. Illisible = aucun suivi. */
class FileTrackedTripRepository(private val file: File) : TrackedTripRepository {

    private val mutex = Mutex()

    override suspend fun load(): TrackedTrip? = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (!file.exists()) null else TrackedTripCodec.decode(file.readText(Charsets.UTF_8))
        }
    }

    override suspend fun save(trip: TrackedTrip?) = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (trip == null) {
                file.delete()
                return@withContext
            }
            file.parentFile?.mkdirs()
            val tmp = File(file.path + ".tmp")
            tmp.writeText(TrackedTripCodec.encode(trip), Charsets.UTF_8)
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        }
    }
}
