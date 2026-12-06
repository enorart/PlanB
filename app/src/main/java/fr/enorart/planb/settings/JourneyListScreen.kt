package fr.enorart.planb.settings

import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.IconButton
import fr.enorart.planb.R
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
import fr.enorart.planb.core.config.JourneyRole
import fr.enorart.planb.core.config.byRole
import fr.enorart.planb.core.config.refreshCost
import fr.enorart.planb.core.source.lineRefs
import fr.enorart.planb.core.model.Journey
import fr.enorart.planb.core.model.RouteOption
import fr.enorart.planb.ui.count
import fr.enorart.planb.ui.OptionTitle
import fr.enorart.planb.ui.Skeleton
import fr.enorart.planb.ui.CardBones
import fr.enorart.planb.ui.createLabel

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
    // Suppression d'une option : confirmation (choisie dans le menu ⋮ de l'option).
    var deletingOption by remember { mutableStateOf<Pair<Journey, RouteOption>?>(null) }

    LazyColumn(modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (journeys == null) {
            item {
                Skeleton("Chargement des trajets") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { CardBones(); CardBones() }
                }
            }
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
                        modifier = Modifier.animateItem(),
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

/**
 * Carte d'un trajet. Toucher une option l'ouvre dans l'éditeur ; les suppressions sont rangées dans les menus ⋮
 * (du trajet et de chaque option), loin des boutons d'ajout, en couleur d'erreur et confirmées.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun JourneyCard(
    journey: Journey,
    modifier: Modifier = Modifier,
    onAddOptions: () -> Unit,
    onCreateOption: () -> Unit,
    onEditOption: (RouteOption) -> Unit,
    onDeleteOption: (RouteOption) -> Unit,
    onDelete: () -> Unit,
) {
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(journey.name, style = MaterialTheme.typography.titleLarge)
                    val origin = journey.origin
                    val destination = journey.destination
                    if (origin != null && destination != null) {
                        Text("${origin.name} → ${destination.name}", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                OverflowMenu(
                    contentDescription = "Plus d'actions sur le trajet ${journey.name}",
                    items = listOf(MenuAction("Supprimer le trajet", R.drawable.ic_delete, destructive = true, onClick = onDelete)),
                )
            }
            HorizontalDivider(Modifier.padding(top = 4.dp))
            if (journey.options.isEmpty()) {
                Text("Aucune option.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp))
            }
            journey.options.forEach { option ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(onClickLabel = "Modifier") { onEditOption(option) }
                        .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        OptionTitle(option, MaterialTheme.typography.titleMedium)
                        OptionDetails(option)
                    }
                    OverflowMenu(
                        contentDescription = "Plus d'actions sur l'option ${option.name}",
                        items = listOf(
                            MenuAction("Modifier", R.drawable.ic_edit) { onEditOption(option) },
                            MenuAction("Supprimer l'option", R.drawable.ic_delete, destructive = true) { onDeleteOption(option) },
                        ),
                    )
                }
            }
            HorizontalDivider()
            FlowRow(
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(onClick = onAddOptions) {
                    Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text("Ajouter une option")
                }
                TextButton(onClick = onCreateOption) { Text("Créer à la main") }
            }
        }
    }
}

/** Une entrée d'un menu ⋮ ; [destructive] la met en couleur d'erreur. */
internal data class MenuAction(val label: String, val icon: Int, val destructive: Boolean = false, val onClick: () -> Unit)

/** Bouton ⋮ (48 dp) et son menu. */
@Composable
internal fun OverflowMenu(contentDescription: String, items: List<MenuAction>) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(painterResource(R.drawable.ic_more_vert), contentDescription = contentDescription) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            items.forEach { item ->
                val color = if (item.destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                DropdownMenuItem(
                    text = { Text(item.label, color = color) },
                    leadingIcon = { Icon(painterResource(item.icon), contentDescription = null, tint = color) },
                    onClick = { open = false; item.onClick() },
                )
            }
        }
    }
}

/** « 7 appels pour les horaires et 4 pour l'info trafic à chaque rafraîchissement » (Paramètres → Utilisation de ta clé). */
internal fun costText(journey: Journey): String {
    val cost = journey.refreshCost
    if (cost == 0) return "aucun appel"
    return "${count(cost, "appel")} pour les horaires et ${journey.lineRefs.size} pour l'info trafic à chaque rafraîchissement"
}
