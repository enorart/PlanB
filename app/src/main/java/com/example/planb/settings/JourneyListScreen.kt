package com.example.planb.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import com.example.core.config.refreshCost
import com.example.core.config.refreshesPerDay
import com.example.core.model.Journey
import com.example.core.model.RouteOption
import com.example.core.model.Segment
import com.example.planb.debug.pretty
import java.time.Duration

/** « Mes trajets » : déplacements, coût en appels par rafraîchissement, options. */
@Composable
fun JourneyListScreen(
    journeys: List<Journey>?,
    onNewJourney: () -> Unit,
    onCreateReturn: (Journey) -> Unit,
    canCreateReturn: (Journey) -> Boolean,
    onEditOption: (Journey, RouteOption) -> Unit,
    onDeleteOption: (Journey, RouteOption) -> Unit,
    onRenameJourney: (Journey, String) -> Unit,
    onDeleteJourney: (Journey) -> Unit,
    modifier: Modifier = Modifier,
) {
    var renaming by remember { mutableStateOf<Journey?>(null) }
    var deleting by remember { mutableStateOf<Journey?>(null) }

    LazyColumn(modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Button(onClick = onNewJourney, modifier = Modifier.fillMaxWidth()) { Text("Nouveau trajet") }
            Text(
                "« Rafraîchir » n'interroge que les gares du trajet affiché. Passer à un trajet qui utilise les mêmes " +
                    "gares dans la minute qui suit ne coûte aucun appel.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        when {
            journeys == null -> item { Text("Chargement des trajets…") }
            journeys.isEmpty() -> item { Text("Aucun trajet paramétré. Crée ton premier trajet : départ, arrivée, puis choisis tes options.") }
        }
        items(journeys.orEmpty(), key = { it.id }) { journey ->
            JourneyCard(
                journey,
                canCreateReturn = canCreateReturn(journey),
                onCreateReturn = { onCreateReturn(journey) },
                onEditOption = { onEditOption(journey, it) },
                onDeleteOption = { onDeleteOption(journey, it) },
                onRename = { renaming = journey },
                onDelete = { deleting = journey },
            )
        }
    }

    renaming?.let { journey ->
        var name by remember(journey.id) { mutableStateOf(journey.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Renommer") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { onRenameJourney(journey, name); renaming = null }) { Text("Enregistrer") } },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Annuler") } },
        )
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
}

@Composable
private fun JourneyCard(
    journey: Journey,
    canCreateReturn: Boolean,
    onCreateReturn: () -> Unit,
    onEditOption: (RouteOption) -> Unit,
    onDeleteOption: (RouteOption) -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(journey.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = onRename) { Text("Renommer") }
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
                        Text(option.summary(), style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { onEditOption(option) }) { Text("Régler") }
                    TextButton(onClick = { onDeleteOption(option) }) { Text("✕") }
                }
            }
            HorizontalDivider()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onCreateReturn, enabled = canCreateReturn) { Text("Créer le retour") }
                OutlinedButton(onClick = onDelete) { Text("Supprimer") }
            }
            if (!canCreateReturn) {
                Text(
                    "« Créer le retour » n'est possible que pour un trajet créé depuis la recherche (lieux connus).",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

/** « 9 gares interrogées par rafraîchissement · environ 111 rafraîchissements par jour ». */
internal fun costText(journey: Journey): String {
    val cost = journey.refreshCost
    if (cost == 0) return "Aucune gare à interroger."
    return "$cost gare${if (cost > 1) "s" else ""} interrogée${if (cost > 1) "s" else ""} quand ce trajet est rafraîchi · " +
        "environ ${journey.refreshesPerDay()} rafraîchissements par jour (quota 1 000)"
}

/** Résumé d'une option : marches, correspondances et trajets. */
internal fun RouteOption.summary(): String {
    val walk = segments.filterIsInstance<Segment.Walk>().fold(Duration.ZERO) { a, w -> a + w.duration }
    val rides = segments.filterIsInstance<Segment.Ride>()
    if (rides.isEmpty()) return "Marche ${walk.pretty()}"
    val ride = rides.fold(Duration.ZERO) { a, r -> a + r.typicalRide }
    val margins = rides.drop(1).fold(Duration.ZERO) { a, r -> a + r.transferMargin }
    return "${rides.first().boardLabel} → ${rides.last().alightLabel} · marche ${walk.pretty()} · " +
        "trajet ≈ ${ride.pretty()}" + if (rides.size > 1) " · correspondances ${margins.pretty()}" else ""
}
