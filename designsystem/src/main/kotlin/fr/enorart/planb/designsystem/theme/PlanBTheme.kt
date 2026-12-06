package fr.enorart.planb.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable

/**
 * Thème de l'application. À placer une seule fois, à la racine (MainActivity).
 *
 * Usage dans un écran :
 *   Text("Partir à 22:20", style = PlanBTheme.typography.heroTime, color = PlanBTheme.colors.onHero)
 *
 * Les composants Material 3 standards (TextField, Dialog, Switch…) reçoivent aussi
 * un ColorScheme dérivé des mêmes rôles, pour rester cohérents sans code spécifique.
 */
@Composable
fun PlanBTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) QuaiColors else SignalColors
    val scheme = if (darkTheme) {
        darkColorScheme(
            primary = colors.hero, onPrimary = colors.onHero,
            primaryContainer = colors.tonal, onPrimaryContainer = colors.onTonal,
            secondary = colors.link, tertiary = colors.arrival,
            background = colors.background, onBackground = colors.onSurface,
            surface = colors.surface, onSurface = colors.onSurface,
            surfaceVariant = colors.surfaceMuted, onSurfaceVariant = colors.onSurfaceMuted,
            outline = colors.outline, outlineVariant = colors.outlineSoft,
        )
    } else {
        lightColorScheme(
            primary = colors.hero, onPrimary = colors.onHero,
            primaryContainer = colors.tonal, onPrimaryContainer = colors.onTonal,
            secondary = colors.link, tertiary = colors.arrival,
            background = colors.background, onBackground = colors.onSurface,
            surface = colors.surface, onSurface = colors.onSurface,
            surfaceVariant = colors.surfaceMuted, onSurfaceVariant = colors.onSurfaceMuted,
            outline = colors.outline, outlineVariant = colors.outlineSoft,
        )
    }
    CompositionLocalProvider(
        LocalPlanBColors provides colors,
        LocalPlanBTypography provides DefaultPlanBTypography,
        LocalPlanBShapes provides PlanBShapes(),
        LocalPlanBSpacing provides PlanBSpacing(),
    ) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

/** Point d'accès unique aux jetons : PlanBTheme.colors, .typography, .shapes, .spacing */
object PlanBTheme {
    val colors: PlanBColors
        @Composable @ReadOnlyComposable get() = LocalPlanBColors.current
    val typography: PlanBTypography
        @Composable @ReadOnlyComposable get() = LocalPlanBTypography.current
    val shapes: PlanBShapes
        @Composable @ReadOnlyComposable get() = LocalPlanBShapes.current
    val spacing: PlanBSpacing
        @Composable @ReadOnlyComposable get() = LocalPlanBSpacing.current
}
