package fr.enorart.planb.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.LruCache
import androidx.core.graphics.PathParser
import fr.enorart.planb.core.model.LineIcon
import fr.enorart.planb.core.model.LineVisuals
import fr.enorart.planb.core.model.TransitMode
import fr.enorart.planb.designsystem.R as DsR
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Logos des lignes en images, pour le widget : Glance n'affiche que des images, pas les logos vectoriels de
 * l'application. Même tracé que dans l'application (formes du cache `line_visuals.json`) ; sans logo (V, TER, avant le
 * premier téléchargement) : pastille à la couleur de la ligne avec son nom. Petites images gardées en mémoire.
 */
internal object LineBitmaps {

    private val cache = LruCache<String, Bitmap>(64)

    /**
     * Partie d'un logo à dessiner : tout ([ALL]) ; ou, pour un tram (barres sans fond, texte noir), les formes en
     * couleur ([COLOR]) et le texte seul ([INK]), que le widget teinte à la couleur du texte (lisible en sombre).
     */
    enum class Part { ALL, COLOR, INK }

    /** Logo de tram avec un texte sombre : à dessiner en deux parties ([Part.COLOR] + [Part.INK] teinté). */
    fun hasInk(visuals: LineVisuals, ref: String): Boolean =
        visuals.mode(ref) == TransitMode.TRAM && visuals.icon(ref)?.let(::inkFill) != null

    /** Logo de [ref] (ou pastille « [label] ») haut de [heightDp] dp, à la densité de l'écran. */
    fun of(context: Context, visuals: LineVisuals, ref: String, label: String, heightDp: Int, part: Part = Part.ALL): Bitmap {
        val heightPx = (heightDp * context.resources.displayMetrics.density).roundToInt().coerceAtLeast(8)
        val icon = visuals.icon(ref)
        // Couleur inconnue : pastille aux couleurs neutres du design system (clair ou sombre, d'où la clé).
        val fallback = Fallback(context.getColor(DsR.color.planb_surface_muted), context.getColor(DsR.color.planb_on_surface_muted))
        val key = "$ref|$label|$heightPx|${icon.hashCode()}|${visuals.color(ref) ?: fallback}|$part"
        cache.get(key)?.let { return it }
        val bitmap = icon?.let { runCatching { draw(it, heightPx, part, inkFill(it)) }.getOrNull() } ?: pill(label, visuals.color(ref), heightPx, fallback)
        cache.put(key, bitmap)
        return bitmap
    }

    private fun draw(icon: LineIcon, heightPx: Int, part: Part, ink: String?): Bitmap {
        val widthPx = ceil(heightPx * icon.width / icon.height).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(widthPx / icon.width, heightPx / icon.height)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        icon.shapes.filter { shape ->
            when (part) {
                Part.ALL -> true
                Part.COLOR -> shape.fill != ink
                Part.INK -> shape.fill == ink
            }
        }.forEach { shape ->
            val path: Path = PathParser.createPathFromPathData(shape.pathData)
            path.fillType = if (shape.evenOdd) Path.FillType.EVEN_ODD else Path.FillType.WINDING
            paint.color = parse(shape.fill) ?: Color.BLACK
            canvas.save()
            canvas.translate(shape.dx, shape.dy)
            canvas.drawPath(path, paint)
            canvas.restore()
        }
        return bitmap
    }

    /** Pastille de repli : nom de la ligne, en gras, sur sa couleur (texte noir ou blanc selon le contraste). */
    /** Couleurs d'une pastille sans couleur de ligne connue (`planb_surface_muted` / `planb_on_surface_muted`). */
    private data class Fallback(val background: Int, val text: Int)

    private fun pill(label: String, color: String?, heightPx: Int, fallback: Fallback): Bitmap {
        val lineColor = parse(color)
        val background = lineColor ?: fallback.background
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = heightPx * 0.62f
            typeface = Typeface.DEFAULT_BOLD
            // Même règle que dans l'application (meilleur contraste WCAG entre noir et blanc).
            this.color = when {
                lineColor == null -> fallback.text
                luminance(background) > 0.179f -> Color.BLACK
                else -> Color.WHITE
            }
        }
        val padding = heightPx * 0.25f
        val widthPx = ceil(text.measureText(label) + 2 * padding).toInt()
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val radius = heightPx * 0.18f
        canvas.drawRoundRect(RectF(0f, 0f, widthPx.toFloat(), heightPx.toFloat()), radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = background })
        val baseline = heightPx / 2f - (text.descent() + text.ascent()) / 2f
        canvas.drawText(label, padding, baseline, text)
        return bitmap
    }

    /**
     * Couleur du texte d'un logo à deux couleurs ou plus : la plus sombre, si elle est presque noire (bleu nuit
     * « 25303B » des trams IDFM, « 000000 » du T14). Null sinon.
     */
    private fun inkFill(icon: LineIcon): String? {
        val fills = icon.shapes.map { it.fill }.distinct()
        if (fills.size < 2) return null
        val darkest = fills.minByOrNull { fill -> parse(fill)?.let(::luminance) ?: 1f } ?: return null
        return darkest.takeIf { fill -> (parse(fill)?.let(::luminance) ?: 1f) < INK_LUMINANCE }
    }

    /** Au-dessous : couleur de texte (25303B ≈ 0,03) ; au-dessus, couleur de ligne (violet du T5 ≈ 0,07). */
    private const val INK_LUMINANCE = 0.05f

    /** "8D653D" → couleur Android ; null si illisible. */
    private fun parse(hex: String?): Int? = hex?.takeIf { it.length == 6 }?.toLongOrNull(16)?.let { (0xFF000000 or it).toInt() }

    private fun luminance(color: Int): Float {
        fun channel(c: Int): Float = (c / 255f).let { if (it <= 0.03928f) it / 12.92f else Math.pow(((it + 0.055) / 1.055), 2.4).toFloat() }
        return 0.2126f * channel(Color.red(color)) + 0.7152f * channel(Color.green(color)) + 0.0722f * channel(Color.blue(color))
    }
}
