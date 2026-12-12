package fr.enorart.planb.widget

import fr.enorart.planb.core.config.JourneyRole
import fr.enorart.planb.core.config.WidgetConfig
import fr.enorart.planb.core.config.WidgetJourney
import fr.enorart.planb.core.engine.AlertFilter
import fr.enorart.planb.core.engine.DepartureAdvisor
import fr.enorart.planb.core.engine.OptionSelector
import fr.enorart.planb.core.engine.RoutePlanner
import fr.enorart.planb.core.engine.SelectionCriterion
import fr.enorart.planb.core.engine.TripTracker
import fr.enorart.planb.core.engine.WidgetSchedule
import fr.enorart.planb.core.model.Journey
import fr.enorart.planb.core.model.RouteOption
import fr.enorart.planb.core.model.Segment
import fr.enorart.planb.core.model.Visit
import fr.enorart.planb.core.source.DisruptionsSnapshot
import fr.enorart.planb.core.source.LatestData
import fr.enorart.planb.core.source.PassagesSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class WidgetLogicTest {

    private fun t(hhmm: String): Instant = Instant.parse("2026-11-09T$hhmm:00Z")   // Paris = UTC + 1

    private fun ride(line: String, from: String, to: String, margin: Long = 0) = Segment.Ride(
        line, line, from, to, from, to, typicalRide = Duration.ofMinutes(20), transferMargin = Duration.ofMinutes(margin),
    )

    private val aller = Journey(
        "aller", "Aller",
        listOf(
            RouteOption("direct", "L1", listOf(Segment.Walk(Duration.ofMinutes(5), "Maison → A"), ride("L1", "A", "C"))),
            RouteOption("change", "L2 + L3", listOf(ride("L2", "A", "B"), ride("L3", "B", "C", margin = 3))),
        ),
    )
    private val retour = Journey("retour", "Retour", listOf(RouteOption("back", "L1", listOf(ride("L1", "C", "A")))))
    private val journeys = listOf(aller, retour)

    private fun visit(stop: String, line: String, ref: String, dep: String?, arr: String?) =
        Visit(stop, line, ref, null, dep?.let(::t), dep?.let(::t), arr?.let(::t), arr?.let(::t), false)

    /** L1 : 07:10 et 07:40 de A, arrivée C 07:30 / 08:00 ; L2 07:05 → B 07:15, L3 07:20 → C 07:35. */
    private val snapshot = PassagesSnapshot(
        visitsByStop = mapOf(
            "A" to listOf(visit("A", "L1", "a1", "07:10", null), visit("A", "L1", "a2", "07:40", null), visit("A", "L2", "b1", "07:05", null)),
            "B" to listOf(visit("B", "L2", "b1", null, "07:15"), visit("B", "L3", "c1", "07:20", null)),
            "C" to listOf(visit("C", "L1", "a1", null, "07:30"), visit("C", "L1", "a2", null, "08:00"), visit("C", "L3", "c1", null, "07:35")),
        ),
        errors = emptyMap(),
        fetchedAt = t("07:00"),
    )
    private val traffic = DisruptionsSnapshot(mapOf("L1" to emptyList(), "L2" to emptyList(), "L3" to emptyList()), emptyMap(), t("07:00"))

    private val planner = RoutePlanner()
    private val logic = WidgetLogic(
        DepartureAdvisor(planner, OptionSelector(SelectionCriterion.SHORTEST_DURATION), AlertFilter()),
        WidgetSchedule(),
    )

    private val allerWidget = WidgetConfig(1, journey = WidgetJourney.OUTBOUND)
    private val retourWidget = WidgetConfig(2, journey = WidgetJourney.RETURN)

    @Test
    fun `a interroger - gares et lignes dedoublonnees entre widgets, rien si les donnees sont recentes`() {
        val latest = LatestData()
        val request = logic.fetchNeeded(listOf(allerWidget, retourWidget), journeys, latest, t("07:00"), Duration.ofSeconds(60))!!
        assertEquals(setOf("A", "B", "C"), request.stopRefs)
        assertEquals(setOf("L1", "L2", "L3"), request.lineRefs)
        latest.update(snapshot, traffic)
        assertNull(logic.fetchNeeded(listOf(allerWidget, retourWidget), journeys, latest, t("07:00").plusSeconds(30), Duration.ofSeconds(60)))
        // Anti-rebond du ↻ (10 s) : réutilisé jusqu'à 10 s, nouvel appel au-delà.
        val debounce = LatestData.MANUAL_REFRESH_MIN_INTERVAL
        assertNull(logic.fetchNeeded(listOf(allerWidget), journeys, latest, t("07:00").plusSeconds(10), debounce))
        assertTrue(logic.fetchNeeded(listOf(allerWidget), journeys, latest, t("07:00").plusSeconds(11), debounce) != null)
    }

    @Test
    fun `a interroger - donnees recentes mais en echec, nouvel appel`() {
        val latest = LatestData()
        val failed = PassagesSnapshot(emptyMap(), mapOf("A" to "Pas de connexion", "B" to "Pas de connexion", "C" to "Pas de connexion"), t("07:00"))
        latest.update(failed, traffic)
        assertTrue(logic.fetchNeeded(listOf(allerWidget), journeys, latest, t("07:00").plusSeconds(2), LatestData.MANUAL_REFRESH_MIN_INTERVAL) != null)
    }

    @Test
    fun `contenu - meilleure option, duree, detail, plan B, autres options`() {
        val latest = LatestData().apply { update(snapshot, traffic) }
        val rendered = logic.render(listOf(allerWidget), journeys, hasKey = true, tracking = null, latest = latest, now = t("06:58"))
        val content = rendered.contents[1] as WidgetContent.Departure
        assertEquals("Aller", content.journeyLabel)
        val best = content.best!!
        assertEquals("L1", best.name)                       // 25 min (marche 5 + 20) contre 30 min
        assertEquals(t("07:05"), best.leaveAt)
        assertEquals(t("07:30"), best.arrival)
        assertEquals("25 min", best.duration)
        assertEquals("marche 5 min · transport 20 min", best.breakdown)
        assertEquals("direct", best.changes)
        assertEquals("Plan B : Suivant à 08:40 (+30 min)", best.planB)
        assertFalse(best.alert)
        assertEquals(listOf("L2 + L3"), content.others.map { it.name })
        // Logos des lignes à la place des noms (options au nom automatique).
        assertEquals(listOf(WidgetLine("L1", "L1")), best.lines)
        assertEquals(listOf(WidgetLine("L2", "L2"), WidgetLine("L3", "L3")), content.others.single().lines)
        assertEquals(t("07:00"), content.fetchedAt)
        assertEquals(setOf(aller), rendered.advices.keys)   // conseil gardé pour le rattrapage
    }

    @Test
    fun `contenu - sans cle, sans trajet, sans donnees (affichage precedent garde)`() {
        val latest = LatestData()
        assertEquals(noKeyContent(), logic.render(listOf(allerWidget), journeys, false, null, latest, t("07:00")).contents[1])
        val noRetour = logic.render(listOf(retourWidget), listOf(aller), true, null, latest, t("07:00")).contents[2]
        assertEquals(noJourneyContent(JourneyRole.RETURN.label), noRetour)
        assertTrue(logic.render(listOf(allerWidget), journeys, true, null, latest, t("07:00")).contents.containsValue(null))
    }

    @Test
    fun `contenu - aucune option possible, raison affichee`() {
        val empty = PassagesSnapshot(mapOf("A" to emptyList(), "B" to emptyList(), "C" to emptyList()), emptyMap(), t("07:00"))
        val latest = LatestData().apply { update(empty, traffic) }
        val content = logic.render(listOf(retourWidget), journeys, true, null, latest, t("07:00")).contents[2] as WidgetContent.Departure
        assertNull(content.best)
        assertTrue(content.problem!!.startsWith("Aucun départ L1 à C vers A"))
    }

    @Test
    fun `pendant un suivi - tous les widgets montrent le trajet suivi`() {
        val tracker = TripTracker(planner)
        val itinerary = planner.plan(aller.options[0], snapshot.visitsByStop, t("06:58"), maxItineraries = 1).itineraries.single()
        val status = tracker.track(tracker.start("aller", aller.options[0], itinerary, t("06:58")), snapshot.visitsByStop, t("07:15"))
        val rendered = logic.render(listOf(allerWidget, retourWidget), journeys, true, status, LatestData(), t("07:15"))
        val content = rendered.contents[2] as WidgetContent.Tracking
        assertEquals("L1", content.optionName)
        assertEquals("Arrivée 08:30 · à l'heure", content.title)
        assertEquals(content, rendered.contents[1])
        assertTrue(rendered.advices.isEmpty())
    }

    @Test
    fun `suivi - a bord, arrivee en evidence, a l'heure, descente dans l'action`() {
        val tracker = TripTracker(planner)
        val itinerary = planner.plan(aller.options[0], snapshot.visitsByStop, t("06:58"), maxItineraries = 1).itineraries.single()
        val status = tracker.track(tracker.start("aller", aller.options[0], itinerary, t("06:58")), snapshot.visitsByStop, t("07:15"))
        val content = trackingContent(status, t("07:15"))
        assertNull(content.leaveAt)                         // déjà parti : plus de compte à rebours
        assertEquals(t("07:30"), content.arrival)
        assertEquals("à l'heure", content.delay)
        assertFalse(content.late)
        assertEquals("Descends à C", content.action)
        assertNull(content.alight)                          // l'action le dit déjà
        assertNull(content.then)
        assertNull(content.train)                           // plus de train à prendre, donc pas de Plan B
        assertNull(content.planB)
    }

    @Test
    fun `suivi - avant de partir, quand partir, ou descendre, la suite et le plan B`() {
        val tracker = TripTracker(planner)
        val change = aller.options[1]                       // L2 07:05 → B 07:15, L3 07:20 → C 07:35
        val itinerary = planner.plan(change, snapshot.visitsByStop, t("06:58"), maxItineraries = 1).itineraries.single()
        val status = tracker.track(tracker.start("aller", change, itinerary, t("06:58")), snapshot.visitsByStop, t("07:00"))
        val content = trackingContent(status, t("07:00"))
        assertEquals(t("07:05"), content.leaveAt)
        assertEquals(t("07:35"), content.arrival)
        assertEquals(listOf(WidgetLine("L2", "L2"), WidgetLine("L3", "L3")), content.lines)
        // Le train à prendre avec son heure, et son Plan B juste dessous ; puis où descendre et la suite (sans Plan B).
        assertEquals(WidgetTrain(WidgetLine("L2", "L2"), t("07:05"), "A"), content.train)
        assertFalse(content.trainIsNext)
        assertEquals("Aucun autre départ connu", content.planB)   // un seul L2 dans les données
        assertEquals("Descends à B · 08:15", content.alight)
        assertEquals("Ensuite : L3 08:20", content.then)

        // À bord du L2 : la correspondance devient le train affiché (« Ensuite »), avec son Plan B.
        val onBoard = trackingContent(tracker.track(status.trip, snapshot.visitsByStop, t("07:10")), t("07:10"))
        assertEquals("Descends à B", onBoard.action)
        assertEquals(WidgetTrain(WidgetLine("L3", "L3"), t("07:20"), "B"), onBoard.train)
        assertTrue(onBoard.trainIsNext)
        assertNull(onBoard.then)
    }

    @Test
    fun `contenu enregistre - relu a l'identique, donnees anciennes au-dela de 15 min`() {
        val latest = LatestData().apply { update(snapshot, traffic) }
        val content = logic.render(listOf(allerWidget), journeys, true, null, latest, t("06:58")).contents[1] as WidgetContent.Departure
        assertEquals(content, WidgetContentCodec.decode(WidgetContentCodec.encode(content)))
        assertNull(WidgetContentCodec.decode("{pas du json"))
        assertFalse(content.isStale(t("07:15")))
        assertTrue(content.isStale(t("07:16")))
    }

    @Test
    fun `option renommee - nom affiche, pas de logos`() {
        assertEquals(emptyList<WidgetLine>(), RouteOption("x", "Par Épinay", listOf(ride("L1", "A", "C"))).widgetLines())
        assertEquals(listOf(WidgetLine("L1", "L1")), RouteOption("x", "L1", listOf(ride("L1", "A", "C"))).widgetLines())
    }
}
