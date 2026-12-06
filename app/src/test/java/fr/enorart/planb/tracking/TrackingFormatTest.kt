package fr.enorart.planb.tracking

import fr.enorart.planb.core.engine.RoutePlanner
import fr.enorart.planb.core.engine.TripStatus
import fr.enorart.planb.core.engine.TripTracker
import fr.enorart.planb.core.model.ChangeReason
import fr.enorart.planb.core.model.RouteOption
import fr.enorart.planb.core.model.Segment
import fr.enorart.planb.core.model.TripChange
import fr.enorart.planb.core.model.Visit
import fr.enorart.planb.home.StepKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

/** Heures en UTC dans les données, affichées à Paris (UTC+1 en novembre). */
class TrackingFormatTest {

    private fun t(hhmm: String): Instant = Instant.parse("2026-11-09T$hhmm:00Z")

    private val A = "A"; private val B = "B"; private val C = "C"
    private val option = RouteOption("o", "L1 + L2", listOf(
        Segment.Walk(Duration.ofMinutes(10), "Maison → A"),
        Segment.Ride("L1", "L1", A, B, "A", "B", typicalRide = Duration.ofMinutes(30)),
        Segment.Ride("L2", "L2", B, C, "B", "C", typicalRide = Duration.ofMinutes(5), transferMargin = Duration.ofMinutes(5)),
    ))

    private fun dep(stop: String, line: String, ref: String, time: String, platform: String? = null) =
        Visit(stop, line, ref, null, t(time), t(time), null, null, false, platform = platform)

    private fun arr(stop: String, line: String, ref: String, time: String) =
        Visit(stop, line, ref, null, null, null, t(time), t(time), false)

    private val visits = mapOf(
        A to listOf(dep(A, "L1", "t1", "08:00", platform = "2")),
        B to listOf(arr(B, "L1", "t1", "08:30"), dep(B, "L2", "d2", "08:36"), dep(B, "L2", "d3", "08:46")),
        C to listOf(arr(C, "L2", "d2", "08:41"), arr(C, "L2", "d3", "08:51")),
    )

    private val planner = RoutePlanner()
    private val tracker = TripTracker(planner)
    private val trip = tracker.start(
        "aller", option, planner.plan(option, visits, t("07:45"), maxItineraries = 1).itineraries.single(), t("07:45"),
    )

    private fun status(now: String, data: Map<String, List<Visit>> = visits): TripStatus = tracker.track(trip, data, t(now))

    @Test
    fun `retard - a l'heure, en retard, en avance (minutes d'horloge)`() {
        assertEquals("à l'heure", delayText(t("08:41"), Instant.parse("2026-11-09T08:41:50Z")))
        assertEquals("+3 min", delayText(t("08:41"), t("08:44")))
        assertEquals("2 min d'avance", delayText(t("08:41"), t("08:39")))
    }

    @Test
    fun `phase - une phrase par etape du trajet`() {
        assertEquals("Pars à 08:50 (dans 4 min)", status("07:46").phaseText(t("07:46")))
        assertEquals("Marche · Maison → A · L1 09:00 voie 2", status("07:55").phaseText(t("07:55")))
        assertEquals("Dans le L1 → B, arrivée 09:30", status("08:10").phaseText(t("08:10")))
        assertEquals("Correspondance à B · L2 09:36", status("08:32").phaseText(t("08:32")))
        assertEquals("L2 09:36, dans 1 min", status("08:35").phaseText(t("08:35")))
        assertEquals("Trajet terminé", status("08:42").phaseText(t("08:42")))
    }

    @Test
    fun `j'ai rate ce train - prochain train a prendre, jamais une fois a bord`() {
        assertEquals(1, status("07:46").upcomingRideIndex())
        assertEquals(1, status("07:55").upcomingRideIndex())
        assertNull(status("08:10").upcomingRideIndex())
        assertEquals(2, status("08:32").upcomingRideIndex())
        assertNull(status("08:38").upcomingRideIndex())
    }

    @Test
    fun `en-tete - ce qu'il faut faire maintenant, selon la phase`() {
        assertEquals(Headline("Pars dans 4 min", "à 08:50"), status("07:46").headline(t("07:46")))
        assertEquals(Headline("Prends le L1 de 09:00", "à A · voie 2 · dans 5 min"), status("07:55").headline(t("07:55")))
        assertEquals(Headline("Descends à B", "à 09:30 · puis L2 09:36"), status("08:10").headline(t("08:10")))
        assertEquals(Headline("Prends le L2 de 09:36", "à B · dans 4 min"), status("08:32").headline(t("08:32")))
        assertEquals(Headline("Prends le L2 de 09:36", "à B · dans 1 min"), status("08:35").headline(t("08:35")))
        assertEquals(Headline("Descends à C", "à 09:41"), status("08:38").headline(t("08:38")))
        assertEquals(Headline("Tu es arrivé", "à 09:41"), status("08:42").headline(t("08:42")))
    }

