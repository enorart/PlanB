package fr.enorart.planb.designsystem.widget

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.enorart.planb.designsystem.theme.PlanBSpacing

/**
 * Jetons des widgets d'écran d'accueil (Glance / RemoteViews), qui ne peuvent pas utiliser `PlanBTheme`
 * (`docs/design-system.md` §8). Couleurs : ressources `@color/planb_*` (elles basculent seules en sombre).
 * Police système : gras pour l'heure seulement.
 */
object PlanBWidgetTokens {

    /** Tailles de texte. */
    object Text {
        /** « 08:12 » : heure de départ, widget de 2 rangées ou plus. */
        val time: TextUnit = 34.sp
        /** « 08:12 » : heure de départ, widget d'une rangée. */
        val timeCompact: TextUnit = 28.sp
        /** « Aller », « Autres options ». */
        val title: TextUnit = 13.sp
        /** « Partir à », « Arrivée 08:41 », compte à rebours. */
        val body: TextUnit = 14.sp
        /** Détails : durée, Plan B, heure des données. */
        val caption: TextUnit = 12.sp
    }

    private val spacing = PlanBSpacing()

    /** Rayon du fond : même valeur que `PlanBShapes.widget` (Glance prend un `Dp`, pas une forme). */
    val radius: Dp = 26.dp
    /** Marges intérieures du widget. */
    val paddingHorizontal: Dp = spacing.l
    val paddingVertical: Dp = spacing.m
    /** Écarts : entre deux lignes d'un bloc, entre deux blocs, entre l'heure et le compte à rebours. */
    val gapLine: Dp = spacing.xxxs
    val gapBlock: Dp = spacing.xxs
    val gapInline: Dp = spacing.s

    /** Hauteur des logos de lignes : option conseillée, puis autres options et suivi. */
    val logo: Dp = 18.dp
    val logoSmall: Dp = 15.dp
    /** Icône ↻. */
    val refreshIcon: Dp = 22.dp
}
