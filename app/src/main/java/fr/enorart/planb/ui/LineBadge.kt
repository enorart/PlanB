package fr.enorart.planb.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import fr.enorart.planb.core.config.autoName
import fr.enorart.planb.core.model.TransitMode
import fr.enorart.planb.designsystem.component.LinePill
import fr.enorart.planb.designsystem.component.LineShape
import fr.enorart.planb.designsystem.component.LineStyle
import fr.enorart.planb.designsystem.theme.PlanBTheme
import androidx.compose.material3.LocalContentColor
import fr.enorart.planb.core.model.LineVisuals
import fr.enorart.planb.core.model.RouteOption
import fr.enorart.planb.core.model.Segment

/** Logos et couleurs des lignes gardés sur le téléphone, fournis à tous les écrans (`AppContainer.lineVisuals`). */
val LocalLineVisuals = staticCompositionLocalOf { LineVisuals() }

/**
 * Picto d'une ligne ([fr.enorart.planb.designsystem.component.LinePill] : rond métro, carré RER / Transilien, barres
 * tram), à la couleur officielle de la ligne, à la hauteur du texte autour (il grandit avec la taille de police).
 * Ligne inconnue (avant le premier téléchargement des couleurs) : picto neutre. Annoncé « Ligne H » par TalkBack.
 */
@Composable
fun LineBadge(lineRef: String, label: String, modifier: Modifier = Modifier, height: Dp = badgeHeight()) {
    val visuals = LocalLineVisuals.current
    LinePictogram(label, visuals.color(lineRef), visuals.mode(lineRef), modifier, height)
}

/**
 * Picto d'une ligne dont la couleur et le mode sont déjà connus (résultat de recherche de lieu), sans passer par le
 * cache des lignes : même forme, mêmes couleurs et même texte que [LineBadge]. [color] : "RRGGBB".
 */
@Composable
fun LinePictogram(label: String, color: String?, mode: TransitMode?, modifier: Modifier = Modifier, height: Dp = badgeHeight()) {
    LinePill(lineCode(label), lineStyle(color, mode, label), modifier.semantics { contentDescription = "Ligne $label" }, size = height)
}

/** Hauteur d'un picto : 1,3 fois la taille du texte courant (en dp, donc proportionnelle à la police choisie). */
@Composable
fun badgeHeight(style: TextStyle = LocalTextStyle.current): Dp = with(LocalDensity.current) { (style.fontSize * 1.3f).toDp() }

/** Texte du picto : « RER D » → « D », « M14 » → « 14 » ; « H », « T8 », « TER » inchangés. */
internal fun lineCode(label: String): String = when {
    label.startsWith("RER ") -> label.removePrefix("RER ")
    label.length > 1 && label[0] == 'M' && label.drop(1).all(Char::isDigit) -> label.drop(1)
    else -> label
}

/**
 * Style du picto : couleur officielle de la ligne (référentiel IDFM, via Navitia), forme selon le mode, texte noir ou
 * blanc selon le meilleur contraste WCAG (noir sur le gris des TER, blanc sur l'olive de la V). Tram : barres sans
 * fond, texte à la couleur du contenu autour.
 */
@Composable
private fun lineStyle(color: String?, mode: TransitMode?, label: String): LineStyle {
    val shape = when {
        mode == TransitMode.METRO || (mode == null && label.startsWith("M")) -> LineShape.Circle
        mode == TransitMode.TRAM || (mode == null && label.startsWith("T") && label.drop(1).all(Char::isDigit)) -> LineShape.Bars
        else -> LineShape.Square
    }
    val background = color?.toColorOrNull()
        ?: return LineStyle(PlanBTheme.colors.surfaceMuted, PlanBTheme.colors.onSurfaceMuted, shape)
    if (shape == LineShape.Bars) return LineStyle(background, Color.Unspecified, shape)
    val content = if (contrast(background, Color.Black) >= contrast(background, Color.White)) Color.Black else Color.White
    return LineStyle(background, content, shape)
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
    Column(modifier, verticalArrangement = Arrangement.spacedBy(PlanBTheme.spacing.xxs)) {
        if (custom) Text(option.name, style = style)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(PlanBTheme.spacing.xs),
            verticalArrangement = Arrangement.spacedBy(PlanBTheme.spacing.xxs),
            itemVerticalAlignment = Alignment.CenterVertically,
            // Les logos se lisent comme le nom de l'option.
            modifier = Modifier.semantics(mergeDescendants = true) {},
        ) {
            prefix?.let { Text(it, style = style) }
            rides.forEachIndexed { i, ride ->
                // Séparateur atténué, sur une carte comme sur le héros (couleur du contenu autour).
                if (i > 0) Text("›", style = style, color = LocalContentColor.current.copy(alpha = PlanBTheme.opacity.separator))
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
