package fr.enorart.planb.prim

import fr.enorart.planb.core.engine.AlertFilter
import fr.enorart.planb.core.engine.AlertKind
import fr.enorart.planb.core.engine.kind
import fr.enorart.planb.core.model.Disruption
import fr.enorart.planb.core.model.Disruption.Impact
import fr.enorart.planb.core.model.DisruptionEffect
import fr.enorart.planb.core.model.Journey
import fr.enorart.planb.core.model.LineStop
import fr.enorart.planb.core.model.RideCheck
import fr.enorart.planb.core.model.RouteOption
import fr.enorart.planb.core.source.DisruptionsSnapshot
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/**
 * Info trafic : vraies réponses `line_reports` du samedi 14/11/2026 à 16:14 (H, RER D, RER C, M14), réduites (parcours
 * des sections retirés, 2 pannes d'ascenseur gardées par ligne), et un `journeys` Taverny → Épinay avec `depth=2`.
 */
class NavitiaDisruptionTest {

    private val paris = ZoneId.of("Europe/Paris")
    private val now = Instant.parse("2026-11-14T15:14:00Z")   // 16:14 à Paris

    private fun disruptions(line: String): List<Disruption> = NavitiaDisruptionMapper.toDisruptions(
        NavitiaDisruptionMapper.parseLineReports(Fixtures.read("navitia/line_reports_${line}_2026-11-14T1614_reduit.json")), paris,
    )

    private val h = disruptions("ligne-H")

    private val taverny = LineStop("Taverny", "STIF:StopArea:SP:43206:", "stop_area:IDFM:66557")
    private val epinay = LineStop("Épinay - Villetaneuse", "STIF:StopArea:SP:43078:", "stop_area:IDFM:65227")

    /** H Taverny → Épinay, avec ses gares traversées (via Ermont - Eaubonne). */
    private val tavernyEpinay = (NavitiaJourneyMapper.toRideCheck(
        NavitiaJourneyMapper.parseJourneys(Fixtures.read("navitia/journeys_segment_taverny_epinay_H_depth2.json")),
        "STIF:Line::C01737:", taverny, epinay, paris,
    ) as RideCheck.Ok).ride

    @Test
    fun `ligne H - titres, effets, causes, plages triees, ascenseurs reperes`() {
        val slow = h.single { it.title == "Ligne H : Trafic ralenti" }
        assertEquals(DisruptionEffect.DELAYS, slow.effect)
        assertFalse(slow.isWorks)
        assertEquals(Instant.parse("2026-11-14T15:30:00Z"), slow.periods.single().end)   // 16:30 à Paris
        assertTrue(slow.message!!.startsWith("Le trafic est ralenti entre Paris Gare du Nord et Persan - Beaumont"))
        assertFalse(slow.message!!.contains("<"))   // HTML retiré
        assertTrue(slow.impacts.all { it is Impact.Section && it.lineRef == "STIF:Line::C01737:" })

        val works = h.single { it.title.contains("Epinay/Ermont") }
        assertTrue(works.isWorks)
        assertEquals(6, works.periods.size)
        assertEquals(works.periods.sortedBy { it.begin }, works.periods)
        assertTrue(Impact.Section("STIF:Line::C01737:", "stop_area:IDFM:65227", "stop_area:IDFM:65669") in works.impacts)

        assertEquals(2, h.count { it.accessibilityOnly })
    }

    @Test
    fun `M14 - arret non desservi donne par quai, converti en zone d'arret`() {
        val closed = disruptions("M14").single { !it.accessibilityOnly }
        assertEquals(DisruptionEffect.NO_SERVICE, closed.effect)
        assertTrue(closed.impacts.contains(Impact.Stop(zone = null, stopRef = "STIF:StopArea:SP:42587:")))   // Châtelet
    }

    @Test
    fun `types pour le regroupement - travaux, interruption, perturbation`() {
        // Travaux qui interrompent la ligne (cause « travaux », gravité « perturbée ») : Travaux.
        assertTrue(disruptions("RER-D").filter { !it.accessibilityOnly && it.isWorks }.all { it.kind == AlertKind.WORKS })
        // Arrêts fermés du métro 14 (« bloquante ») : Interruption.
        assertEquals(AlertKind.INTERRUPTION, disruptions("M14").single { !it.accessibilityOnly }.kind)
        // H trafic ralenti : Perturbation.
        assertEquals(AlertKind.DISRUPTION, h.single { it.title == "Ligne H : Trafic ralenti" }.kind)
    }

