package fr.enorart.planb.designsystem.component

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.tooling.preview.Preview
import fr.enorart.planb.designsystem.theme.PlanBTheme

/**
 * Puce à cocher (filtres, jours, lignes). Bord `outline`, puce choisie sur `tonal`.
 * [leadingIcon] n'est affichée que si la puce est choisie (ex. ✕ d'une ligne exclue).
 */
@Composable
fun PlanBChip(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: Painter? = null,
    label: @Composable () -> Unit,
) {
    val c = PlanBTheme.colors
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        label = label,
        shape = PlanBTheme.shapes.pill,
        leadingIcon = if (selected && leadingIcon != null) {
            { Icon(leadingIcon, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
        } else null,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = c.surface,
            labelColor = c.onSurface,
            selectedContainerColor = c.tonal,
            selectedLabelColor = c.onTonal,
            selectedLeadingIconColor = c.onTonal,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = enabled,
            selected = selected,
            borderColor = c.outline,
            selectedBorderColor = c.tonal,
        ),
    )
}

/** Puce à libellé texte. */
@Composable
fun PlanBChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, leadingIcon: Painter? = null) =
    PlanBChip(selected, onClick, modifier, enabled, leadingIcon) { Text(text, style = PlanBTheme.typography.body) }

@Preview(name = "Clair")
@Composable
private fun ChipPreviewLight() = ChipPreview(false)

@Preview(name = "Sombre")
@Composable
private fun ChipPreviewDark() = ChipPreview(true)

@Composable
private fun ChipPreview(dark: Boolean) = PlanBPreviewSurface(dark) {
    Row {
        PlanBChip("Lun", selected = true, onClick = {})
        PlanBChip("Sam", selected = false, onClick = {})
        PlanBChip("Sans trams", selected = false, onClick = {}, enabled = false)
    }
}
