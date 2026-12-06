package fr.enorart.planb.prim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Sprites réels de l'API « Signalétique » (05/12/2026). */
class SpriteParserTest {

    private val all by lazy { SpriteParser.parse(Fixtures.read("ilico/sprite_sans-bus_2026-12-05.svg")) }

    @Test
    fun `sprite sans bus - 46 logos indexes par identifiant PRIM`() {
        assertEquals(46, all.size)
        assertTrue(all.keys.all { it.startsWith("STIF:Line::C0") && it.endsWith(":") })
    }

    @Test
    fun `H, M14, RER C, T8 - cadre 60 x 60, couleurs officielles`() {
        val h = all.getValue("STIF:Line::C01737:")
        assertEquals(60f, h.width)
        assertEquals(60f, h.height)
        assertEquals(listOf("8D653D", "FFFFFF"), h.shapes.map { it.fill })
        assertEquals("65318F", all.getValue("STIF:Line::C01384:").shapes.first().fill)   // M14, rond violet
        assertEquals("FFCC30", all.getValue("STIF:Line::C01727:").shapes.first().fill)   // RER C, carré jaune
        assertTrue("9B9842" in all.getValue("STIF:Line::C01795:").shapes.map { it.fill })   // T8
        // Le rectangle du clip-path (dans <defs>) n'est pas une forme du logo.
        assertTrue(all.values.all { icon -> icon.shapes.all { it.pathData.isNotBlank() } })
    }

    @Test
    fun `clip-path ignore, regle evenodd lue`() {
        // M14 : rond, « M », « 14 » (le rectangle décalé du clip-path ne compte pas).
        val m14 = all.getValue("STIF:Line::C01384:")
        assertEquals(listOf("65318F", "FFFFFF", "FFFFFF"), m14.shapes.map { it.fill })
        assertTrue(m14.shapes.all { it.dx == 0f })
        assertTrue(m14.shapes.last().evenOdd)
    }

    @Test
    fun `mise a jour incrementale - couleurs en classes CSS, autre cadre`() {
        val updated = SpriteParser.parse(Fixtures.read("ilico/sprite_depuis-01122026.svg"))
        assertEquals(2, updated.size)
        val icon = updated.getValue("STIF:Line::C02666:")
        assertEquals(283.46f, icon.width)
        assertTrue("3C91DC" in icon.shapes.map { it.fill })
    }

    @Test
    fun `couleurs, decalages et formes converties`() {
        assertEquals("FFFFFF", SpriteParser.color("white"))
        assertEquals("AABBCC", SpriteParser.color("#abc"))
        assertNull(SpriteParser.color("none"))
        assertEquals(4.5f to 10.7f, SpriteParser.translation("matrix(1,0,0,1,4.5,10.7)"))
        assertEquals(2f to 0f, SpriteParser.translation("translate(2)"))
        assertNull(SpriteParser.translation("rotate(45)"))
        val shapes = SpriteParser.parse(
            """<svg><symbol id="line:IDFM:C09999" viewBox="0 0 10 10">
              <rect width="10" height="10" rx="2" fill="#123456"/>
              <polygon points="1,1 9,1 5,9" fill="white"/>
              <path d="M0 0" fill="none"/>
            </symbol><symbol id="autre" viewBox="0 0 1 1"><path d="M0 0"/></symbol></svg>""",
        )
        val icon = shapes.getValue("STIF:Line::C09999:")
        assertEquals(1, shapes.size)
        assertEquals(listOf("123456", "FFFFFF"), icon.shapes.map { it.fill })
        assertTrue(icon.shapes[0].pathData.contains("A2.0 2.0"))
        assertEquals("M1.0 1.0 L9.0 1.0 L5.0 9.0 Z", icon.shapes[1].pathData)
    }
}