    @Test
    fun `texte complet qui reprend le titre - titre retire du texte`() {
        val invalides = disruptions("RER-C").single { it.title == "RER C : Fermeture accès Invalides le 14/11" }
        assertTrue(invalides.message!!.startsWith("Le samedi 14 novembre"))
    }

    @Test
    fun `trajet verifie avec depth 2 - gares traversees dans l'ordre`() {
        val zones = tavernyEpinay.via.map { it.zone }
        assertEquals("stop_area:IDFM:66557", zones.first())   // Taverny
        assertEquals("stop_area:IDFM:65227", zones.last())    // Épinay
        assertTrue("stop_area:IDFM:65669" in zones)           // Ermont - Eaubonne
        assertEquals("STIF:StopArea:SP:43206:", tavernyEpinay.via.first().stopRef)
    }

    @Test
    fun `reponse sans zones (depth 1) - parcours inconnu plutot que partiel`() {
        val ride = (NavitiaJourneyMapper.toRideCheck(
            NavitiaJourneyMapper.parseJourneys(Fixtures.read("navitia/journeys_segment_taverny_epinay_H.json")),
            "STIF:Line::C01737:", taverny, epinay, paris,
        ) as RideCheck.Ok).ride
        assertTrue(ride.via.isEmpty())
    }

    @Test
    fun `bout en bout - Taverny vers Epinay - travaux Epinay Ermont a venir, trafic ralenti via Montsoult masque`() {
        val journey = Journey("aller", "Aller", listOf(RouteOption("hh", "H + H", listOf(tavernyEpinay))))
        val alerts = AlertFilter().filter(journey, DisruptionsSnapshot(mapOf("STIF:Line::C01737:" to h), emptyMap(), now), now)

        assertEquals(listOf("LigneH:16-20/11 à partir de 23h35,trafic interrompu Epinay/Ermont"),
            alerts.upcomingWorks.map { it.disruption.title })
        assertEquals(listOf("hh"), alerts.upcomingWorks.single().optionIds)
        // Gare du Nord ↔ Persan via Montsoult et Sarcelles / Luzarches : hors de ce trajet.
        assertTrue(alerts.byOption.isEmpty())
        assertTrue(alerts.onLines.isEmpty())
    }

    @Test
    fun `info trafic - un appel par ligne, sans la cle dans l'URL`() = runTest {
        var seen: HttpRequestData? = null
        val navitia = NavitiaClient(
            apiKey = { "fake-test-key" },
            httpClient = HttpClient(MockEngine { request ->
                seen = request
                respond(
                    Fixtures.read("navitia/line_reports_RER-D_2026-11-14T1614_reduit.json"), HttpStatusCode.OK,
                    headersOf(HttpHeaders.ContentType, "application/json"),
                )
            }),
        )
        val rerD = navitia.lineReports("STIF:Line::C01728:")
        val request = seen!!
        assertEquals("/marketplace/v2/navitia/lines/line:IDFM:C01728/line_reports", request.url.encodedPath.replace("%3A", ":"))
        assertEquals("fake-test-key", request.headers["apikey"])
        assertFalse(request.url.toString().contains("fake-test-key"))
        assertTrue(rerD.any { it.title.startsWith("RER D : Entre Paris Nord et Paris Lyon interrompu") })
        assertNull(navitia.lastQuota?.remainingToday)
    }

    @Test
    fun `html - balises retirees, entites decodees, sauts de ligne gardes`() {
        assertEquals(
            "Période : à partir de 23h35\nPremière ligne\n\nParis <-> Creil",
            NavitiaDisruptionMapper.htmlToText("<p><b>P&#233;riode&nbsp;:</b> &#224; partir de 23h35<br>Premi&#232;re ligne</p><p></p><p>Paris &lt;-&gt; Creil</p>"),
        )
    }
}
