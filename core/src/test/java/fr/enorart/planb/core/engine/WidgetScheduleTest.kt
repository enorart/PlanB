package fr.enorart.planb.core.engine

import fr.enorart.planb.core.config.JourneyRole
import fr.enorart.planb.core.config.RefreshPlan
import fr.enorart.planb.core.config.TimeWindow
import fr.enorart.planb.core.config.WidgetConfig
import fr.enorart.planb.core.config.WidgetJourney
import fr.enorart.planb.core.model.Journey
import fr.enorart.planb.core.model.RouteOption
import fr.enorart.planb.core.model.Segment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.OffsetDateTime

class WidgetScheduleTest {

    private val schedule = WidgetSchedule()

    /** Jour [day] de novembre 2026 (le 9 est un lundi), heure de Paris (UTC + 1 en novembre). */
    private fun paris(day: Int, hhmm: String): Instant {
        val (h, m) = hhmm.split(":").map { it.toInt() }
        return OffsetDateTime.of(2026, 11, day, h, m, 0, 0, java.time.ZoneOffset.ofHours(1)).toInstant()
    }

    private fun time(hhmm: String) = LocalTime.parse(hhmm)

    private val auto = WidgetConfig(
        widgetId = 1,
        refresh = RefreshPlan(
            auto = true,
            windows = listOf(TimeWindow(time("07:00"), time("08:00")), TimeWindow(time("17:00"), time("17:30"))),
            days = RefreshPlan.WEEKDAYS,
            every = Duration.ofMinutes(10),
        ),
    )

    @Test
    fun `deplacement affiche - automatique selon l'heure de bascule, reglable`() {
        assertEquals(JourneyRole.OUTBOUND, schedule.roleAt(auto, paris(9, "12:59")))
        assertEquals(JourneyRole.RETURN, schedule.roleAt(auto, paris(9, "13:00")))
        val early = auto.copy(switchAt = time("11:30"))
        assertEquals(JourneyRole.RETURN, schedule.roleAt(early, paris(9, "12:00")))
        assertEquals(JourneyRole.RETURN, schedule.roleAt(auto.copy(journey = WidgetJourney.RETURN), paris(9, "08:00")))
        assertEquals(JourneyRole.OUTBOUND, schedule.roleAt(auto.copy(journey = WidgetJourney.OUTBOUND), paris(9, "20:00")))
    }

    @Test
    fun `plage active - jour et heure, fin exclue, manuel jamais`() {
        assertTrue(schedule.isActive(auto, paris(9, "07:00")))
        assertTrue(schedule.isActive(auto, paris(9, "17:29")))
        assertFalse(schedule.isActive(auto, paris(9, "08:00")))
        assertFalse(schedule.isActive(auto, paris(14, "07:30")))   // samedi
        assertFalse(schedule.isActive(auto.copy(refresh = auto.refresh.copy(auto = false)), paris(9, "07:30")))
    }

    @Test
    fun `prochain rafraichissement - dans la plage, plage suivante, jour suivant actif`() {
        assertEquals(paris(9, "07:00"), schedule.nextRefresh(listOf(auto), paris(9, "06:00")))
        assertEquals(paris(9, "07:20"), schedule.nextRefresh(listOf(auto), paris(9, "07:10")))   // strictement après
        assertEquals(paris(9, "17:00"), schedule.nextRefresh(listOf(auto), paris(9, "07:55")))
        assertEquals(paris(10, "07:00"), schedule.nextRefresh(listOf(auto), paris(9, "17:25")))
        // Vendredi soir → lundi (samedi et dimanche inactifs).
        assertEquals(paris(16, "07:00"), schedule.nextRefresh(listOf(auto), paris(13, "18:00")))
    }

    @Test
    fun `jours desactives - teletravail le mercredi`() {
        val noWednesday = auto.copy(refresh = auto.refresh.copy(days = RefreshPlan.WEEKDAYS - DayOfWeek.WEDNESDAY))
        assertEquals(paris(12, "07:00"), schedule.nextRefresh(listOf(noWednesday), paris(10, "18:00")))
        assertFalse(schedule.isActive(noWednesday, paris(11, "07:30")))
    }

    @Test
    fun `plusieurs widgets - le plus proche, aucun widget automatique - aucun reveil`() {
        val other = auto.copy(widgetId = 2, refresh = auto.refresh.copy(windows = listOf(TimeWindow(time("06:45"), time("07:00")))))
        assertEquals(paris(9, "06:45"), schedule.nextRefresh(listOf(auto, other), paris(9, "06:00")))
        assertNull(schedule.nextRefresh(listOf(WidgetConfig(3)), paris(9, "06:00")))
        assertNull(schedule.nextRefresh(emptyList(), paris(9, "06:00")))
        assertNull(schedule.nextRefresh(listOf(auto.copy(refresh = auto.refresh.copy(days = emptySet()))), paris(9, "06:00")))
    }

    private fun journey(role: JourneyRole, stops: List<String>, lines: List<String>) = Journey(
        role.id, role.label,
        listOf(RouteOption("o", "o", lines.mapIndexed { i, line ->
            Segment.Ride(line, line, stops[i], stops[i + 1], stops[i], stops[i + 1], Duration.ofMinutes(10))
        })),
    )

    private val journeys = listOf(
        journey(JourneyRole.OUTBOUND, listOf("A", "B", "C"), listOf("L1", "L2")),   // 3 gares, 2 lignes
        journey(JourneyRole.RETURN, listOf("C", "B", "A"), listOf("L2", "L1")),
    )

    @Test
    fun `cout par jour - creneaux par plage, deplacement de la plage, gares partagees entre widgets`() {
        // Matin 07:00–08:00 toutes les 10 min : 6 créneaux (Aller) ; soir 17:00–17:30 : 3 créneaux (Retour).
        assertEquals(DailyCalls(9 * 3, 9 * 2), schedule.dailyCalls(listOf(auto), journeys))
        // Un second widget aux mêmes heures sur le même déplacement : aucune gare interrogée deux fois.
        val twin = auto.copy(widgetId = 2, journey = WidgetJourney.OUTBOUND)
        assertEquals(DailyCalls(27, 18), schedule.dailyCalls(listOf(auto, twin), journeys))
        assertEquals(DailyCalls.ZERO, schedule.dailyCalls(listOf(WidgetConfig(4)), journeys))
    }
}
