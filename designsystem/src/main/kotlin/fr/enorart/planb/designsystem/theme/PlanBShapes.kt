package fr.enorart.planb.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Immutable
data class PlanBShapes(
    val hero: RoundedCornerShape = RoundedCornerShape(22.dp),
    val card: RoundedCornerShape = RoundedCornerShape(18.dp),
    val segmentTrack: RoundedCornerShape = RoundedCornerShape(14.dp),
    val segment: RoundedCornerShape = RoundedCornerShape(10.dp),
    val pill: RoundedCornerShape = RoundedCornerShape(percent = 50),
    val linePictoSquare: RoundedCornerShape = RoundedCornerShape(6.dp),
    val widget: RoundedCornerShape = RoundedCornerShape(26.dp),
)

/** Espacements. Ne pas inventer d'autres valeurs : en ajouter une ici si besoin. */
@Immutable
data class PlanBSpacing(
    val xxxs: Dp = 2.dp,      // écart entre deux lignes de texte d'un même bloc
    val xxs: Dp = 4.dp,
    val xs: Dp = 6.dp,
    val s: Dp = 8.dp,
    val m: Dp = 10.dp,
    val ml: Dp = 12.dp,       // entre les cartes d'une liste, intérieur d'une carte d'option
    val l: Dp = 14.dp,
    val screen: Dp = 16.dp,   // marge latérale des écrans
    val heroPadding: Dp = 18.dp,
    val xl: Dp = 24.dp,
    /** Zone tactile minimale (accessibilité) */
    val touchTarget: Dp = 44.dp,
)

/** Opacités appliquées à la couleur du contenu autour (`LocalContentColor`). */
@Immutable
data class PlanBOpacity(
    /** Étape passée de la chronologie (picto de ligne atténué). */
    val past: Float = 0.5f,
    /** Séparateur « › » entre les pictos de lignes d'une option. */
    val separator: Float = 0.7f,
)

val LocalPlanBShapes = staticCompositionLocalOf { PlanBShapes() }
val LocalPlanBSpacing = staticCompositionLocalOf { PlanBSpacing() }