    @Test
    fun `j'ai rate - prochain train et train parti depuis moins de 2 min, jamais avant d'etre parti`() {
        fun missed(now: String) = status(now).missableRides(t(now))
        assertEquals(emptyList<Pair<Int, String>>(), missed("07:46"))            // pas encore parti
        assertEquals(listOf(1 to "J'ai raté le L1 de 09:00"), missed("07:55"))   // en route vers le L1
        assertEquals(listOf(1 to "J'ai raté le L1 de 09:00"), missed("08:01"))   // L1 parti il y a 1 min
        assertEquals(emptyList<Pair<Int, String>>(), missed("08:02"))            // 2 min : on est à bord
        assertEquals(listOf(2 to "J'ai raté le L2 de 09:36"), missed("08:32"))   // correspondance
        assertEquals(listOf(2 to "J'ai raté le L2 de 09:36"), missed("08:37"))   // L2 parti il y a 1 min
        assertEquals(emptyList<Pair<Int, String>>(), missed("08:38"))            // 2 min : à bord du L2
    }

    @Test
    fun `j'ai rate - deux boutons quand un train vient de partir et qu'une correspondance arrive`() {
        // L1 08:00 → B 08:01, marge 5 min, L2 08:10 : à 08:01:30, le L1 est parti il y a 1 min 30 et le L2 est le suivant.
        val short = mapOf(
            A to listOf(dep(A, "L1", "t1", "08:00")),
            B to listOf(arr(B, "L1", "t1", "08:01"), dep(B, "L2", "d2", "08:10")),
            C to listOf(arr(C, "L2", "d2", "08:15")),
        )
        val shortTrip = tracker.start("aller", option, planner.plan(option, short, t("07:45"), maxItineraries = 1).itineraries.single(), t("07:45"))
        val now = Instant.parse("2026-11-09T08:01:30Z")
        assertEquals(
            listOf(1 to "J'ai raté le L1 de 09:00", 2 to "J'ai raté le L2 de 09:10"),
            tracker.track(shortTrip, short, now).missableRides(now),
        )
    }

    @Test
    fun `j'ai rate - jamais pour une correspondance ou l'on reste dans le train`() {
        // L1 A → B puis L1 B → C : le train t1 continue jusqu'à C, on reste à bord en B (arrêt 08:30 → 08:31).
        val stay = RouteOption("s", "L1 + L1", listOf(
            Segment.Ride("L1", "L1", A, B, "A", "B", typicalRide = Duration.ofMinutes(30)),
            Segment.Ride("L1", "L1", B, C, "B", "C", typicalRide = Duration.ofMinutes(5), transferMargin = Duration.ofMinutes(3)),
        ))
        val data = mapOf(
            A to listOf(dep(A, "L1", "t1", "08:00")),
            B to listOf(Visit(B, "L1", "t1", null, t("08:31"), t("08:31"), t("08:30"), t("08:30"), false)),
            C to listOf(arr(C, "L1", "t1", "08:36")),
        )
        val stayTrip = tracker.start("aller", stay, planner.plan(stay, data, t("07:50"), maxItineraries = 1).itineraries.single(), t("07:50"))
        assertTrue(stayTrip.rides[1].staysOnBoard)
        val inStation = Instant.parse("2026-11-09T08:30:30Z")
        val s = tracker.track(stayTrip, data, inStation)
        assertEquals("Reste dans le train", s.headline(inStation).title)
        assertEquals("Reste dans le train à B", s.phaseText(inStation))
        assertEquals(emptyList<Pair<Int, String>>(), s.missableRides(inStation))
        // Juste après le « départ » de B (même train) : toujours rien à rater.
        assertEquals(emptyList<Pair<Int, String>>(), tracker.track(stayTrip, data, t("08:33")).missableRides(t("08:33")))
    }

    @Test
    fun `mis a jour - a l'instant, puis en minutes`() {
        assertEquals("Mis à jour à l'instant", updatedText(t("08:00"), Instant.parse("2026-11-09T08:00:59Z")))
        assertEquals("Mis à jour il y a 3 min", updatedText(t("08:00"), Instant.parse("2026-11-09T08:03:10Z")))
    }

    @Test
    fun `chronologie - etape en cours, etapes passees, heure prevue si elle a change`() {
        val late = visits + (B to listOf(arr(B, "L1", "t1", "08:33"), dep(B, "L2", "d2", "08:36"), dep(B, "L2", "d3", "08:46")))
        val steps = status("08:10", late).trackedTimeline(t("08:10"))
        assertEquals(listOf(StepState.PAST, StepState.CURRENT), steps.take(2).map { it.state })
        val rides = steps.filter { it.step.kind == StepKind.RIDE }
        assertNull(rides[0].plannedTime)
        // d2 (08:36) raté, d3 (08:46) pris : l'heure prévue est rappelée.
        assertEquals(t("08:36"), rides[1].plannedTime)
        assertEquals(StepState.UPCOMING, steps.last().state)
    }

