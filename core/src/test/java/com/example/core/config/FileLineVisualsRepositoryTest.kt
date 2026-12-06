package com.example.core.config

import com.example.core.model.IconShape
import com.example.core.model.LineIcon
import com.example.core.model.LineInfo
import com.example.core.model.LineVisuals
import com.example.core.model.TransitMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FileLineVisualsRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val h = "STIF:Line::C01737:"
    private val visuals = LineVisuals(
        icons = mapOf(h to LineIcon(60f, 60f, listOf(IconShape("M0 0H60V60H0Z", "8D653D"), IconShape("M10 10", "FFFFFF", evenOdd = true, dx = 0.5f)))),
        iconsFetchedOn = "2026-12-05",
        lines = mapOf(h to LineInfo("H", TransitMode.TRAIN, "84653D")),
        linesFetchedOn = "2026-12-05",
    )

    @Test
    fun `relecture identique`() = runBlocking {
        val file = File(tmp.root, "line_visuals.json")
        FileLineVisualsRepository(file).save(visuals)
        assertEquals(visuals, FileLineVisualsRepository(file).load())
        assertEquals("8D653D", visuals.icon(h)!!.shapes.first().fill)
        assertEquals("84653D", visuals.color(h))
        assertEquals(TransitMode.TRAIN, visuals.mode(h))
    }

    @Test
    fun `absent, illisible ou autre version - cache vide`() = runBlocking {
        val file = File(tmp.root, "line_visuals.json")
        assertEquals(LineVisuals(), FileLineVisualsRepository(file).load())
        file.writeText("{pas du json")
        assertEquals(LineVisuals(), FileLineVisualsRepository(file).load())
        file.writeText("""{"version": 99, "visuals": {}}""")
        assertEquals(LineVisuals(), FileLineVisualsRepository(file).load())
    }
}
