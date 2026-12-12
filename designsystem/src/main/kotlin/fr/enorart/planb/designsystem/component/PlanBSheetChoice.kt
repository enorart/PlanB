package fr.enorart.planb.designsystem.component

import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import fr.enorart.planb.designsystem.theme.PlanBTheme

/**
 * Un choix dans une liste de tiroir (« Quel train as-tu pris ? », « Déjà en route ? ») : carte [PlanBCard] cliquable,
 * texte `body` aligné à gauche, au moins `touchTarget` de haut. Un appui choisit et ferme le tiroir.
 */
@Composable
fun PlanBSheetChoice(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    PlanBCard(modifier = modifier, onClick = onClick) {
        Text(
            text,
            style = PlanBTheme.typography.body,
            color = PlanBTheme.colors.onSurface,
            modifier = Modifier
                .defaultMinSize(minHeight = PlanBTheme.spacing.touchTarget)
                .padding(horizontal = PlanBTheme.spacing.l, vertical = PlanBTheme.spacing.ml),
        )
    }
}

@Preview(name = "Clair")
@Composable
private fun SheetChoicePreviewLight() = SheetChoicePreview(false)

@Preview(name = "Sombre")
@Composable
private fun SheetChoicePreviewDark() = SheetChoicePreview(true)

@Composable
private fun SheetChoicePreview(dark: Boolean) = PlanBPreviewSurface(dark) {
    PlanBSheetChoice("RER D de 18:33 · arrivée 19:02", onClick = {})
    PlanBSheetChoice("RER D de 18:41 · arrivée 19:10", onClick = {})
}
