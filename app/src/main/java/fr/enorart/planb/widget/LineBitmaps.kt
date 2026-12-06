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
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Logos des lignes en images, pour le widget : Glance n'affiche que des images, pas les logos vectoriels de
 * l'application. Même tracé que dans l'application (formes du cache `line_visuals.json`) ; sans logo (V, TER, avant le
 * premier téléchargement) : pastille à la couleur de la ligne avec son nom. Petites images gardées en mémoire.
 */
internal object LineBitmaps {

    private val cache = LruCache<String, Bitmap>(64)

    /** Logo de [ref] (ou pastille « [label] ») haut de [heightDp] dp, à la densité de l'écran. */
    fun of(context: Context, visuals: LineVisuals, ref: String, label: String, heightDp: Int): Bitmap {
        val heightPx = (heightDp * context.resources.displayMetrics.density).roundToInt().coerceAtLeast(8)
        val icon = visuals.icon(ref)
        val key = "$ref|$label|$heightPx|${icon.hashCode()}|${visuals.color(ref)}"
        cache.get(key)?.let { return it }
        val bitmap = icon?.let { runCatching { draw(it, heightPx) }.getOrNull() } ?: pill(label, visuals.color(ref), heightPx)
        cache.put(key, bitmap)
        return bitmap
    }

    private fun draw(icon: LineIcon, heightPx: Int): Bitmap {
        val widthPx = ceil(heightPx * icon.width / icon.height).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(widthPx / icon.width, heightPx / icon.height)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        icon.shapes.forEach { shape ->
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
    private fun pill(label: String, color: String?, heightPx: Int): Bitmap {
        val background = parse(color) ?: Color.rgb(0xCC, 0xCC, 0xCC)
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = heightPx * 0.62f
            typeface = Typeface.DEFAULT_BOLD
            // Même règle que dans l'application (meilleur contraste WCAG entre noir et blanc).
            this.color = if (luminance(background) > 0.179f) Color.BLACK else Color.WHITE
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

    /** "8D653D" → couleur Android ; null si illisible. */
    private fun parse(hex: String?): Int? = hex?.takeIf { it.length == 6 }?.toLongOrNull(16)?.let { (0xFF000000 or it).toInt() }

    private fun luminance(color: Int): Float {
        fun channel(c: Int): Float = (c / 255f).let { if (it <= 0.03928f) it / 12.92f else Math.pow(((it + 0.055) / 1.055), 2.4).toFloat() }
        return 0.2126f * channel(Color.red(color)) + 0.7152f * channel(Color.green(color)) + 0.0722f * channel(Color.blue(color))
    }
}
