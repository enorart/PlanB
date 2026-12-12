package fr.enorart.planb.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ThemeModeTest {

    @Test
    fun `par defaut, theme du telephone`() {
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromStored(null))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromStored("inconnu"))
    }

    @Test
    fun `valeur enregistree relue`() {
        ThemeMode.entries.forEach { assertEquals(it, ThemeMode.fromStored(it.name)) }
    }

    @Test
    fun `ordre du selecteur - Clair, Sombre, Systeme`() {
        assertEquals(listOf("Clair", "Sombre", "Système"), ThemeMode.entries.map { it.label })
    }
}
