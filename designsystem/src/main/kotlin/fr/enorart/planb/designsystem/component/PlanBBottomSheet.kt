package fr.enorart.planb.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.remember
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import fr.enorart.planb.designsystem.theme.PlanBTheme
import fr.enorart.planb.designsystem.theme.PlanBWindowResources

/**
 * Tiroir du bas Plan B : fond `surface`, angles du haut au rayon `hero`, poignée `outline`, titre `screenTitle`.
 * Le contenu défile, avec la marge d'écran sur les côtés et `spacing.xl` en bas (au-dessus de la barre de gestes).
 * [spacing] : écart entre les éléments du contenu. [footer] : actions fixées en bas, hors défilement (ex. « Annuler » /
 * « Valider »), espacées de `spacing.ml`. Le tiroir remonte au-dessus du clavier.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanBBottomSheet(
    onDismiss: () -> Unit,
    title: String?,
    modifier: Modifier = Modifier,
    skipPartiallyExpanded: Boolean = false,
    spacing: Dp = PlanBTheme.spacing.ml,
    footer: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = PlanBTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = skipPartiallyExpanded),
        containerColor = c.surface,
        contentColor = c.onSurface,
        shape = PlanBTheme.shapes.hero.copy(bottomStart = CornerSize(0), bottomEnd = CornerSize(0)),
        dragHandle = { BottomSheetDefaults.DragHandle(color = c.outline) },
    ) {
        // Le tiroir est une fenêtre à part : sans cela, `@color/planb_logo_ink` y suivrait le mode du téléphone.
        PlanBWindowResources { SheetBody(spacing, title, footer, content) }
    }
}

@Composable
private fun SheetBody(
    spacing: Dp,
    title: String?,
    footer: (@Composable RowScope.() -> Unit)?,
    content: @Composable ColumnScope.() -> Unit,
) {
    val space = PlanBTheme.spacing
    Column(Modifier.fillMaxWidth().imePadding()) {
        Column(
            Modifier
                .weight(1f, fill = false)
                // remember, pas rememberScrollState : la position n'est pas restaurée après un changement de thème
                // ou une rotation, chaque ouverture repart du titre.
                .verticalScroll(remember { ScrollState(0) })
                .padding(horizontal = space.screen)
                .then(if (footer == null) Modifier.padding(bottom = space.xl).navigationBarsPadding() else Modifier),
            verticalArrangement = Arrangement.spacedBy(spacing),
        ) {
            title?.let { Text(it, style = PlanBTheme.typography.screenTitle, modifier = Modifier.semantics { heading() }) }
            content()
        }
        footer?.let {
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = space.screen, vertical = space.ml),
                horizontalArrangement = Arrangement.spacedBy(space.ml),
                content = it,
            )
        }
    }
}

// Aperçu du contenu seulement : un ModalBottomSheet ne s'affiche pas dans l'aperçu statique d'Android Studio.
@Preview(name = "Clair")
@Composable
private fun SheetContentPreviewLight() = SheetContentPreview(false)

@Preview(name = "Sombre")
@Composable
private fun SheetContentPreviewDark() = SheetContentPreview(true)

@Composable
private fun SheetContentPreview(dark: Boolean) = PlanBPreviewSurface(dark) {
    PlanBCard {
        Column(Modifier.padding(PlanBTheme.spacing.screen), verticalArrangement = Arrangement.spacedBy(PlanBTheme.spacing.ml)) {
            Text("Info trafic", style = PlanBTheme.typography.screenTitle)
            PlanBSectionLabel("Travaux · 2")
            Text("Saint-Michel du 14/09 au 19/12.", style = PlanBTheme.typography.bodyStrong)
            Text("La gare n'est pas desservie.", style = PlanBTheme.typography.body)
        }
    }
}
