package fr.enorart.planb.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import fr.enorart.planb.designsystem.R

/** Figtree, police variable (res/font/figtree.ttf, licence SIL OFL 1.1). */
@OptIn(ExperimentalTextApi::class)
private fun figtree(weight: Int) = Font(
    resId = R.font.figtree,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

val Figtree = FontFamily(figtree(400), figtree(500), figtree(600), figtree(700), figtree(800))

/** Chiffres à chasse fixe : les heures ne « sautent » pas pendant un décompte. */
private const val TABULAR = "tnum"

@Immutable
data class PlanBTypography(
    /** « Partir à 22:20 », « Pars dans 8 min » */
    val heroTime: TextStyle,
    /** Titre d'écran : « Trajet en cours », « Mes trajets » */
    val screenTitle: TextStyle,
    /** Heure d'une option : « 22:24 » */
    val optionTime: TextStyle,
    /** Texte courant : « arrivée 22:52 · 28 min », boutons */
    val body: TextStyle,
    val bodyStrong: TextStyle,
    /** Détails de la chronologie, horodatage de mise à jour */
    val detail: TextStyle,
    /** Surtitres : « MEILLEUR TRAJET », « AUTRES OPTIONS » */
    val overline: TextStyle,
    /** Badges, pictos de lignes */
    val badge: TextStyle,
    /** Puces d'action : « Info trafic (2) » */
    val chip: TextStyle,
    /** Sous-titre compact d'une ligne de liste : « 19e arrondissement · Paris 75019 » */
    val caption: TextStyle,
    /** Libellé d'un onglet de la barre de navigation : « Départs » (700 actif, 600 sinon) */
    val navLabel: TextStyle,
)

val DefaultPlanBTypography = PlanBTypography(
    heroTime = TextStyle(fontFamily = Figtree, fontWeight = FontWeight.ExtraBold, fontSize = 36.sp, lineHeight = 40.sp, letterSpacing = (-0.03).em, fontFeatureSettings = TABULAR),
    screenTitle = TextStyle(fontFamily = Figtree, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.02).em),
    optionTime = TextStyle(fontFamily = Figtree, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp, lineHeight = 28.sp, letterSpacing = (-0.02).em, fontFeatureSettings = TABULAR),
    body = TextStyle(fontFamily = Figtree, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 20.sp, fontFeatureSettings = TABULAR),
    bodyStrong = TextStyle(fontFamily = Figtree, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 20.sp, fontFeatureSettings = TABULAR),
    detail = TextStyle(fontFamily = Figtree, fontWeight = FontWeight.Normal, fontSize = 13.5.sp, lineHeight = 18.sp, fontFeatureSettings = TABULAR),
    overline = TextStyle(fontFamily = Figtree, fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 16.sp, letterSpacing = 0.06.em),
    badge = TextStyle(fontFamily = Figtree, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp, lineHeight = 14.sp),
    chip = TextStyle(fontFamily = Figtree, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp, fontFeatureSettings = TABULAR),
    caption = TextStyle(fontFamily = Figtree, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 15.sp, fontFeatureSettings = TABULAR),
    navLabel = TextStyle(fontFamily = Figtree, fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 16.sp),
)

/**
 * Typographie Material 3 en Figtree : les composants Material (boutons, champs, dialogues…) et les styles
 * `MaterialTheme.typography.*` encore utilisés par les écrans prennent la police du design system.
 * Tailles et graisses Material inchangées (aucun changement de mise en page). Les écrans migrés utilisent
 * [PlanBTypography].
 */
internal val MaterialTypography: Typography = Typography().let { t ->
    Typography(
        displayLarge = t.displayLarge.copy(fontFamily = Figtree),
        displayMedium = t.displayMedium.copy(fontFamily = Figtree),
        displaySmall = t.displaySmall.copy(fontFamily = Figtree),
        headlineLarge = t.headlineLarge.copy(fontFamily = Figtree),
        headlineMedium = t.headlineMedium.copy(fontFamily = Figtree),
        headlineSmall = t.headlineSmall.copy(fontFamily = Figtree),
        titleLarge = t.titleLarge.copy(fontFamily = Figtree),
        titleMedium = t.titleMedium.copy(fontFamily = Figtree),
        titleSmall = t.titleSmall.copy(fontFamily = Figtree),
        bodyLarge = t.bodyLarge.copy(fontFamily = Figtree),
        bodyMedium = t.bodyMedium.copy(fontFamily = Figtree),
        bodySmall = t.bodySmall.copy(fontFamily = Figtree),
        labelLarge = t.labelLarge.copy(fontFamily = Figtree),
        labelMedium = t.labelMedium.copy(fontFamily = Figtree),
        labelSmall = t.labelSmall.copy(fontFamily = Figtree),
    )
}

val LocalPlanBTypography = staticCompositionLocalOf { DefaultPlanBTypography }
