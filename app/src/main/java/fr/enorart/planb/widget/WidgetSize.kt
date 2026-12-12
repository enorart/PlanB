package fr.enorart.planb.widget

import fr.enorart.planb.ui.LARGE_FONT_SCALE

// ---------------------------------------------------------------------------------------------
// Taille d'un widget en cellules de l'écran d'accueil (hauteur × largeur, comme les poignées de redimensionnement),
// et disposition qui en découle. Android ne donne au widget que sa taille en dp : on la ramène aux cellules avec la
// table « Widget sizing » d'Android (portrait : 2 colonnes ≈ 130 dp, 3 ≈ 203 dp ; 1 rangée ≈ 102 dp,
// 2 ≈ 220 dp, 3 ≈ 338 dp) et les lanceurs à 4 colonnes (Pixel : 2 colonnes ≈ 179 dp, 3 ≈ 282 dp ; rangées de
// ≈ 136 dp). Fonctions pures, testées (WidgetSizeTest).
// ---------------------------------------------------------------------------------------------

/** Taille en cellules : [rows] rangées de haut, [columns] colonnes de large. */
internal data class WidgetCells(val rows: Int, val columns: Int)

/** Disposition du widget, nommée par sa taille en cellules (hauteur × largeur). */
internal enum class WidgetLayout(val rows: Int, val columns: Int) {
    H1_W2(1, 2),
    H2_W2(2, 2),
    H1_W3(1, 3),
    H2_W3(2, 3),
    H3_W3(3, 3);

    val wide: Boolean get() = columns >= 3
}

/**
 * Seuils (dp). Largeur : entre 2 colonnes d'un lanceur à 4 colonnes (≈ 179 dp) et 3 colonnes de la table d'Android
 * (≈ 203 dp). Hauteur : à mi-chemin entre 1 et 2 rangées, puis entre 2 et 3.
 */
internal const val THREE_COLUMNS_DP = 190f
internal const val TWO_ROWS_DP = 160f
internal const val THREE_ROWS_DP = 280f

/** Plus petit widget prévu (2 colonnes sur 1 rangée, en paysage compris) : `minResizeWidth` / `minResizeHeight`. */
internal const val MIN_WIDTH_DP = 110f
internal const val MIN_HEIGHT_DP = 48f

/** Cellules occupées par un widget de [widthDp] × [heightDp] dp. Moins de 2 colonnes : traité comme 2. */
internal fun widgetCells(widthDp: Float, heightDp: Float): WidgetCells = WidgetCells(
    rows = when {
        heightDp < TWO_ROWS_DP -> 1
        heightDp < THREE_ROWS_DP -> 2
        else -> 3
    },
    columns = if (widthDp < THREE_COLUMNS_DP) 2 else 3,
)

/**
 * Disposition pour [cells]. Au-delà de 3 colonnes ou de 3 rangées : celle de 3. Grande police ([fontScale] > 1,3,
 * même seuil que l'application) : une rangée de moins, pour que le texte agrandi tienne.
 */
internal fun widgetLayout(cells: WidgetCells, fontScale: Float): WidgetLayout {
    val rows = (cells.rows - if (fontScale > LARGE_FONT_SCALE) 1 else 0).coerceIn(1, 3)
    val wide = cells.columns >= 3
    return when (rows) {
        1 -> if (wide) WidgetLayout.H1_W3 else WidgetLayout.H1_W2
        2 -> if (wide) WidgetLayout.H2_W3 else WidgetLayout.H2_W2
        else -> if (wide) WidgetLayout.H3_W3 else WidgetLayout.H2_W2
    }
}
