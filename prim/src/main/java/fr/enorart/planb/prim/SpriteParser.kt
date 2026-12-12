package fr.enorart.planb.prim

import fr.enorart.planb.core.model.IconShape
import fr.enorart.planb.core.model.LineIcon
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Sprite SVG de l'API IDFM « Signalétique » → logos des lignes, réduits à des formes pleines.
 *
 * Constaté sur de vraies réponses (05/12/2026) : un `<symbol id="line:IDFM:C01737" viewBox="0 0 60 60">` par ligne,
 * fait de `path`, `polygon`, `rect` et `g`, couleurs en `fill="#…"` / `white` ou en classes CSS d'un `<style>`
 * (`.cls-1{fill:#3c91dc;}`), décalages `translate(…)` ou `matrix(1,0,0,1,x,y)`. Le `clip-path` couvre tout le cadre :
 * il est ignoré, comme le contenu de `<defs>` et `<clipPath>`. Une forme qu'on ne sait pas lire est sautée, un logo
 * sans aucune forme lisible est écarté (la pastille de couleur le remplace).
 */
internal object SpriteParser {

    private const val NAVITIA_LINE = "line:IDFM:"

    /** Logos par identifiant PRIM ("STIF:Line::C01737:"). */
    fun parse(svg: String): Map<String, LineIcon> {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            isExpandEntityReferences = false
            // Aucun accès extérieur : le document vient du réseau. Option inconnue du parseur d'Android (qui ne
            // charge de toute façon pas les DTD externes) : ignorée là-bas.
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        }
        val document = factory.newDocumentBuilder().parse(ByteArrayInputStream(svg.toByteArray(Charsets.UTF_8)))
        val symbols = document.getElementsByTagName("symbol")
        return buildMap {
            for (i in 0 until symbols.length) {
                val symbol = symbols.item(i) as Element
                val ref = primLineRef(symbol.getAttribute("id")) ?: continue
                parseSymbol(symbol)?.let { put(ref, it) }
            }
        }
    }

    /** "line:IDFM:C01737" → "STIF:Line::C01737:". */
    private fun primLineRef(id: String): String? =
        id.takeIf { it.startsWith(NAVITIA_LINE) }?.let { NavitiaIds.primLineRef(it) }

    private fun parseSymbol(symbol: Element): LineIcon? {
        val box = symbol.getAttribute("viewBox").trim().split(Regex("[\\s,]+")).mapNotNull { it.toFloatOrNull() }
        if (box.size != 4 || box[2] <= 0f || box[3] <= 0f) return null
        val classes = cssFills(symbol)
        val shapes = mutableListOf<IconShape>()
        collect(symbol, inheritedFill = null, dx = -box[0], dy = -box[1], classes, shapes)
        return if (shapes.isEmpty()) null else LineIcon(box[2], box[3], shapes)
    }

    /** Parcours en profondeur : couleur héritée des groupes, décalages cumulés. */
    private fun collect(
        element: Element,
        inheritedFill: String?,
        dx: Float,
        dy: Float,
        classes: Map<String, String>,
        out: MutableList<IconShape>,
    ) {
        val children = element.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType != Node.ELEMENT_NODE) continue
            val child = node as Element
            val tag = child.tagName.substringAfter(':')
            if (tag == "defs" || tag == "clipPath" || tag == "style" || tag == "mask") continue
            val fill = fillOf(child, classes) ?: inheritedFill
            val (tx, ty) = translation(child.getAttribute("transform")) ?: continue   // rotation, échelle : sautées
            when (tag) {
                "g" -> collect(child, fill, dx + tx, dy + ty, classes, out)
                "path", "polygon", "polyline", "rect" -> {
                    val color = color(fill ?: "#000000") ?: continue   // "none", ou couleur illisible
                    val d = pathData(tag, child) ?: continue
                    val evenOdd = child.getAttribute("fill-rule") == "evenodd"
                    out += IconShape(d, color, evenOdd, dx = dx + tx, dy = dy + ty)
                }
            }
        }
    }

    /** Couleur d'un élément : attribut `fill`, puis `style="fill:…"`, puis classe CSS. */
    private fun fillOf(element: Element, classes: Map<String, String>): String? {
        element.getAttribute("fill").takeIf { it.isNotBlank() }?.let { return it.trim() }
        element.getAttribute("style").split(';').map { it.split(':') }
            .firstOrNull { it.size == 2 && it[0].trim() == "fill" }?.let { return it[1].trim() }
        return element.getAttribute("class").split(Regex("\\s+")).firstNotNullOfOrNull { classes[it] }
    }

    /** `.cls-1{fill:#3c91dc;}.cls-1,.cls-2{stroke-width:0px;}` → {cls-1: #3c91dc}. */
    private fun cssFills(symbol: Element): Map<String, String> {
        val styles = symbol.getElementsByTagName("style")
        val css = (0 until styles.length).joinToString(" ") { styles.item(it).textContent }
        return buildMap {
            Regex("([^{}]+)\\{([^}]*)\\}").findAll(css).forEach { rule ->
                val fill = rule.groupValues[2].split(';').map { it.split(':') }
                    .firstOrNull { it.size == 2 && it[0].trim() == "fill" }?.get(1)?.trim() ?: return@forEach
                rule.groupValues[1].split(',').map { it.trim() }.filter { it.startsWith(".") }
                    .forEach { put(it.removePrefix("."), fill) }
            }
        }
    }

    /** "#3c91dc", "#fff", "white", "black" → "3C91DC" ; null pour "none" ou une couleur inconnue. */
    internal fun color(value: String): String? {
        val v = value.trim().lowercase(Locale.ROOT)
        return when {
            v == "white" -> "FFFFFF"
            v == "black" -> "000000"
            Regex("#[0-9a-f]{6}").matches(v) -> v.drop(1).uppercase(Locale.ROOT)
            Regex("#[0-9a-f]{3}").matches(v) -> v.drop(1).map { "$it$it" }.joinToString("").uppercase(Locale.ROOT)
            else -> null
        }
    }

    /** Décalage d'un `transform` : `translate(x[,y])` ou `matrix(1,0,0,1,x,y)` ; (0, 0) sans transform ; null sinon. */
    internal fun translation(transform: String): Pair<Float, Float>? {
        val t = transform.trim()
        if (t.isEmpty()) return 0f to 0f
        val numbers = Regex("-?[0-9.]+(?:e-?[0-9]+)?").findAll(t.substringAfter('(')).map { it.value.toFloat() }.toList()
        return when {
            t.startsWith("translate") && numbers.isNotEmpty() -> numbers[0] to (numbers.getOrNull(1) ?: 0f)
            t.startsWith("matrix") && numbers.size == 6 &&
                numbers[0] == 1f && numbers[1] == 0f && numbers[2] == 0f && numbers[3] == 1f -> numbers[4] to numbers[5]
            else -> null
        }
    }

    /** Données de chemin SVG d'une forme (les rectangles et polygones sont convertis). */
    private fun pathData(tag: String, element: Element): String? = when (tag) {
        "path" -> element.getAttribute("d").takeIf { it.isNotBlank() }
        "polygon", "polyline" -> {
            val points = element.getAttribute("points").trim().split(Regex("[\\s,]+")).mapNotNull { it.toFloatOrNull() }
            if (points.size < 4) null
            else "M" + points.chunked(2).filter { it.size == 2 }.joinToString(" L") { "${it[0]} ${it[1]}" } +
                if (tag == "polygon") " Z" else ""
        }
        "rect" -> rectPath(element)
        else -> null
    }

    /** Rectangle, coins arrondis compris (`rx`, `ry`), en chemin SVG. */
    private fun rectPath(element: Element): String? {
        fun attr(name: String) = element.getAttribute(name).toFloatOrNull()
        val w = attr("width") ?: return null
        val h = attr("height") ?: return null
        val x = attr("x") ?: 0f
        val y = attr("y") ?: 0f
        val rx = minOf(attr("rx") ?: attr("ry") ?: 0f, w / 2)
        val ry = minOf(attr("ry") ?: rx, h / 2)
        if (rx <= 0f || ry <= 0f) return "M$x $y H${x + w} V${y + h} H$x Z"
        return "M${x + rx} $y H${x + w - rx} A$rx $ry 0 0 1 ${x + w} ${y + ry} V${y + h - ry} " +
            "A$rx $ry 0 0 1 ${x + w - rx} ${y + h} H${x + rx} A$rx $ry 0 0 1 $x ${y + h - ry} V${y + ry} " +
            "A$rx $ry 0 0 1 ${x + rx} $y Z"
    }
}
