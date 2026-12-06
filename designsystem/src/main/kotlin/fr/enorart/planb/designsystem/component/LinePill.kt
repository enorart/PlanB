package fr.enorart.planb.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.enorart.planb.designsystem.theme.PlanBTheme

/** Forme du picto selon le mode, comme sur la signalétique IDFM. */
enum class LineShape { Circle /* métro */, Square /* RER, Transilien */, Bars /* tramway */ }

/**
 * Couleurs officielles d'une ligne. Source de vérité : le référentiel des lignes IDFM
 * (champs colourweb_hexa / textcolourweb_hexa). [Known] n'est qu'un repli pour les maquettes.
 */
data class LineStyle(val background: Color, val content: Color, val shape: LineShape) {
    companion object {
        val Known = mapOf(
            "13" to LineStyle(Color(0xFF6EC4E8), Color(0xFF0B1F2A), LineShape.Circle),
            "14" to LineStyle(Color(0xFF62259D), Color.White, LineShape.Circle),
            "E" to LineStyle(Color(0xFFC04191), Color.White, LineShape.Square),
            "D" to LineStyle(Color(0xFF00814F), Color.White, LineShape.Square),
            "H" to LineStyle(Color(0xFF8D5E2A), Color.White, LineShape.Square),
            "T8" to LineStyle(Color(0xFF837902), Color.Unspecified, LineShape.Bars),
        )
    }
}

/**
 * Picto de ligne. Les couleurs de lignes ne sont JAMAIS modifiées par le thème.
 * @param code « 13 », « RER D » → passer « D », etc.
 */
@Composable
fun LinePill(code: String, style: LineStyle, modifier: Modifier = Modifier, size: Dp = 24.dp) {
    // Tram (barres, sans fond) : le texte prend la couleur du contenu autour (lisible sur une carte comme sur le héros).
    val textColor = if (style.content == Color.Unspecified) LocalContentColor.current else style.content
    val base = modifier
        .height(size)
        .defaultMinSize(minWidth = size)
        .semantics { contentDescription = "Ligne $code" }
    val shaped = when (style.shape) {
        LineShape.Circle -> base.background(style.background, CircleShape)
        LineShape.Square -> base.background(style.background, PlanBTheme.shapes.linePictoSquare)
        LineShape.Bars -> base.drawBehind {
            val w = 3.dp.toPx()
            drawLine(style.background, Offset(0f, w / 2), Offset(this.size.width, w / 2), w)
            drawLine(style.background, Offset(0f, this.size.height - w / 2), Offset(this.size.width, this.size.height - w / 2), w)
        }
    }
    Box(shaped.padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
        Text(code, style = PlanBTheme.typography.badge.copy(fontSize = 13.sp), color = textColor)
    }
}

@Preview
@Composable
private fun LinePillPreview() = PlanBTheme {
    androidx.compose.foundation.layout.Row(
        Modifier.background(PlanBTheme.colors.background).padding(12.dp),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
    ) {
        LineStyle.Known.forEach { (code, style) -> LinePill(code, style) }
    }
}
