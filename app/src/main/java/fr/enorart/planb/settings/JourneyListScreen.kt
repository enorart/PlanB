package fr.enorart.planb.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import fr.enorart.planb.R
import fr.enorart.planb.core.config.JourneyRole
import fr.enorart.planb.core.config.byRole
import fr.enorart.planb.core.config.refreshCost
import fr.enorart.planb.core.model.Journey
import fr.enorart.planb.core.model.RouteOption
import fr.enorart.planb.core.source.lineRefs
import fr.enorart.planb.designsystem.component.PlanBButton
import fr.enorart.planb.designsystem.component.PlanBCard
import fr.enorart.planb.designsystem.component.PlanBConfirmDialog
import fr.enorart.planb.designsystem.component.PlanBTextButton
import fr.enorart.planb.designsystem.component.PlanBTonalButton
import fr.enorart.planb.designsystem.theme.PlanBTheme
import fr.enorart.planb.designsystem.component.PlanBCardBones
import fr.enorart.planb.ui.OptionTitle
import fr.enorart.planb.designsystem.component.PlanBSkeleton
import fr.enorart.planb.ui.count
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

    val space = PlanBTheme.spacing
    LazyColumn(modifier.padding(horizontal = space.screen), verticalArrangement = Arrangement.spacedBy(space.ml)) {
        if (journeys == null) {
            item {
                PlanBSkeleton("Chargement des trajets") {
                    Column(verticalArrangement = Arrangement.spacedBy(space.ml)) { PlanBCardBones(); PlanBCardBones() }
                }
            }
            return@LazyColumn
        }
        JourneyRole.entries.forEach { role ->
            val journey = journeys.byRole(role)
            item(key = role.id) {
                if (journey == null) {
                    PlanBButton(role.createLabel, onClick = { onCreate(role) }, modifier = Modifier.fillMaxWidth())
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
        PlanBConfirmDialog(
            title = "Supprimer « ${journey.name} » ?",
            text = "Ses ${journey.options.size} options seront supprimées.",
            confirmLabel = "Supprimer",
            onConfirm = { onDeleteJourney(journey); deleting = null },
            onDismiss = { deleting = null },
            destructive = true,
        )
    }

    deletingOption?.let { (journey, option) ->
        PlanBConfirmDialog(
            title = "Supprimer l'option « ${option.name} » ?",
            text = "Elle sera retirée du trajet « ${journey.name} ».",
            confirmLabel = "Supprimer",
            onConfirm = { onDeleteOption(journey, option); deletingOption = null },
            onDismiss = { deletingOption = null },
            destructive = true,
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
    val c = PlanBTheme.colors
    val t = PlanBTheme.typography
    val space = PlanBTheme.spacing
    PlanBCard(modifier) {
        Column(Modifier.padding(vertical = space.s), verticalArrangement = Arrangement.spacedBy(space.xxs)) {
            Row(Modifier.padding(start = space.screen, end = space.xxs), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(journey.name, style = t.screenTitle)
                    val origin = journey.origin
                    val destination = journey.destination
                    if (origin != null && destination != null) {
                        Text("${origin.name} → ${destination.name}", style = t.body, color = c.onSurfaceMuted)
                    }
                }
                OverflowMenu(
                    contentDescription = "Plus d'actions sur le trajet ${journey.name}",
                    items = listOf(MenuAction("Supprimer le trajet", R.drawable.ic_delete, destructive = true, onClick = onDelete)),
                )
            }
            HorizontalDivider(Modifier.padding(top = space.xxs), color = c.outlineSoft)
            if (journey.options.isEmpty()) {
                Text("Aucune option.", style = t.body, color = c.onSurfaceMuted, modifier = Modifier.padding(space.screen))
            }
            journey.options.forEach { option ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(onClickLabel = "Modifier") { onEditOption(option) }
                        .padding(start = space.screen, end = space.xxs, top = space.s, bottom = space.s),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        OptionTitle(option, t.bodyStrong)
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
            HorizontalDivider(color = c.outlineSoft)
            FlowRow(
                Modifier.padding(horizontal = space.screen, vertical = space.xxs),
                horizontalArrangement = Arrangement.spacedBy(space.s),
            ) {
                PlanBTonalButton("Ajouter une option", onClick = onAddOptions, icon = painterResource(R.drawable.ic_add))
                PlanBTextButton("Créer à la main", onClick = onCreateOption)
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
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = PlanBTheme.colors.surface) {
            items.forEach { item ->
                val color = if (item.destructive) PlanBTheme.colors.danger else PlanBTheme.colors.onSurface
                DropdownMenuItem(
                    text = { Text(item.label, color = color, style = PlanBTheme.typography.body) },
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
