package com.example.planb.settings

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
    label: (TransitLine, Boolean) -> String = { line, _ -> line.label },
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
                    label = { Text(label(line, isSelected)) },
                )
            }
        }
    }
}
