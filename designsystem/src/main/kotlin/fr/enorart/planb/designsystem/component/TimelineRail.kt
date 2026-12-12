package fr.enorart.planb.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fr.enorart.planb.designsystem.theme.PlanBTheme

/** Ce qui relie une étape de la chronologie à la suivante. */
enum class RailLink {
    /** Train : barre pleine à la couleur de la ligne. */
    Line,
    /** Marche, correspondance, attente : pointillés. */
    Dots,
    /** Dernière étape (arrivée) : rond seul. */
    None,
}

/** Dimensions de la chronologie (accueil, trajet en cours). */
object TimelineDefaults {
    /** Largeur du rail. */
    val RailWidth: Dp = 24.dp
    /** Largeur minimale de la colonne d'heure (élargie si « 00:00 » n'y tient pas, en grande police). */
    val TimeColumnMinWidth: Dp = 52.dp
    internal val RingRadius = 5.dp
    internal val RingStroke = 2.5.dp
    internal val LineWidth = 6.dp
    internal val DotRadius = 2.dp
    internal val DotSpacing = 7.dp
}

/**
 * Rail vertical d'une étape, façon Google Maps : un rond creux à la hauteur de la première ligne de texte, puis
 * jusqu'au rond suivant une barre ([RailLink.Line], couleur de la ligne) ou des pointillés ([RailLink.Dots]).
 * [gapBelow] : espace laissé par la liste sous l'étape, que le trait franchit pour rester continu.
 */
@Composable
fun TimelineRail(
    link: RailLink,
    lineColor: Color,
    dotColor: Color,
    ringColor: Color,
    firstLineHeight: Dp,
    gapBelow: Dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier.width(TimelineDefaults.RailWidth).fillMaxHeight()) {
        val cx = size.width / 2
        val cy = firstLineHeight.toPx() / 2
        val radius = TimelineDefaults.RingRadius.toPx()
        val start = cy + radius
        // Jusqu'au haut du rond de l'étape suivante (même position dans sa ligne), espace entre les lignes compris.
        val end = size.height + gapBelow.toPx() + cy - radius
        when (link) {
            RailLink.Line -> drawLine(lineColor, Offset(cx, start), Offset(cx, end), strokeWidth = TimelineDefaults.LineWidth.toPx())
            RailLink.Dots -> {
                val spacing = TimelineDefaults.DotSpacing.toPx()
                var y = start + spacing / 2
                while (y < end - 1.dp.toPx()) {
                    drawCircle(dotColor, radius = TimelineDefaults.DotRadius.toPx(), center = Offset(cx, y))
                    y += spacing
                }
            }
            RailLink.None -> Unit
        }
        drawCircle(ringColor, radius = radius, center = Offset(cx, cy), style = Stroke(width = TimelineDefaults.RingStroke.toPx()))
    }
}

@Preview(name = "Clair")
@Composable
private fun TimelineRailPreviewLight() = TimelineRailPreview(false)

@Preview(name = "Sombre")
@Composable
private fun TimelineRailPreviewDark() = TimelineRailPreview(true)

@Composable
private fun TimelineRailPreview(dark: Boolean) = PlanBTheme(darkTheme = dark) {
    val c = PlanBTheme.colors
    val t = PlanBTheme.typography
    val first = with(LocalDensity.current) { t.body.lineHeight.toDp() }
    val gap = PlanBTheme.spacing.s
    val steps = listOf(
        Triple("18:21", "Marche · 5 min", RailLink.Dots),
        Triple("18:26", "13 · 7 min", RailLink.Line),
        Triple("18:33", "Correspondance · 4 min", RailLink.Dots),
        Triple("18:37", "Arrivée", RailLink.None),
    )
    Column(Modifier.background(c.background).padding(PlanBTheme.spacing.screen)) {
        steps.forEach { (time, title, link) ->
            Row(Modifier.height(IntrinsicSize.Min).padding(bottom = gap)) {
                Text(time, style = t.bodyStrong, color = c.onSurface, modifier = Modifier.width(TimelineDefaults.TimeColumnMinWidth))
                TimelineRail(
                    link,
                    lineColor = LineStyle.Known.getValue("13").background,
                    dotColor = c.walk,
                    ringColor = if (link == RailLink.None) c.arrival else c.onSurface,
                    firstLineHeight = first,
                    gapBelow = gap,
                )
                Text(title, style = t.body, color = c.onSurface, modifier = Modifier.padding(start = PlanBTheme.spacing.xxs))
            }
        }
    }
}
