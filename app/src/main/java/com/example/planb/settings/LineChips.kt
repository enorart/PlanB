package com.example.planb.settings

import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.core.model.TransitLine
import com.example.planb.ui.LineBadge
import com.example.planb.ui.LocalLineVisuals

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
    lines.groupBy { it.mode }.forEach { (mode, modeLines) ->
        Text(mode.label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            modeLines.forEach { line ->
                val isSelected = selected(line)
                FilterChip(
                    selected = isSelected,
                    enabled = enabled(line),
                    onClick = { onClick(line) },
                    // Logo officiel s'il est connu (annoncé « Ligne … »), sinon le nom.
                    label = {
                        val ref = line.refs.first()
                        if (LocalLineVisuals.current.icon(ref) != null) LineBadge(ref, line.label, height = 22.dp)
                        else Text(line.label)
                    },
                    leadingIcon = if (isSelected && selectedIcon != null) {
                        { Icon(painterResource(selectedIcon), contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                    } else null,
                )
            }
        }
    }
}
