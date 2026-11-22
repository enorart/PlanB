package com.example.planb.settings

import androidx.compose.material3.IconButton
import com.example.planb.R
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.core.config.JourneyRole
import com.example.core.config.byRole
import com.example.core.config.refreshCost
import com.example.core.source.lineRefs
import com.example.core.model.Journey
import com.example.core.model.RouteOption
import com.example.planb.ui.count
import com.example.planb.ui.createLabel
import com.example.planb.ui.plural

/** « Mes trajets » : l'Aller et le Retour, coût en appels par rafraîchissement, options. */
@Composable
fun JourneyListScreen(
    journeys: List<Journey>?,
    onCreate: (JourneyRole) -> Unit,
    onAddOptions: (JourneyRole, Journey) -> Unit,
    onCreateOption: (Journey) -> Unit,
    onEditOption: (Journey, RouteOption) -> Unit,
    onDeleteOption: (Journey, RouteOption) -> Unit,
    onDeleteJourney: (Journey) -> Unit,
    modifier: Modifier = Modifier,
) {
    var deleting by remember { mutableStateOf<Journey?>(null) }
    // Le ✕ d'une option est petit et proche de « Modifier » : confirmation avant suppression.
    var deletingOption by remember { mutableStateOf<Pair<Journey, RouteOption>?>(null) }

    LazyColumn(modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (journeys == null) {
            item { Text("Chargement des trajets…") }
            return@LazyColumn
        }
        JourneyRole.entries.forEach { role ->
            val journey = journeys.byRole(role)
            item(key = role.id) {
                if (journey == null) {
                    Button(onClick = { onCreate(role) }, modifier = Modifier.fillMaxWidth()) {
                        Text(role.createLabel)
                    }
                } else {
                    JourneyCard(
                        journey,
                        onAddOptions = { onAddOptions(role, journey) },
                        onCreateOption = { onCreateOption(journey) },
                        onEditOption = { onEditOption(journey, it) },
                        onDeleteOption = { deletingOption = journey to it },
                        onDelete = { deleting = journey },
                    )
                }
            }
        }
    }

    deleting?.let { journey ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Supprimer « ${journey.name} » ?") },
            text = { Text("Ses ${journey.options.size} options seront supprimées.") },
            confirmButton = { TextButton(onClick = { onDeleteJourney(journey); deleting = null }) { Text("Supprimer") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Annuler") } },
        )
    }

    deletingOption?.let { (journey, option) ->
        AlertDialog(
            onDismissRequest = { deletingOption = null },
            title = { Text("Supprimer l'option « ${option.name} » ?") },
            text = { Text("Elle sera retirée du trajet « ${journey.name} ».") },
            confirmButton = {
                TextButton(onClick = { onDeleteOption(journey, option); deletingOption = null }) { Text("Supprimer") }
            },
            dismissButton = { TextButton(onClick = { deletingOption = null }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun JourneyCard(
    journey: Journey,
    onAddOptions: () -> Unit,
    onCreateOption: () -> Unit,
    onEditOption: (RouteOption) -> Unit,
    onDeleteOption: (RouteOption) -> Unit,
    onDelete: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(journey.name, style = MaterialTheme.typography.titleLarge)
            val origin = journey.origin
            val destination = journey.destination
            if (origin != null && destination != null) {
                Text("${origin.name} → ${destination.name}", style = MaterialTheme.typography.bodyMedium)
            }
            Text(costText(journey), style = MaterialTheme.typography.bodySmall)
            HorizontalDivider()
            if (journey.options.isEmpty()) Text("Aucune option.", style = MaterialTheme.typography.bodyMedium)
            journey.options.forEach { option ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        Modifier
                            .weight(1f)
                            .clickable { onEditOption(option) }
                            .padding(vertical = 4.dp),
                    ) {
                        Text(option.name, style = MaterialTheme.typography.titleMedium)
                        OptionDetails(option)
                    }
                    TextButton(onClick = { onEditOption(option) }) { Text("Modifier") }
                    IconButton(onClick = { onDeleteOption(option) }) {
                        Icon(painterResource(R.drawable.ic_close), contentDescription = "Supprimer l'option ${option.name}")
                    }
                }
            }
            HorizontalDivider()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onAddOptions) { Text("Ajouter une option") }
                OutlinedButton(onClick = onCreateOption) { Text("Créer à la main") }
            }
            OutlinedButton(onClick = onDelete) { Text("Supprimer le trajet") }
        }
    }
}

/** « 7 gares et 4 lignes (info trafic) interrogées quand ce trajet est rafraîchi (quota 1 000 chacun) ». */
internal fun costText(journey: Journey): String {
    val cost = journey.refreshCost
    if (cost == 0) return "Aucune gare à interroger."
    val lines = journey.lineRefs.size
    return "${count(cost, "gare")} et ${count(lines, "ligne")} (info trafic) ${plural(cost + lines, "interrogée")} " +
        "quand ce trajet est rafraîchi (quota $DEFAULT_DAILY_QUOTA_TEXT chacun)"
}

private const val DEFAULT_DAILY_QUOTA_TEXT = "1 000"
