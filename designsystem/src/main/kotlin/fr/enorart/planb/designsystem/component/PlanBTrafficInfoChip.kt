package fr.enorart.planb.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import fr.enorart.planb.designsystem.R
import fr.enorart.planb.designsystem.theme.PlanBTheme

/** Hauteur dessinée (la zone tactile est portée à 48 dp par minimumInteractiveComponentSize). */
private val ChipHeight = 40.dp
private val ChipBorder = 1.5.dp
private val IconSize = 18.dp
private val SpinnerSize = 16.dp
private val SpinnerStroke = 2.dp

/**
 * Puce « Info trafic » de l'écran Départs : pilule `surface`, bord `outline` (1,5 dp), icône (i) et texte `chip`.
 * - [count] > 0 : « Info trafic (n) », icône en `warning` ;
 * - [count] = 0 : « Info trafic », icône en `onSurfaceMuted` (toujours cliquable : état du réseau) ;
 * - [loading] : petit indicateur circulaire à la place de l'icône, même couleur.
 * Ondulation limitée à la pilule. TalkBack : « Info trafic, 3 perturbations », bouton.
 */
@Composable
fun PlanBTrafficInfoChip(
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
) {
    val c = PlanBTheme.colors
    val space = PlanBTheme.spacing
    val shape = PlanBTheme.shapes.pill
    val tint = if (count > 0) c.warning else c.onSurfaceMuted
    val description = when (count) {
        0 -> "Info trafic, aucune perturbation"
        1 -> "Info trafic, 1 perturbation"
        else -> "Info trafic, $count perturbations"
    }
    Row(
        modifier
            .minimumInteractiveComponentSize()
            .height(ChipHeight)
            .clip(shape)
            .background(c.surface)
            .border(ChipBorder, c.outline, shape)
            // Un seul élément pour TalkBack : description + bouton (l'icône et le texte n'ont pas de sémantique propre).
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                onClick { onClick(); true }
            }
            .clickable(onClick = onClick)
            .padding(horizontal = space.l),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(space.s),
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(SpinnerSize), color = tint, strokeWidth = SpinnerStroke)
        } else {
            Icon(painterResource(R.drawable.ic_info), contentDescription = null, tint = tint, modifier = Modifier.size(IconSize))
        }
        Text(
            if (count > 0) "Info trafic ($count)" else "Info trafic",
            style = PlanBTheme.typography.chip,
            color = c.onSurface,
        )
    }
}

@Preview(name = "Clair")
@Composable
private fun TrafficChipPreviewLight() = TrafficChipPreview(false)

@Preview(name = "Sombre")
@Composable
private fun TrafficChipPreviewDark() = TrafficChipPreview(true)

@Composable
private fun TrafficChipPreview(dark: Boolean) = PlanBPreviewSurface(dark) {
    PlanBTrafficInfoChip(count = 0, onClick = {})
    PlanBTrafficInfoChip(count = 1, onClick = {})
    PlanBTrafficInfoChip(count = 3, onClick = {})
    PlanBTrafficInfoChip(count = 3, onClick = {}, loading = true)
}
