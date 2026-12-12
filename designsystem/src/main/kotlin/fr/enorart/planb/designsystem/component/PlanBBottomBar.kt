package fr.enorart.planb.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import fr.enorart.planb.designsystem.theme.PlanBTheme

/**
 * Barre d'action fixe en bas d'un écran (zone du pouce) : l'action principale à droite, les secondaires à gauche.
 * Fond `surface`, filet `outlineSoft` au-dessus. Le fond descend derrière la barre de gestes ; les boutons restent
 * au-dessus (sous une barre d'onglets, celle-ci a déjà pris la marge du système : rien n'est ajouté).
 */
@Composable
fun PlanBBottomBar(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val c = PlanBTheme.colors
    val space = PlanBTheme.spacing
    Surface(modifier.fillMaxWidth(), color = c.surface, contentColor = c.onSurface) {
        Column {
            HorizontalDivider(color = c.outlineSoft)
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = space.screen, vertical = space.ml),
                horizontalArrangement = Arrangement.spacedBy(space.ml, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }
    }
}

@Preview(name = "Clair")
@Composable
private fun BottomBarPreviewLight() = BottomBarPreview(false)

@Preview(name = "Sombre")
@Composable
private fun BottomBarPreviewDark() = BottomBarPreview(true)

@Composable
private fun BottomBarPreview(dark: Boolean) = PlanBPreviewSurface(dark) {
    PlanBBottomBar {
        PlanBOutlinedButton("Annuler", onClick = {}, modifier = Modifier.weight(1f))
        PlanBButton("Valider", onClick = {}, modifier = Modifier.weight(1f))
    }
}
