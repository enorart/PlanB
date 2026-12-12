package fr.enorart.planb.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.enorart.planb.designsystem.theme.PlanBTheme

/** Hauteur d'un segment : avec la marge de la piste (2 × 4 dp), la piste fait 48 dp (zone tactile ≥ 44 dp). */
private val SegmentHeight = 40.dp

/** Durée de la transition de couleur (pas de glissement). */
private const val TransitionMillis = 150

/**
 * Choix unique entre quelques libellés courts (Aller / Retour ; Manuel / Auto ; 5 / 10 / 15 min).
 *
 * Piste `surfaceMuted` (rayon `segmentTrack`, marge intérieure `spacing.xxs`), segments de largeur égale (rayon
 * `segment`, 40 dp). Segment choisi : fond `segmentSelected`, texte `onSegmentSelected` en `bodyStrong` ; les autres :
 * fond de la piste, texte `onSurfaceMuted` en `bodyStrong` demi-gras. Sans bordure, coche ni séparateur ; les couleurs
 * changent en fondu. En grande police, un libellé trop long rétrécit au lieu de passer à la ligne.
 * Accessibilité : la piste est un groupe, chaque segment un onglet sélectionnable.
 */
@Composable
fun PlanBSegmentedControl(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = PlanBTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .clip(PlanBTheme.shapes.segmentTrack)
            .background(c.surfaceMuted)
            .padding(PlanBTheme.spacing.xxs)
            .selectableGroup(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        labels.forEachIndexed { index, label ->
            Segment(label, selected = index == selectedIndex, onClick = { onSelect(index) }, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun Segment(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val c = PlanBTheme.colors
    val strong = PlanBTheme.typography.bodyStrong
    // Non choisi : couleur de la piste, pas Color.Transparent. Transparent = noir d'opacité 0 : le fondu passerait par
    // un gris à moitié opaque (flash gris).
    val container by animateColorAsState(
        if (selected) c.segmentSelected else c.surfaceMuted,
        animationSpec = tween(TransitionMillis),
        label = "segmentContainer",
    )
    val content by animateColorAsState(
        if (selected) c.onSegmentSelected else c.onSurfaceMuted,
        animationSpec = tween(TransitionMillis),
        label = "segmentContent",
    )
    Box(
        modifier
            .height(SegmentHeight)
            .clip(PlanBTheme.shapes.segment)
            .background(container)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = PlanBTheme.spacing.s),
        contentAlignment = Alignment.Center,
    ) {
        FittedText(label, if (selected) strong.copy(color = content) else strong.copy(color = content, fontWeight = FontWeight.SemiBold))
    }
}

/** Libellé sur une ligne, réduit seulement s'il ne tient pas. */
@Composable
private fun FittedText(text: String, style: TextStyle) {
    BasicText(
        text,
        style = style,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = MinFittedSize, maxFontSize = style.fontSize, stepSize = FittedStep),
    )
}

private val MinFittedSize = 8.sp
private val FittedStep = 0.5.sp

@Preview(name = "Clair")
@Composable
private fun SegmentedPreviewLight() = SegmentedPreview(false)

@Preview(name = "Sombre")
@Composable
private fun SegmentedPreviewDark() = SegmentedPreview(true)

@Composable
private fun SegmentedPreview(dark: Boolean) = PlanBPreviewSurface(dark) {
    PlanBSegmentedControl(listOf("Aller", "Retour"), selectedIndex = 0, onSelect = {})
    PlanBSegmentedControl(listOf("Aller", "Retour", "Auto"), selectedIndex = 2, onSelect = {})
}
