package fr.enorart.planb.ui

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.toArgb
import fr.enorart.planb.designsystem.theme.PlanBTheme

/**
 * Thème choisi dans Paramètres, dans l'ordre du sélecteur. Par défaut, celui du téléphone. Le widget suit toujours le
 * téléphone : ses couleurs sont lues par l'écran d'accueil, pas par l'application.
 */
enum class ThemeMode(val label: String) {
    LIGHT("Clair"),
    DARK("Sombre"),
    SYSTEM("Système");

    companion object {
        val DEFAULT = SYSTEM

        /** Valeur enregistrée (nom de l'enum) ; absente ou inconnue : [DEFAULT]. */
        fun fromStored(value: String?): ThemeMode = entries.firstOrNull { it.name == value } ?: DEFAULT
    }
}

/** Le thème à afficher est-il sombre ? */
@Composable
fun ThemeMode.isDark(): Boolean = when (this) {
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
}

/**
 * Accorde la fenêtre au thème de l'application quand il diffère du téléphone : icônes de la barre d'état et de la barre
 * de gestes (claires sur fond sombre, sombres sur fond clair) et fond de la fenêtre (`background`). À appeler dans
 * `PlanBTheme`.
 */
@Composable
fun ComponentActivity.ApplyThemeToWindow(dark: Boolean) {
    val background = PlanBTheme.colors.background.toArgb()
    LaunchedEffect(dark, background) {
        val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
        window.setBackgroundDrawable(ColorDrawable(background))
    }
}
