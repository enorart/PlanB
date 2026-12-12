package fr.enorart.planb.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Une forme d'un logo de ligne : un chemin SVG ([pathData], syntaxe de l'attribut `d`) rempli d'une couleur
 * [fill] ("RRGGBB"), décalé de ([dx], [dy]). [evenOdd] : règle de remplissage `evenodd` (trous des lettres).
 */
@Serializable
data class IconShape(
    @SerialName("d") val pathData: String,
    @SerialName("fill") val fill: String,
    @SerialName("even_odd") val evenOdd: Boolean = false,
    @SerialName("dx") val dx: Float = 0f,
    @SerialName("dy") val dy: Float = 0f,
)

/**
 * Logo officiel d'une ligne (API IDFM « Signalétique » : indice seul, carré « H », rond « 14 »…), réduit à des formes
 * pleines dans un cadre [width] × [height] (60 × 60 pour la plupart).
 */
@Serializable
data class LineIcon(
    @SerialName("w") val width: Float,
    @SerialName("h") val height: Float,
    @SerialName("shapes") val shapes: List<IconShape>,
)

/** Ce que Navitia dit d'une ligne : nom affiché, famille, couleur "RRGGBB". */
@Serializable
data class LineInfo(
    @SerialName("label") val label: String,
    @SerialName("mode") val mode: TransitMode? = null,
    @SerialName("color") val color: String? = null,
)

/**
 * Visuels des lignes gardés sur le téléphone (`files/line_visuals.json`), tous indexés par identifiant PRIM
 * ("STIF:Line::C01737:"). [iconsFetchedOn] / [linesFetchedOn] : date du dernier appel réussi ("2026-12-05"), qui
 * décide du prochain ([fr.enorart.planb.core.source.LineVisualsUpdater]).
 */
@Serializable
data class LineVisuals(
    @SerialName("icons") val icons: Map<String, LineIcon> = emptyMap(),
    @SerialName("icons_fetched_on") val iconsFetchedOn: String? = null,
    @SerialName("lines") val lines: Map<String, LineInfo> = emptyMap(),
    @SerialName("lines_fetched_on") val linesFetchedOn: String? = null,
) {
    /** Couleur de la ligne "RRGGBB" (Navitia), null si inconnue. */
    fun color(lineRef: String): String? = lines[lineRef]?.color

    fun mode(lineRef: String): TransitMode? = lines[lineRef]?.mode

    fun icon(lineRef: String): LineIcon? = icons[lineRef]
}
