package fr.enorart.planb.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fr.enorart.planb.core.config.autoName
import fr.enorart.planb.core.model.LineIcon
import fr.enorart.planb.core.model.LineVisuals
import fr.enorart.planb.core.model.RouteOption
import fr.enorart.planb.core.model.Segment

/** Logos et couleurs des lignes gardés sur le téléphone, fournis à tous les écrans (`AppContainer.lineVisuals`). */
val LocalLineVisuals = staticCompositionLocalOf { LineVisuals() }

/**
 * Logo officiel d'une ligne, à la hauteur du texte autour (il grandit avec la taille de police du téléphone).
 * Sans logo (CDG VAL, TER, avant le premier téléchargement) : pastille à la couleur de la ligne avec son nom.
 * Annoncé « Ligne H » par TalkBack.
 */
@Composable
fun LineBadge(lineRef: String, label: String, modifier: Modifier = Modifier, height: Dp = badgeHeight()) {
    val visuals = LocalLineVisuals.current
    val icon = visuals.icon(lineRef)
    val vector = remember(icon) { icon?.toImageVector() }
    val description = Modifier.semantics { contentDescription = "Ligne $label" }
    if (vector != null) {
        Image(vector, contentDescription = null, modifier = modifier.then(description).height(height))
    } else {
        LinePill(label, visuals.color(lineRef), height, modifier.then(description))
    }
}

/** Hauteur d'un logo : 1,3 fois la taille du texte courant (en dp, donc proportionnelle à la police choisie). */
@Composable
fun badgeHeight(style: TextStyle = LocalTextStyle.current): Dp = with(LocalDensity.current) { (style.fontSize * 1.3f).toDp() }

/** Pastille de repli : nom de la ligne sur sa couleur (texte blanc ou noir selon le contraste). */
@Composable
private fun LinePill(label: String, color: String?, height: Dp, modifier: Modifier) {
    val background = color?.toColorOrNull() ?: MaterialTheme.colorScheme.surfaceVariant
    val content = when {
        color == null -> MaterialTheme.colorScheme.onSurfaceVariant
        // Le plus lisible des deux (contraste WCAG) : noir sur le gris des TER, blanc sur l'olive de la V.
        contrast(background, Color.Black) >= contrast(background, Color.White) -> Color.Black
        else -> Color.White
    }
    Box(
        modifier.heightIn(min = height).background(background, RoundedCornerShape(4.dp)).padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = content, style = LocalTextStyle.current.copy(fontWeight = FontWeight.Bold), maxLines = 1)
    }
}

/**
 * Titre d'une option : les logos de ses trains, dans l'ordre (« [H] › [RER D] »), qui passent à la ligne si besoin.
 * Une option renommée garde son nom au-dessus des logos.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OptionTitle(option: RouteOption, style: TextStyle, modifier: Modifier = Modifier, prefix: String? = null) {
    val rides = option.segments.filterIsInstance<Segment.Ride>()
    val custom = option.name != option.autoName()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (custom) Text(option.name, style = style)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
            // Les logos se lisent comme le nom de l'option.
            modifier = Modifier.semantics(mergeDescendants = true) {},
        ) {
            prefix?.let { Text(it, style = style) }
            rides.forEachIndexed { i, ride ->
                if (i > 0) Text("›", style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LineBadge(ride.lineRef, ride.lineLabel, height = badgeHeight(style))
            }
        }
    }
}

/** Rapport de contraste WCAG entre deux couleurs (1 à 21). */
private fun contrast(a: Color, b: Color): Float {
    val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
    return (light + 0.05f) / (dark + 0.05f)
}

/** "8D653D" → couleur ; null si illisible. */
fun String.toColorOrNull(): Color? = toLongOrNull(16)?.takeIf { length == 6 }?.let { Color(0xFF000000 or it) }

/** Logo du cache → image vectorielle Compose (null si un chemin est illisible : la pastille le remplace). */
internal fun LineIcon.toImageVector(): ImageVector? = runCatching {
    val builder = ImageVector.Builder(
        defaultWidth = (width / height * 24f).dp,
        defaultHeight = 24.dp,
        viewportWidth = width,
        viewportHeight = height,
    )
    shapes.forEach { shape ->
        builder.addGroup(translationX = shape.dx, translationY = shape.dy)
        builder.addPath(
            pathData = PathParser().parsePathString(shape.pathData).toNodes(),
            fill = SolidColor(shape.fill.toColorOrNull() ?: Color.Black),
            pathFillType = if (shape.evenOdd) PathFillType.EvenOdd else PathFillType.NonZero,
        )
        builder.clearGroup()
    }
    builder.build()
}.getOrNull()
