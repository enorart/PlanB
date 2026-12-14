package fr.enorart.planb.designsystem.theme

import android.content.Context
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color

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
    ProvideThemedResources(darkTheme) {
        CompositionLocalProvider(
            LocalPlanBColors provides colors,
            LocalPlanBTypography provides DefaultPlanBTypography,
            LocalPlanBShapes provides PlanBShapes(),
            LocalPlanBSpacing provides PlanBSpacing(),
        ) {
            MaterialTheme(
                colorScheme = if (darkTheme) QuaiScheme else SignalScheme,
                typography = MaterialTypography,
                content = content,
            )
        }
    }
}

/**
 * Thème choisi dans l'app différent de celui du téléphone : les ressources (`@color/planb_*` du logotype, du B…) sont
 * lues avec le même mode clair / sombre que les jetons, sinon elles suivraient le téléphone.
 */
@Composable
private fun ProvideThemedResources(darkTheme: Boolean, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val themed = remember(context, configuration, darkTheme) { context.withNightMode(configuration, darkTheme) }
    CompositionLocalProvider(
        LocalContext provides themed.context,
        LocalConfiguration provides themed.configuration,
        LocalResources provides themed.context.resources,
        content = content,
    )
}

/**
 * À appeler dans le contenu d'une fenêtre à part (tiroir, dialogue) : Compose y redonne le contexte de la fenêtre,
 * qui suit le mode du téléphone. Réapplique le mode du thème Plan B en cours (lu sur ses couleurs).
 */
@Composable
internal fun PlanBWindowResources(content: @Composable () -> Unit) =
    ProvideThemedResources(darkTheme = LocalPlanBColors.current === QuaiColors, content = content)

private class ThemedContext(val context: Context, val configuration: Configuration)

/** Le contexte inchangé s'il est déjà dans le bon mode ; sinon une enveloppe dont la configuration force ce mode. */
private fun Context.withNightMode(configuration: Configuration, dark: Boolean): ThemedContext {
    val night = if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
    if (configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == night) return ThemedContext(this, configuration)
    val forced = Configuration(configuration).apply {
        uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or night
    }
    // Enveloppe (pas createConfigurationContext) : l'activité reste accessible en remontant les ContextWrapper.
    val wrapper = ContextThemeWrapper(this, 0).apply { applyOverrideConfiguration(forced) }
    return ThemedContext(wrapper, forced)
}

/**
 * ColorScheme Material 3 dérivé des rôles Plan B : tous les rôles sont remplis, aucun violet Material par défaut.
 * Correspondance documentée dans docs/design-system.md (§ 3, « Composants Material 3 »).
 * - primary : bleu héros en clair, pervenche en sombre (l'orange reste réservé au plan B et à l'action principale) ;
 * - secondary / tertiary : couleur de correspondance ; containers : `tonal` et badge Plan B ;
 * - toutes les surfaces de conteneurs (cartes, barre de navigation, feuilles, dialogues) = `surface`.
 */
private fun materialScheme(c: PlanBColors): ColorScheme {
    val accent = if (c.isDark) PlanBPalette.Periwinkle else c.hero
    val onAccent = if (c.isDark) PlanBPalette.NavyDeep else c.onHero
    val onTransfer = if (c.isDark) PlanBPalette.NavyDeep else Color.White
    val scheme = if (c.isDark) darkColorScheme() else lightColorScheme()
    return scheme.copy(
        primary = accent, onPrimary = onAccent,
        primaryContainer = c.tonal, onPrimaryContainer = c.onTonal,
        inversePrimary = if (c.isDark) PlanBPalette.BlueStrong else PlanBPalette.Periwinkle,
        secondary = c.transfer, onSecondary = onTransfer,
        secondaryContainer = c.tonal, onSecondaryContainer = c.onTonal,
        tertiary = c.transfer, onTertiary = onTransfer,
        tertiaryContainer = c.planBBadge, onTertiaryContainer = c.onPlanBBadge,
        error = c.danger, onError = c.onDanger,
        errorContainer = c.dangerContainer, onErrorContainer = c.onDangerContainer,
        background = c.background, onBackground = c.onSurface,
        surface = c.surface, onSurface = c.onSurface,
        surfaceVariant = c.surfaceMuted, onSurfaceVariant = c.onSurfaceMuted,
        surfaceTint = accent,
        surfaceBright = c.surface, surfaceDim = c.surfaceMuted,
        surfaceContainerLowest = c.surface, surfaceContainerLow = c.surface, surfaceContainer = c.surface,
        surfaceContainerHigh = c.surface, surfaceContainerHighest = c.surface,
        inverseSurface = c.onSurface, inverseOnSurface = c.background,
        outline = c.outline, outlineVariant = c.outlineSoft,
    )
}

private val SignalScheme = materialScheme(SignalColors)
private val QuaiScheme = materialScheme(QuaiColors)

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
    val opacity: PlanBOpacity
        @Composable @ReadOnlyComposable get() = DefaultPlanBOpacity
}

private val DefaultPlanBOpacity = PlanBOpacity()
