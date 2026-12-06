package fr.enorart.planb.designsystem.component

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.sp
import fr.enorart.planb.designsystem.theme.PlanBTheme

/**
 * Choix unique entre quelques libellés courts (Aller / Retour ; Manuel / Auto ; 5 / 10 / 15 min).
 * Piste `surfaceMuted`, segment choisi `segmentSelected`. En grande police, un libellé trop long rétrécit au lieu de
 * passer à la ligne.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanBSegmentedControl(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = PlanBTheme.colors
    val colors = SegmentedButtonDefaults.colors(
        activeContainerColor = c.segmentSelected,
        activeContentColor = c.onSegmentSelected,
        activeBorderColor = c.outline,
        inactiveContainerColor = c.surfaceMuted,
        inactiveContentColor = c.onSurfaceMuted,
        inactiveBorderColor = c.outline,
    )
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        labels.forEachIndexed { index, label ->
            SegmentedButton(
                selected = index == selectedIndex,
                onClick = { onSelect(index) },
                shape = SegmentedButtonDefaults.itemShape(index, labels.size),
                colors = colors,
            ) { FittedText(label) }
        }
    }
}

/** Libellé sur une ligne, réduit seulement s'il ne tient pas. */
@Composable
private fun FittedText(text: String) {
    val style = PlanBTheme.typography.bodyStrong
    BasicText(
        text,
        style = style.copy(color = LocalContentColor.current),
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
    PlanBSegmentedControl(listOf("5 min", "10 min", "15 min"), selectedIndex = 1, onSelect = {})
}
