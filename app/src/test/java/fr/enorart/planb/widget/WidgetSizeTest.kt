package fr.enorart.planb.widget

import org.junit.Assert.assertEquals
import org.junit.Test

/** Taille en cellules (hauteur × largeur) à partir des dp donnés par Android, et disposition choisie. */
class WidgetSizeTest {

    private fun layout(widthDp: Float, heightDp: Float, fontScale: Float = 1f) =
        widgetLayout(widgetCells(widthDp, heightDp), fontScale)

    @Test
    fun `table Android en portrait - 1x2, 1x3, 2x3, 2x2, 3x3`() {
        assertEquals(WidgetLayout.H1_W2, layout(130f, 102f))
        assertEquals(WidgetLayout.H1_W3, layout(203f, 102f))
        assertEquals(WidgetLayout.H2_W3, layout(203f, 220f))
        assertEquals(WidgetLayout.H2_W2, layout(130f, 220f))
        assertEquals(WidgetLayout.H3_W3, layout(203f, 338f))
    }

    @Test
    fun `lanceur Pixel a 4 colonnes - 1x2, 1x3, 2x3`() {
        assertEquals(WidgetLayout.H1_W2, layout(179f, 99f))
        assertEquals(WidgetLayout.H1_W3, layout(282f, 99f))
        assertEquals(WidgetLayout.H2_W3, layout(282f, 235f))
    }

    @Test
    fun `paysage - cellules plus basses, meme largeur ou plus`() {
        // 1 rangée ≈ 51 dp, 2 rangées ≈ 117 dp : la place d'une rangée de portrait, donc la disposition d'une rangée.
        assertEquals(WidgetLayout.H1_W3, layout(412f, 51f))
        assertEquals(WidgetLayout.H1_W3, layout(269f, 117f))
    }

    @Test
    fun `plus de 3 colonnes ou de 3 rangees - disposition de 3`() {
        assertEquals(WidgetLayout.H2_W3, layout(276f, 220f))
        assertEquals(WidgetLayout.H3_W3, layout(349f, 456f))
    }

    @Test
    fun `seuils a mi-chemin entre deux tailles`() {
        assertEquals(WidgetCells(rows = 1, columns = 2), widgetCells(THREE_COLUMNS_DP - 1, TWO_ROWS_DP - 1))
        assertEquals(WidgetCells(rows = 2, columns = 3), widgetCells(THREE_COLUMNS_DP, TWO_ROWS_DP))
        assertEquals(WidgetCells(rows = 3, columns = 3), widgetCells(THREE_COLUMNS_DP, THREE_ROWS_DP))
        // Plus étroit que 2 colonnes (petit lanceur) : traité comme 2 colonnes.
        assertEquals(WidgetCells(rows = 1, columns = 2), widgetCells(90f, 40f))
    }

    @Test
    fun `grande police - une rangee de moins, jamais moins d'une`() {
        assertEquals(WidgetLayout.H1_W3, layout(203f, 220f, fontScale = 2f))
        assertEquals(WidgetLayout.H2_W3, layout(203f, 338f, fontScale = 2f))
        assertEquals(WidgetLayout.H1_W2, layout(130f, 102f, fontScale = 2f))
        // 130 % : pas encore une grande police.
        assertEquals(WidgetLayout.H2_W3, layout(203f, 220f, fontScale = 1.3f))
    }

    @Test
    fun `chaque disposition a sa plus petite taille dans la bonne case`() {
        WidgetLayout.entries.forEach { layout ->
            val width = if (layout.columns >= 3) THREE_COLUMNS_DP else MIN_WIDTH_DP
            val height = when (layout.rows) { 1 -> MIN_HEIGHT_DP; 2 -> TWO_ROWS_DP; else -> THREE_ROWS_DP }
            assertEquals(layout, layout(width, height))
        }
    }
}