    @Test
    fun `changement - texte de l'ecran et de l'alerte`() {
        val change = TripChange(t("08:07"), 2, "RER D", ChangeReason.CANCELLED, t("08:13"), t("08:21"))
        assertEquals("09:07 · RER D de 09:13 supprimé → 09:21", change.text())
        assertEquals("RER D de 09:13 supprimé : prends celui de 09:21", change.alertText())
        val none = change.copy(reason = ChangeReason.MISSED_CONNECTION, newDeparture = null)
        assertEquals("Correspondance ratée pour le RER D de 09:13 : aucun autre train trouvé", none.alertText())
    }

    @Test
    fun `rattrapage - bouton et ligne de la liste`() {
        assertEquals("Départ de 08:50", trip.catchUpLabel())
        assertEquals("Départ 08:50 · L1 09:00 → arrivée 09:41", trip.catchUpLine())
    }

    @Test
    fun `notification - arrivee et retard en titre, probleme prioritaire`() {
        assertEquals("Arrivée 09:41 · à l'heure", status("08:10").notificationTitle())
        val broken = status("08:10", visits + (B to listOf(arr(B, "L1", "t1", "09:10"))))
        assertEquals("Aucun départ L2 à B vers C après 10:15.", broken.notificationText(t("08:10")))
    }

    @Test
    fun `train d'avant - propose pendant la correspondance et a bord, jusqu'a son arrivee`() {
        // d1 (08:33 → 08:38) et d0 (08:31 → 08:37) dans la marge : t1 arrive à B à 08:30, prêt à 08:35 → d2.
        val withEarlier = visits + (B to visits.getValue(B) + dep(B, "L2", "d1", "08:33", platform = "4") + dep(B, "L2", "d0", "08:31")) +
            (C to visits.getValue(C) + arr(C, "L2", "d1", "08:38") + arr(C, "L2", "d0", "08:37"))
        val onL1 = tracker.track(trip, withEarlier, t("08:10"))
        assertNull(onL1.earlierChoice(t("08:10")))   // dans le premier train : rien
        val transfer = tracker.track(onL1.trip, withEarlier, t("08:32"))
        val choice = transfer.earlierChoice(t("08:32"))!!
        assertEquals(2, choice.segmentIndex)
        assertEquals("J'ai pris le L2 de 09:33", choice.buttonLabel())   // le plus proche du train prévu
        assertEquals("L2 09:33 → arrivée 09:38 · voie 4", choice.trains.first().line("L2"))
        assertEquals(2, choice.trains.size)
        // À bord de d2 (08:36), d0 arrivé à 08:37 : seul d1 reste proposé ; plus rien après son arrivée.
        val onBoard = tracker.track(transfer.trip, visits, t("08:37"))
        assertEquals(listOf("d1"), onBoard.earlierChoice(t("08:37"))!!.trains.map { it.journeyRef })
        assertNull(tracker.track(transfer.trip, visits, t("08:39")).earlierChoice(t("08:39")))
        // Déjà indiqué : plus de bouton.
        val taken = tracker.markTakenEarlier(transfer.trip, 2, "d1", t("08:34"))
        assertNull(tracker.track(taken, withEarlier, t("08:34")).earlierChoice(t("08:34")))
    }

    @Test
    fun `train d'avant - textes des changements`() {
        val taken = TripChange(t("08:34"), 2, "RER C", ChangeReason.TAKEN_EARLIER, t("08:24"), t("08:19"))
        assertEquals("09:34 · RER C de 09:24 remplacé par le train d'avant → 09:19", taken.text())
        val next = TripChange(t("08:34"), 3, "M14", ChangeReason.EARLIER_CONNECTION, t("08:45"), t("08:41"))
        assertEquals("09:34 · M14 de 09:45 avancé → 09:41", next.text())
        assertEquals("Correspondance plus tôt pour le M14 de 09:45 : prends celui de 09:41", next.alertText())
    }

    @Test
    fun `plan B - jamais sous un train deja parti`() {
        fun rides(now: String) = status(now).trackedTimeline(t(now)).filter { it.step.kind == StepKind.RIDE }.map { it.step.detail!! }
        val before = rides("07:46")
        assertTrue(before[0].endsWith("Aucun autre départ connu"))   // t1 seul connu : vrai avant le départ
        assertTrue(before[1].endsWith("Plan B : Suivant à 09:46 (+10 min)"))
        val onBoard = rides("08:10")
        assertFalse(onBoard[0].contains("Aucun autre") || onBoard[0].contains("Plan B"))   // t1 parti
        assertTrue(onBoard[1].contains("Plan B"))
    }
}
