package fr.enorart.planb.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import fr.enorart.planb.designsystem.theme.PlanBTheme

/** Fond d'écran Plan B pour les aperçus (clair ou sombre). */
@Composable
internal fun PlanBPreviewSurface(dark: Boolean, content: @Composable ColumnScope.() -> Unit) = PlanBTheme(darkTheme = dark) {
    val c = PlanBTheme.colors
    CompositionLocalProvider(LocalContentColor provides c.onSurface) {
        Column(
            Modifier.background(c.background).padding(PlanBTheme.spacing.screen),
            verticalArrangement = Arrangement.spacedBy(PlanBTheme.spacing.ml),
            content = content,
        )
    }
}
