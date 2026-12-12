package fr.enorart.planb.widget

import fr.enorart.planb.core.config.RefreshPlan
import fr.enorart.planb.core.config.TimeWindow
import fr.enorart.planb.core.config.WidgetConfig
import fr.enorart.planb.core.config.WidgetJourney
import fr.enorart.planb.core.engine.DailyCalls
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalTime

class WidgetConfigFormatTest {

    private fun time(hhmm: String) = LocalTime.parse(hhmm)

    @Test
    fun `resume court d'un widget - deplacement, plages, jours, frequence`() {
        assertEquals("Aller, puis Retour dès 13:00 · manuel", WidgetConfig(1).summary())
        val auto = WidgetConfig(
            2, journey = WidgetJourney.RETURN,
            refresh = RefreshPlan(auto = true, windows = listOf(RefreshPlan.MORNING, RefreshPlan.EVENING)),
        )
        assertEquals("Retour · auto · 2 plages · lun.–ven. · 10 min", auto.summary())
        // Une seule plage : ses heures ; jours choisis un par un : leur nombre (le détail est dans les réglages).
        val oneWindow = auto.copy(refresh = RefreshPlan(auto = true).toggled(DayOfWeek.WEDNESDAY))
        assertEquals("Retour · auto · 07:00–09:00 · 4 jours · 10 min", oneWindow.summary())
    }

    @Test
    fun `jours - semaine, tous, liste, aucun, activer et desactiver un jour`() {
        assertEquals("lun.–ven.", RefreshPlan.WEEKDAYS.daysText())
        assertEquals("tous les jours", DayOfWeek.entries.toSet().daysText())
        assertEquals("aucun jour", emptySet<DayOfWeek>().daysText())
        val noWednesday = RefreshPlan().toggled(DayOfWeek.WEDNESDAY)
        assertEquals("lun., mar., jeu., ven.", noWednesday.days.daysText())
        assertEquals(RefreshPlan.WEEKDAYS, noWednesday.toggled(DayOfWeek.WEDNESDAY).days)
    }

    @Test
    fun `plages - ajout du soir, retrait, heure invalide refusee`() {
        val morning = RefreshPlan()
        val both = morning.withAddedWindow()
        assertEquals(listOf(RefreshPlan.MORNING, RefreshPlan.EVENING), both.windows)
        assertEquals(both, both.withAddedWindow())                  // 2 plages au plus
        assertEquals(listOf(RefreshPlan.MORNING), both.withoutWindow(1).windows)
        assertEquals(morning, morning.withoutWindow(0))             // toujours au moins une plage
        assertEquals(TimeWindow(time("06:30"), time("09:00")), morning.withWindowTime(0, start = time("06:30"))!!.windows.single())
        assertNull(morning.withWindowTime(0, start = time("09:30")))  // début après la fin
    }

    @Test
    fun `cout - appels par jour, sans reference au quota`() {
        assertEquals("≈ 108 appels/jour (prochains passages) · 48 appels/jour (info trafic)", DailyCalls(108, 48).text())
        assertEquals("aucun appel automatique", DailyCalls.ZERO.text())
        assertEquals("toutes les 5 min", RefreshPlan(auto = true, every = Duration.ofMinutes(5)).text().substringAfterLast(" · "))
    }
}
