package fr.enorart.planb.core.engine

import fr.enorart.planb.core.model.Disruption
import fr.enorart.planb.core.model.Disruption.Impact
import fr.enorart.planb.core.model.Disruption.Period
import fr.enorart.planb.core.model.DisruptionEffect
import fr.enorart.planb.core.model.Journey
import fr.enorart.planb.core.model.RideStop
import fr.enorart.planb.core.model.RouteOption
import fr.enorart.planb.core.model.Segment
import fr.enorart.planb.core.source.DisruptionsSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class AlertFilterTest {

    private val now = Instant.parse("2026-11-14T15:14:00Z")
    private val filter = AlertFilter()

    // Ligne L : A - B - C - D - E (zones zA… ; arrêts sA…). Une autre branche part de C vers X.
    private fun ride(vararg stops: String, line: String = "L", via: Boolean = true) = Segment.Ride(
        lineRef = line, lineLabel = line,
        boardStopRef = "s${stops.first()}", alightStopRef = "s${stops.last()}",
        boardLabel = stops.first(), alightLabel = stops.last(),
        typicalRide = Duration.ofMinutes(10),
        via = if (via) stops.map { RideStop("z$it", "s$it") } else emptyList(),
    )

    private fun journey(vararg options: Pair<String, List<Segment.Ride>>) =
        Journey("aller", "Aller", options.map { (id, rides) -> RouteOption(id, id, rides) })

    private fun disruption(
        id: String,
        vararg impacts: Impact,
        effect: DisruptionEffect = DisruptionEffect.DELAYS,
        works: Boolean = false,
        accessibility: Boolean = false,
        periods: List<Period> = listOf(Period(now.minusSeconds(600), now.plusSeconds(3600))),
    ) = Disruption(id, "titre $id", null, effect, works, accessibility, periods, impacts.toList(), null)

    private fun snapshot(vararg d: Disruption, line: String = "L") =
        DisruptionsSnapshot(mapOf(line to d.toList()), emptyMap(), now)

    private fun section(a: String, b: String, line: String = "L") = Impact.Section(line, "z$a", "z$b")

    private fun days(n: Long) = Duration.ofDays(n)
    private fun nightIn(d: Long) = Period(now.plus(days(d)), now.plus(days(d)).plusSeconds(5 * 3600))

    @Test
    fun `section traversee - sur le trajet de l'option`() {
        val j = journey("o1" to listOf(ride("A", "B", "C", "D")))
        val alerts = filter.filter(j, snapshot(disruption("1", section("B", "C"))), now)
        assertEquals(listOf("1"), alerts.byOption["o1"]!!.map { it.disruption.id })
        assertTrue(alerts.onLines.isEmpty())
    }

    @Test
    fun `lignes concernees - noms et identifiants dans le meme ordre (logos)`() {
        val j = journey("o1" to listOf(ride("A", "B", "C", line = "L"), ride("C", "D", line = "M")))
        val d = disruption("1", section("A", "B"), section("C", "D", line = "M"))
        val snap = DisruptionsSnapshot(mapOf("L" to listOf(d), "M" to listOf(d)), emptyMap(), now)
        val alert = filter.filter(j, snap, now).byOption.getValue("o1").single()
        assertEquals(listOf("L", "M"), alert.lineLabels)
        assertEquals(listOf("L", "M"), alert.lineRefs)
    }

    @Test
    fun `bouton Info trafic - tout une seule fois, ce qui touche le trajet d'abord`() {
        val j = journey("o1" to listOf(ride("A", "B", "C")))
        // Travaux en cours sur le trajet (bandeau de l'option ET travaux à venir) ; perturbation partant de la dernière gare.
        val works = disruption("w", section("A", "B"), works = true)
        val other = disruption("x", section("C", "X"))
        val alerts = filter.filter(j, snapshot(works, other), now)
        assertEquals(listOf("w", "x"), alerts.all.map { it.disruption.id })
        assertEquals(setOf("w"), alerts.onRouteIds)
    }

    @Test
    fun `section dont une extremite est a l'interieur du trajet - sur le trajet`() {
        val j = journey("o1" to listOf(ride("A", "B", "C", "D")))
        val alerts = filter.filter(j, snapshot(disruption("1", section("C", "X"))), now)
        assertEquals(1, alerts.byOption["o1"]!!.size)
    }

    @Test
    fun `section qui part de la derniere gare - sur tes lignes seulement`() {
        // Cas réel : trafic ralenti Gare du Nord ↔ Persan via Montsoult, pour Taverny → Gare du Nord.
        val j = journey("o1" to listOf(ride("A", "B", "C")))
        val alerts = filter.filter(j, snapshot(disruption("1", section("C", "X"))), now)
        assertTrue(alerts.byOption.isEmpty())
        assertEquals(listOf("1"), alerts.onLines.map { it.disruption.id })
    }

    @Test
    fun `section ailleurs sur la ligne - masquee`() {
        val j = journey("o1" to listOf(ride("A", "B", "C")))
        assertTrue(filter.filter(j, snapshot(disruption("1", section("X", "Y"))), now).isEmpty)
    }

    @Test
    fun `parcours inconnu (option ancienne) - sur tes lignes`() {
        val j = journey("o1" to listOf(ride("A", "B", "C", via = false)))
        val alerts = filter.filter(j, snapshot(disruption("1", section("X", "Y"))), now)
        assertEquals(1, alerts.onLines.size)
        assertTrue(alerts.byOption.isEmpty())
    }

    @Test
    fun `panne d'ascenseur - toujours masquee`() {
        val j = journey("o1" to listOf(ride("A", "B")))
        val elevator = disruption("1", Impact.Stop("zA", null), accessibility = true)
        assertTrue(filter.filter(j, snapshot(elevator), now).isEmpty)
    }

    @Test
    fun `ligne entiere - interruption sur le trajet, sinon sur tes lignes`() {
        val j = journey("o1" to listOf(ride("A", "B")))
        val stop = disruption("1", Impact.WholeLine("L"), effect = DisruptionEffect.NO_SERVICE)
        val slow = disruption("2", Impact.WholeLine("L"))
        val alerts = filter.filter(j, snapshot(stop, slow), now)
        assertEquals(listOf("1"), alerts.byOption["o1"]!!.map { it.disruption.id })
        assertEquals(listOf("2"), alerts.onLines.map { it.disruption.id })
    }

    @Test
    fun `arret non desservi - gare de descente sur le trajet, gare traversee sur tes lignes`() {
        val j = journey("o1" to listOf(ride("A", "B", "C")))
        val atEnd = disruption("1", Impact.Stop(null, "sC"))
        val passed = disruption("2", Impact.Stop(null, "sB"))
        val elsewhere = disruption("3", Impact.Stop(null, "sX"))
        val alerts = filter.filter(j, snapshot(atEnd, passed, elsewhere), now)
        assertEquals(listOf("1"), alerts.byOption["o1"]!!.map { it.disruption.id })
        assertEquals(listOf("2"), alerts.onLines.map { it.disruption.id })
    }

    @Test
    fun `ligne non empruntee - ignoree`() {
        val j = journey("o1" to listOf(ride("A", "B")))
        val other = DisruptionsSnapshot(mapOf("M" to listOf(disruption("1", Impact.WholeLine("M")))), emptyMap(), now)
        assertTrue(filter.filter(j, other, now).isEmpty)
    }

    @Test
    fun `travaux de nuit dans 2 jours - a venir, dans 10 jours - masques`() {
        val j = journey("o1" to listOf(ride("A", "B", "C")))
        val soon = disruption("1", section("A", "B"), works = true, periods = listOf(nightIn(3), nightIn(2)))
        val late = disruption("2", section("A", "B"), works = true, periods = listOf(nightIn(10)))
        val alerts = filter.filter(j, snapshot(soon, late), now)
        assertEquals(listOf("1"), alerts.upcomingWorks.map { it.disruption.id })
        assertTrue(alerts.byOption.isEmpty())
    }

    @Test
    fun `travaux qui commencent dans l'heure - actuels`() {
        val j = journey("o1" to listOf(ride("A", "B", "C")))
        val start = Period(now.plusSeconds(3600), now.plusSeconds(4 * 3600))
        val works = disruption("1", section("A", "B"), works = true, periods = listOf(start))
        assertEquals(1, filter.filter(j, snapshot(works), now).byOption["o1"]!!.size)
    }

    @Test
    fun `travaux de plusieurs nuits, premiere nuit en cours - bandeau et toujours dans les travaux`() {
        // Cas réel (17/11/2026, 23:07) : « H interrompu Épinay / Ermont du 16 au 20/11 dès 23h35 ».
        val j = journey("o1" to listOf(ride("A", "B", "C")))
        val tonight = Period(now.plusSeconds(1800), now.plusSeconds(6 * 3600))
        val works = disruption(
            "1", section("A", "B"), effect = DisruptionEffect.NO_SERVICE, works = true,
            periods = listOf(tonight, nightIn(1), nightIn(2)),
        )
        val alerts = filter.filter(j, snapshot(works), now)
        assertEquals(listOf("1"), alerts.byOption["o1"]!!.map { it.disruption.id })
        assertEquals(listOf("1"), alerts.upcomingWorks.map { it.disruption.id })
    }

    @Test
    fun `travaux d'une seule plage en cours - pas dans les travaux a venir`() {
        val j = journey("o1" to listOf(ride("A", "B", "C")))
        val works = disruption("1", section("A", "B"), works = true, periods = listOf(Period(now.minusSeconds(600), now.plusSeconds(3600))))
        val alerts = filter.filter(j, snapshot(works), now)
        assertEquals(1, alerts.byOption["o1"]!!.size)
        assertTrue(alerts.upcomingWorks.isEmpty())
    }

    @Test
    fun `travaux a venir hors du trajet - masques`() {
        val j = journey("o1" to listOf(ride("A", "B", "C")))
        val works = disruption("1", section("C", "X"), works = true, periods = listOf(nightIn(2)))
        assertTrue(filter.filter(j, snapshot(works), now).isEmpty)
    }

    @Test
    fun `perturbation terminee - masquee`() {
        val j = journey("o1" to listOf(ride("A", "B")))
        val past = disruption("1", Impact.WholeLine("L"), periods = listOf(Period(now.minusSeconds(7200), now.minusSeconds(60))))
        assertTrue(filter.filter(j, snapshot(past), now).isEmpty)
    }

    @Test
    fun `meme perturbation sur deux options - une alerte, deux options, triees par gravite`() {
        val j = journey("o1" to listOf(ride("A", "B", "C")), "o2" to listOf(ride("B", "C", "D")))
        val slow = disruption("1", section("B", "C"))
        // A–B : traverse o1 ; ne fait que partir de la première gare de o2 → pas sur le trajet de o2.
        val cut = disruption("2", section("A", "B"), effect = DisruptionEffect.NO_SERVICE)
        val alerts = filter.filter(j, snapshot(slow, cut), now)
        assertEquals(listOf("2", "1"), alerts.byOption["o1"]!!.map { it.disruption.id })
        assertEquals(listOf("1"), alerts.byOption["o2"]!!.map { it.disruption.id })
        assertEquals(listOf("o1", "o2"), alerts.byOption["o1"]!!.last().optionIds)
    }

    @Test
    fun `ligne en erreur - signalee`() {
        val j = journey("o1" to listOf(ride("A", "B")))
        val failed = DisruptionsSnapshot(emptyMap(), mapOf("L" to "HTTP 500"), now)
        assertEquals(listOf("L"), filter.filter(j, failed, now).failedLines)
    }
}
