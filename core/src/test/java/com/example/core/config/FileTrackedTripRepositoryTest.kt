package com.example.core.config

import com.example.core.model.ChangeReason
import com.example.core.model.RouteOption
import com.example.core.model.Segment
import com.example.core.model.TrackedRide
import com.example.core.model.TrackedTrip
import com.example.core.model.TripChange
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Duration
import java.time.Instant

class FileTrackedTripRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun t(hhmm: String) = Instant.parse("2026-11-15T$hhmm:00Z")

    private val trip = TrackedTrip(
        journeyId = "aller",
        option = RouteOption("o", "H + RER D", listOf(
            Segment.Walk(Duration.ofMinutes(10), "Domicile → Taverny"),
            Segment.Ride("STIF:Line::C01737:", "H", "B", "C", "Taverny", "Gare du Nord", Duration.ofMinutes(31)),
        )),
        startedAt = t("16:20"),
        leaveAt = t("16:21"),
        plannedArrival = t("17:03"),
        rides = listOf(
            TrackedRide(1, "ref", t("16:31"), t("17:03"), t("16:32"), t("17:04"), platform = "2",
                notBefore = t("16:30"), pendingChange = ChangeReason.MISSED_BY_USER),
        ),
        changes = listOf(TripChange(t("16:25"), 1, "H", ChangeReason.CANCELLED, t("16:01"), null)),
    )

    @Test
    fun `aller-retour - le suivi relu est identique`() = runBlocking {
        val file = File(tmp.root, "tracked_trip.json")
        FileTrackedTripRepository(file).save(trip)
        assertEquals(trip, FileTrackedTripRepository(file).load())
    }

    @Test
    fun `aucun suivi - fichier absent, null efface le fichier`() = runBlocking {
        val file = File(tmp.root, "tracked_trip.json")
        val repo = FileTrackedTripRepository(file)
        assertNull(repo.load())
        repo.save(trip)
        repo.save(null)
        assertFalse(file.exists())
        assertNull(repo.load())
    }

    @Test
    fun `fichier illisible ou d'une autre version - aucun suivi`() = runBlocking {
        val file = File(tmp.root, "tracked_trip.json")
        file.writeText("{pas du json")
        assertNull(FileTrackedTripRepository(file).load())
        file.writeText(TrackedTripCodec.encode(trip).replace("\"version\":1", "\"version\":99"))
        assertNull(FileTrackedTripRepository(file).load())
    }
}
