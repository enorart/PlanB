package fr.enorart.planb.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Palette de marque Plan B. Ces valeurs ne s'utilisent jamais directement dans l'UI :
 * on passe par les rôles de [PlanBColors] (via `PlanBTheme.colors`).
 */
object PlanBPalette {
    // Marque
    val Blue = Color(0xFF3B4FD8)        // bleu du logo, carte héros (clair)
    val BlueStrong = Color(0xFF2A3AB8)  // liens, textes sur bleu clair
    val Navy = Color(0xFF151935)        // texte principal (clair)
    val NavyDeep = Color(0xFF141833)    // texte sur orange
    val Orange = Color(0xFFFF6B35)      // plan B, action principale
    val OrangeDeep = Color(0xFFE4521C)  // orange lisible en petit sur fond clair
    val Yellow = Color(0xFFFFC23D)      // station d'arrivée
    val Periwinkle = Color(0xFF9FAAFF)  // bleu lisible sur fond sombre (correspondance, accent du mode Quai)

    // Erreur, suppression, « impossible » (rouges de base Material 3, contrastes vérifiés)
    val Red = Color(0xFFBA1A1A)
    val RedContainer = Color(0xFFFFDAD6)
    val RedDeep = Color(0xFF410002)
    val RedLight = Color(0xFFFFB4AB)
    val RedNight = Color(0xFF690005)
    val RedNightContainer = Color(0xFF93000A)

    // Neutres clairs
    val Mist = Color(0xFFF3F4F9)
    val Cloud = Color(0xFFFFFFFF)
    val Fog = Color(0xFFE4E7F3)
    val Haze = Color(0xFFE2E6FB)
    val Line = Color(0xFFDADDEA)
    val LineSoft = Color(0xFFE3E5EF)
    val Slate = Color(0xFF555B7A)

    // Neutres sombres
    val Night = Color(0xFF0E1230)
    val NightSurface = Color(0xFF171C42)
    val NightRaised = Color(0xFF1A2048)
    val NightLine = Color(0xFF343C78)
    val NightLineSoft = Color(0xFF262D60)
    val NightChip = Color(0xFF2B3370)
    val Moon = Color(0xFFEEF0FA)
    val MoonMuted = Color(0xFFA3A9CC)
}

/**
 * Rôles de couleur. Toute l'UI s'écrit avec ces noms ; le mode clair (Signal)
 * et le mode sombre (Quai) ne diffèrent que par les valeurs.
 */
@Immutable
data class PlanBColors(
    val background: Color,
    val surface: Color,           // cartes d'options, barre de navigation
    val surfaceMuted: Color,      // fond du sélecteur Aller / Retour
    val onSurface: Color,         // texte principal
    val onSurfaceMuted: Color,    // texte secondaire (≥ 4,5:1 sur background)
    val outline: Color,           // bord des chips
    val outlineSoft: Color,       // bord des cartes, séparateurs

    val hero: Color,              // carte « meilleur trajet » / « pars dans »
    val onHero: Color,
    val onHeroMuted: Color,

    val action: Color,            // bouton principal (« Suivre ce trajet »)
    val onAction: Color,
    val tonal: Color,             // bouton secondaire (« Rafraîchir »), élément actif
    val onTonal: Color,
    val link: Color,

    val segmentSelected: Color,
    val onSegmentSelected: Color,

    val planBBadge: Color,        // badge « Plan B » devant l'horaire de secours
    val onPlanBBadge: Color,

    val onTime: Color,            // « à l'heure »
    val onTimeContainer: Color,
    val late: Color,              // « 3 min de retard »
    val lateContainer: Color,
    val warning: Color,           // icône info trafic
    val warningContainer: Color,  // bandeau de perturbation (hors interruption)
    val onWarningContainer: Color,
    val danger: Color,            // erreur, suppression, « impossible »
    val onDanger: Color,
    val dangerContainer: Color,   // bandeau d'erreur
    val onDangerContainer: Color,

    val walk: Color,              // pointillés de marche dans la chronologie
    val transfer: Color,          // correspondance
    val arrival: Color,           // station d'arrivée
    val isDark: Boolean,
)

val SignalColors = PlanBColors(
    background = PlanBPalette.Mist,
    surface = PlanBPalette.Cloud,
    surfaceMuted = PlanBPalette.Fog,
    onSurface = PlanBPalette.Navy,
    onSurfaceMuted = PlanBPalette.Slate,
    outline = PlanBPalette.Line,
    outlineSoft = PlanBPalette.LineSoft,
    hero = PlanBPalette.Blue,
    onHero = Color.White,
    onHeroMuted = Color(0xFFD9DEFF),
    action = PlanBPalette.Orange,
    onAction = PlanBPalette.Navy,
    tonal = PlanBPalette.Haze,
    onTonal = PlanBPalette.BlueStrong,
    link = PlanBPalette.BlueStrong,
    segmentSelected = PlanBPalette.Cloud,
    onSegmentSelected = PlanBPalette.BlueStrong,
    planBBadge = Color(0xFFECEEFB),
    onPlanBBadge = Color(0xFF1D2770),
    onTime = Color(0xFF14703C),
    onTimeContainer = Color(0xFFE3F6EA),
    late = Color(0xFF9A4A00),
    lateContainer = Color(0xFFFFE9D9),
    warning = PlanBPalette.OrangeDeep,
    warningContainer = Color(0xFFFFE9D9),
    onWarningContainer = Color(0xFF6B3300),
    danger = PlanBPalette.Red,
    onDanger = Color.White,
    dangerContainer = PlanBPalette.RedContainer,
    onDangerContainer = PlanBPalette.RedDeep,
    walk = Color(0xFF9AA0BD),
    transfer = PlanBPalette.BlueStrong,
    arrival = PlanBPalette.Orange,
    isDark = false,
)

val QuaiColors = PlanBColors(
    background = PlanBPalette.Night,
    surface = PlanBPalette.NightSurface,
    surfaceMuted = PlanBPalette.NightRaised,
    onSurface = PlanBPalette.Moon,
    onSurfaceMuted = PlanBPalette.MoonMuted,
    outline = PlanBPalette.NightLine,
    outlineSoft = PlanBPalette.NightLineSoft,
    hero = PlanBPalette.Orange,
    onHero = PlanBPalette.NavyDeep,
    onHeroMuted = Color(0xFF3A1E10),
    action = PlanBPalette.NavyDeep,
    onAction = Color.White,
    tonal = Color(0xFF252D63),
    onTonal = PlanBPalette.Moon,
    link = PlanBPalette.Periwinkle,   // pas d'orange : réservé au plan B et à l'action principale
    segmentSelected = PlanBPalette.Orange,
    onSegmentSelected = PlanBPalette.NavyDeep,
    planBBadge = Color(0xFF262E66),
    onPlanBBadge = Color.White,
    onTime = Color(0xFF5BD48C),
    onTimeContainer = PlanBPalette.NavyDeep,
    late = Color(0xFFFFB870),
    lateContainer = PlanBPalette.NavyDeep,
    warning = Color(0xFFFF9A6E),
    warningContainer = Color(0xFF4A2810),
    onWarningContainer = Color(0xFFFFDCC2),
    danger = PlanBPalette.RedLight,
    onDanger = PlanBPalette.RedNight,
    dangerContainer = PlanBPalette.RedNightContainer,
    onDangerContainer = PlanBPalette.RedContainer,
    walk = Color(0xFF5C648F),
    transfer = PlanBPalette.Periwinkle,
    arrival = PlanBPalette.Orange,
    isDark = true,
)

val LocalPlanBColors = staticCompositionLocalOf { SignalColors }
