package fr.enorart.planb.core.engine

import fr.enorart.planb.core.config.FileRecentDeparturesRepository
import fr.enorart.planb.core.model.RouteOption
import fr.enorart.planb.core.model.Segment
import fr.enorart.planb.core.model.Visit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Duration
import java.time.Instant

class RecentDeparturesTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val planner = RoutePlanner()
    private val recent = RecentDepartures(TripTracker(planner))

    private fun t(hhmm: String): Instant = Instant.parse("2026-11-09T$hhmm:00Z")

    private val A = "A"; private val B = "B"
    private val option = RouteOption("o", "L1", listOf(
        Segment.Walk(Duration.ofMinutes(10), "Maison → A"),
        Segment.Ride("L1", "L1", A, B, "A", "B", typicalRide = Duration.ofMinutes(30)),
    ))
    private val metro = RouteOption("m", "M", listOf(
        Segment.Ride("M", "M", A, B, "A", "B", typicalRide = Duration.ofMinutes(10), fallbackHeadway = Duration.ofMinutes(4),
            directionFilter = "B"),
    ))

    private fun dep(ref: String, time: String) = Visit(A, "L1", ref, null, t(time), t(time), null, null, false)
    private fun arr(ref: String, time: String) = Visit(B, "L1", ref, null, null, null, t(time), t(time), false)

    /** L1 toutes les 30 min : 08:00, 08:30, 09:00 (arrivée 30 min plus tard). */
    private val visits = mapOf(
        A to listOf(dep("t1", "08:00"), dep("t2", "08:30"), dep("t3", "09:00")),
        B to listOf(arr("t1", "08:30"), arr("t2", "09:00"), arr("t3", "09:30")),
    )

    private fun plan(o: RouteOption, now: Instant, data: Map<String, List<Visit>> = visits) =
        planner.plan(o, data, now, maxItineraries = 1)

    @Test
    fun `enregistrement - un depart par calcul, le meme train remplace sa version precedente`() {
        var history = recent.record(emptyList(), "aller", listOf(plan(option, t("07:40"))), t("07:40"))
        history = recent.record(history, "aller", listOf(plan(option, t("07:45"))), t("07:45"))
        assertEquals(1, history.size)
        assertEquals(t("07:45"), history.single().startedAt)
        // 07:55 : t1 n'est plus atteignable, le conseil passe à t2 ; t1 reste dans l'historique.
        history = recent.record(history, "aller", listOf(plan(option, t("07:55"))), t("07:55"))
        assertEquals(listOf("t1", "t2"), history.map { it.rides.single().journeyRef })
    }

    @Test
    fun `candidats - departs passes de la fenetre, du plus recent au plus ancien`() {
        var history = recent.record(emptyList(), "aller", listOf(plan(option, t("07:45"))), t("07:45"))
        history = recent.record(history, "aller", listOf(plan(option, t("07:55"))), t("07:55"))
        history = recent.record(history, "aller", listOf(plan(option, t("08:25"))), t("08:25"))
        // Départs conseillés : 07:50 (t1), 08:20 (t2), 08:50 (t3).
        assertEquals(listOf(t("07:50")), recent.candidates(history, "aller", "o", t("07:55")).map { it.leaveAt })
        assertEquals(listOf(t("08:20"), t("07:50")), recent.candidates(history, "aller", "o", t("08:25")).map { it.leaveAt })
        // Départ futur : pas encore « en route ».
        assertTrue(recent.candidates(history, "aller", "o", t("07:45")).isEmpty())
        // Autre déplacement ou autre option : rien.
        assertTrue(recent.candidates(history, "retour", "o", t("08:25")).isEmpty())
        assertTrue(recent.candidates(history, "aller", "autre", t("08:25")).isEmpty())
    }

    @Test
    fun `candidats - trajet termine ou depart trop ancien exclus`() {
        val history = recent.record(emptyList(), "aller", listOf(plan(option, t("07:45"))), t("07:45"))
        // Départ 07:50, arrivée 08:30 : proposé jusqu'à l'arrivée (fin du suivi).
        assertEquals(1, recent.candidates(history, "aller", "o", t("08:29")).size)
        assertTrue(recent.candidates(history, "aller", "o", t("08:30")).isEmpty())
        val long = RecentDepartures(TripTracker(planner, finishedAfter = Duration.ofHours(3)))
        assertEquals(1, long.candidates(history, "aller", "o", t("09:20")).size)
        assertTrue(long.candidates(history, "aller", "o", t("09:21")).isEmpty())
    }

    @Test
    fun `historique - purge des departs de plus de 2 h, option impossible ignoree`() {
        val history = recent.record(emptyList(), "aller", listOf(plan(option, t("07:45"))), t("07:45"))
        val impossible = plan(option, t("07:45"), data = emptyMap())
        assertEquals(1, recent.record(history, "aller", listOf(impossible), t("09:50")).size)
        assertTrue(recent.record(history, "aller", listOf(impossible), t("09:51")).isEmpty())
    }

    @Test
    fun `metro estime - une seule prevision par option, la plus recente`() {
        val metroData = mapOf(A to emptyList<Visit>(), B to emptyList())
        var history = recent.record(emptyList(), "aller", listOf(plan(metro, t("08:00"), metroData)), t("08:00"))
        history = recent.record(history, "aller", listOf(plan(metro, t("08:01"), metroData)), t("08:01"))
        history = recent.record(history, "aller", listOf(plan(metro, t("08:10"), metroData)), t("08:10"))
        assertEquals(listOf(t("08:10")), history.map { it.leaveAt })
        assertEquals(null, history.single().rides.single().journeyRef)
    }

    @Test
    fun `fusion - pour un meme depart, la version la plus recente l'emporte`() {
        val old = recent.record(emptyList(), "aller", listOf(plan(option, t("07:40"))), t("07:40"))
        val new = recent.record(emptyList(), "aller", listOf(plan(option, t("07:45"))), t("07:45"))
        assertEquals(listOf(t("07:45")), recent.merge(old, new).map { it.startedAt })
    }

    @Test
    fun `stockage - historique relu identique, fichier illisible = vide`() = runBlocking {
        val file = File(tmp.root, "recent_departures.json")
        val history = recent.record(emptyList(), "aller", listOf(plan(option, t("07:45"))), t("07:45"))
        FileRecentDeparturesRepository(file).save(history)
        assertEquals(history, FileRecentDeparturesRepository(file).load())
        file.writeText("pas du json")
        assertTrue(FileRecentDeparturesRepository(file).load().isEmpty())
    }
}
