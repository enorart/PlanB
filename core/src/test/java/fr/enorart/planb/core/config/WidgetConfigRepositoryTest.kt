package fr.enorart.planb.core.config

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalTime

class WidgetConfigRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val custom = WidgetConfig(
        widgetId = 7,
        journey = WidgetJourney.RETURN,
        switchAt = LocalTime.of(11, 30),
        refresh = RefreshPlan(
            auto = true,
            windows = listOf(RefreshPlan.MORNING, RefreshPlan.EVENING),
            days = setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY),
            every = Duration.ofMinutes(5),
        ),
    )

    @Test
    fun `reglages relus a l'identique, defauts si absents`() = runBlocking {
        val repo = FileWidgetConfigRepository(File(tmp.root, "widgets.json"))
        assertEquals(WidgetConfig(3), repo.get(3))
        repo.save(custom)
        repo.save(WidgetConfig(8))
        assertEquals(custom, FileWidgetConfigRepository(File(tmp.root, "widgets.json")).get(7))
        repo.save(custom.copy(journey = WidgetJourney.AUTO))
        assertEquals(listOf(8, 7), repo.load().map { it.widgetId })
    }

    @Test
    fun `widgets retires, identifiants restaures`() = runBlocking {
        val repo = FileWidgetConfigRepository(File(tmp.root, "widgets.json"))
        repo.save(custom)
        repo.save(WidgetConfig(8))
        repo.retain(setOf(7))
        assertEquals(listOf(7), repo.load().map { it.widgetId })
        repo.remap(intArrayOf(7), intArrayOf(42))
        assertEquals(custom.copy(widgetId = 42), repo.get(42))
    }

    @Test
    fun `fichier illisible ou d'une autre version - liste vide`() {
        assertTrue(WidgetConfigCodec.decode("{pas du json").isEmpty())
        val other = WidgetConfigCodec.encode(listOf(custom)).replace("\"version\":1", "\"version\":9")
        assertTrue(WidgetConfigCodec.decode(other).isEmpty())
        assertTrue(WidgetConfigCodec.encode(listOf(custom)).contains("\"switch_at\":\"11:30\""))
    }
}
