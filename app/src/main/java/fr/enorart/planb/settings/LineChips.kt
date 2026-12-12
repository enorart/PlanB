package fr.enorart.planb.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import fr.enorart.planb.core.model.TransitLine
import fr.enorart.planb.designsystem.component.PlanBChip
import fr.enorart.planb.designsystem.component.PlanBSectionLabel
import fr.enorart.planb.designsystem.theme.PlanBTheme
import fr.enorart.planb.ui.LineBadge

/**
 * Lignes groupées par famille (trains, RER, métros, trams), une puce par ligne.
 * Sert aux filtres de recherche (lignes exclues) et à l'éditeur d'option (ligne choisie).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LineChips(
    lines: List<TransitLine>,
    selected: (TransitLine) -> Boolean,
    onClick: (TransitLine) -> Unit,
    enabled: (TransitLine) -> Boolean = { true },
    /** Icône des puces sélectionnées (ex. ✕ pour une ligne exclue) ; sans, l'état sélectionné suffit. */
    selectedIcon: Int? = null,
) {
    val space = PlanBTheme.spacing
    val icon = selectedIcon?.let { painterResource(it) }
    lines.groupBy { it.mode }.forEach { (mode, modeLines) ->
        PlanBSectionLabel(mode.label, Modifier.padding(top = space.xxs))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(space.s)) {
            modeLines.forEach { line ->
                PlanBChip(
                    selected = selected(line),
                    enabled = enabled(line),
                    onClick = { onClick(line) },
                    leadingIcon = icon,
                ) {
                    // Pastille à la couleur de la ligne, comme partout ailleurs.
                    LineBadge(line.refs.first(), line.label)
                }
            }
        }
    }
}
