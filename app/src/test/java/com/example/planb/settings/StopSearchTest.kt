package com.example.planb.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Recherche de gare dans l'éditeur : aussi souple qu'une application de cartes. Noms réels de la ligne H. */
class StopSearchTest {

    private val lineH = listOf(
        "Gare du Nord", "Saint-Denis", "Épinay - Villetaneuse", "Enghien-les-Bains", "Ermont - Eaubonne", "Ermont Halte",
        "Gros Noyer Saint-Prix", "Saint-Leu-la-Forêt", "Taverny", "Sarcelles - Saint-Brice", "L'Isle-Adam - Parmain",
        "Saint-Ouen-l'Aumône", "Franconville - Le Plessis-Bouchard", "Champ de Courses d'Enghien",
    )

    private fun search(query: String) = searchByName(lineH, query) { it }

    @Test
    fun `tirets et accents ignores`() {
        assertEquals("Saint-Denis", search("saint denis").first())
        assertEquals("Épinay - Villetaneuse", search("epinay villetaneuse").first())
        assertEquals("Épinay - Villetaneuse", search("Epinay-Villetaneuse").first())
        assertEquals("Saint-Leu-la-Forêt", search("saint leu la foret").first())
    }

    @Test
    fun `abreviations`() {
        assertEquals("Saint-Denis", search("st denis").first())
        assertEquals("Saint-Denis", search("St-Denis").first())
        assertEquals("Gros Noyer Saint-Prix", search("st prix").first())
    }

    @Test
    fun `debuts de mots dans n'importe quel ordre`() {
        assertEquals("Épinay - Villetaneuse", search("villet").first())
        assertEquals("Épinay - Villetaneuse", search("vill epi").first())
        assertEquals("Ermont - Eaubonne", search("eaub").first())
    }

    @Test
    fun `petites fautes de frappe`() {
        assertEquals("Épinay - Villetaneuse", search("villetaneus").first())
        assertEquals("Ermont - Eaubonne", search("eaubone").first())
        assertEquals("Taverny", search("taverni").first())
        assertEquals("Franconville - Le Plessis-Bouchard", search("franconvile").first())
    }

    @Test
    fun `noms colles et apostrophes`() {
        assertEquals("Saint-Denis", search("saintdenis").first())
        assertEquals("L'Isle-Adam - Parmain", search("l isle adam").first())
        assertEquals("L'Isle-Adam - Parmain", search("lisle adam").first())
    }

    @Test
    fun `meilleurs resultats d'abord, ordre de la ligne ensuite`() {
        // « saint » : les noms qui commencent par Saint d'abord, dans l'ordre de la ligne.
        val results = search("saint")
        assertEquals(listOf("Saint-Denis", "Saint-Leu-la-Forêt", "Saint-Ouen-l'Aumône"), results.take(3))
        assertTrue("Gros Noyer Saint-Prix" in results)
        // « enghien » : la gare d'Enghien avant le champ de courses.
        assertEquals("Enghien-les-Bains", search("enghien").first())
    }

    @Test
    fun `rien de trop large`() {
        assertTrue(search("lyon").isEmpty())
        // Mots courts : pas de tolérance aux fautes (« sain » ne doit pas trouver n'importe quoi).
        assertTrue(search("xyz").isEmpty())
        assertEquals(lineH, search("  "))
    }
}
