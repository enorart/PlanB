package com.example.planb.tracking

import com.example.core.engine.RoutePlanner
import com.example.core.engine.TripStatus
import com.example.core.engine.TripTracker
import com.example.core.model.ChangeReason
import com.example.core.model.RouteOption
import com.example.core.model.Segment
import com.example.core.model.TripChange
import com.example.core.model.Visit
import com.example.planb.home.StepKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
        assertEquals("Aucun L2 à B vers C après 10:15.", broken.notificationText(t("08:10")))
    }
}
