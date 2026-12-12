package fr.enorart.planb.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import fr.enorart.planb.designsystem.theme.PlanBTheme

/**
 * Carte « meilleur trajet » / « pars dans ». Fond = rôle `hero` (bleu en clair, orange en sombre),
 * avec le tracé du B en filigrane (motif de marque).
 */
@Composable
fun HeroCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val c = PlanBTheme.colors
    Box(
        modifier
            .fillMaxWidth()
            .clip(PlanBTheme.shapes.hero)
            .background(c.hero),
    ) {
        BWatermark(Modifier.align(Alignment.TopEnd).offset(x = 34.dp, y = (-10).dp).size(170.dp))
        Column(
            Modifier.padding(PlanBTheme.spacing.heroPadding),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            content = content,
        )
    }
}

/** Tracé du B (grille de Fibonacci : boucles r5 et r8, 16 × 26) dessiné en filigrane à 13 %. */
@Composable
private fun BWatermark(modifier: Modifier) {
    val color = PlanBTheme.colors.onHero.copy(alpha = 0.13f)
    Canvas(modifier) {
        val u = size.height / 34f
        val x0 = 4f * u; val y0 = 4f * u
        val path = Path().apply {
            moveTo(x0, y0); lineTo(x0 + 8 * u, y0)
            arcTo(Rect(Offset(x0 + 8 * u, y0 + 5 * u), 5 * u), -90f, 180f, false)
            lineTo(x0, y0 + 10 * u)
            moveTo(x0, y0 + 10 * u); lineTo(x0 + 8 * u, y0 + 10 * u)
            arcTo(Rect(Offset(x0 + 8 * u, y0 + 18 * u), 8 * u), -90f, 180f, false)
            lineTo(x0, y0 + 26 * u)
        }
        drawPath(path, color, style = Stroke(width = 3 * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** Bouton principal de la carte héros (« Suivre ce trajet »). */
@Composable
fun HeroAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = PlanBTheme.spacing.touchTarget),
        shape = PlanBTheme.shapes.pill,
        colors = ButtonDefaults.buttonColors(containerColor = PlanBTheme.colors.action, contentColor = PlanBTheme.colors.onAction),
    ) { Text(text, style = PlanBTheme.typography.bodyStrong) }
}

@Preview(name = "Clair")
@Composable
private fun HeroPreviewLight() = HeroPreview(false)

@Preview(name = "Sombre")
@Composable
private fun HeroPreviewDark() = HeroPreview(true)

@Composable
private fun HeroPreview(dark: Boolean) = PlanBTheme(darkTheme = dark) {
    val c = PlanBTheme.colors
    Box(Modifier.background(c.background).padding(16.dp)) {
        HeroCard {
            Text("MEILLEUR TRAJET", style = PlanBTheme.typography.overline, color = c.onHeroMuted)
            Text("Partir à 22:20", style = PlanBTheme.typography.heroTime, color = c.onHero)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("via", style = PlanBTheme.typography.bodyStrong, color = c.onHero)
                LinePill("13", LineStyle.Known.getValue("13"))
                Text("›", color = c.onHero)
                LinePill("14", LineStyle.Known.getValue("14"))
            }
            Text("Arrivée 22:36 · 16 min · en partie estimé", style = PlanBTheme.typography.detail, color = c.onHeroMuted)
            HeroAction("Suivre ce trajet", onClick = {})
        }
    }
}
