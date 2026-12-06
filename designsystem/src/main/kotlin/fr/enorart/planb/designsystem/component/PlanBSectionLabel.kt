package fr.enorart.planb.designsystem.component

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import fr.enorart.planb.designsystem.theme.PlanBTheme
import java.util.Locale

/** Surtitre de section en capitales (« AUTRES OPTIONS », « RAFRAÎCHISSEMENT »), style `overline`, `onSurfaceMuted`. */
@Composable
fun PlanBSectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(Locale.FRENCH),
        style = PlanBTheme.typography.overline,
        color = PlanBTheme.colors.onSurfaceMuted,
        modifier = modifier.semantics { heading() },
    )
}

@Preview(name = "Clair")
@Composable
private fun SectionLabelPreviewLight() = PlanBPreviewSurface(false) { PlanBSectionLabel("Autres options") }

@Preview(name = "Sombre")
@Composable
private fun SectionLabelPreviewDark() = PlanBPreviewSurface(true) { PlanBSectionLabel("Autres options") }
