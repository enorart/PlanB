package fr.enorart.planb.core.config

import fr.enorart.planb.core.model.ChangeReason
import fr.enorart.planb.core.model.EarlierTrain
import fr.enorart.planb.core.model.RideChoice
import fr.enorart.planb.core.model.RouteOption
import fr.enorart.planb.core.model.Segment
import fr.enorart.planb.core.model.TrackedRide
import fr.enorart.planb.core.model.TrackedTrip
import fr.enorart.planb.core.model.TripChange
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
            TrackedRide(1, RideChoice.ToChoose(ChangeReason.MISSED_BY_USER, notBefore = t("16:30")),
                t("16:31"), t("17:03"), t("16:32"), t("17:04"), platform = "2"),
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
        file.writeText(TrackedTripCodec.encode(trip).replace("\"version\":2", "\"version\":99"))
        assertNull(FileTrackedTripRepository(file).load())
    }

    @Test
    fun `chaque etat du train - relu a l'identique`() = runBlocking {
        val file = File(tmp.root, "tracked_trip.json")
        val choices = listOf(
            RideChoice.Train("ref", takenByUser = true),
            RideChoice.Estimated,
            RideChoice.Advance("ref"),
            RideChoice.ToChoose(null),
            RideChoice.ToChoose(ChangeReason.MISSED_BY_USER, notBefore = t("16:30")),
        )
        for (choice in choices) {
            val saved = trip.copy(rides = trip.rides.map {
                it.copy(choice = choice, earlier = listOf(EarlierTrain("e", t("16:29"), t("17:01"), platform = "1")),
                    nextDeparture = t("16:45"), missedDeparture = t("16:33"))
            })
            FileTrackedTripRepository(file).save(saved)
            assertEquals(saved, FileTrackedTripRepository(file).load())
        }
    }

    @Test
    fun `suivi de la version 1 - ignore, pas de migration`() = runBlocking {
        val file = File(tmp.root, "tracked_trip.json")
        file.writeText(TrackedTripCodec.encode(trip).replace("\"version\":2", "\"version\":1"))
        assertNull(FileTrackedTripRepository(file).load())
    }
}
