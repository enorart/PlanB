package fr.enorart.planb.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import fr.enorart.planb.R
import fr.enorart.planb.core.model.Place
import fr.enorart.planb.core.model.SearchFilters
import fr.enorart.planb.core.model.TransitLine
import fr.enorart.planb.core.model.TransitMode
import fr.enorart.planb.core.model.TripProposal
import fr.enorart.planb.designsystem.component.PlanBBottomBar
import fr.enorart.planb.designsystem.component.PlanBButton
import fr.enorart.planb.designsystem.component.PlanBCard
import fr.enorart.planb.designsystem.component.PlanBCardTone
import fr.enorart.planb.designsystem.component.PlanBChip
import fr.enorart.planb.designsystem.component.PlanBConfirmDialog
import fr.enorart.planb.designsystem.component.PlanBOutlinedButton
import fr.enorart.planb.designsystem.component.PlanBSectionLabel
import fr.enorart.planb.designsystem.component.PlanBTextButton
import fr.enorart.planb.designsystem.component.PlanBTextField
import fr.enorart.planb.designsystem.theme.PlanBTheme
import fr.enorart.planb.ui.ChipBones
import fr.enorart.planb.ui.OptionTitle
import fr.enorart.planb.ui.Skeleton
import fr.enorart.planb.ui.clockDuration
import fr.enorart.planb.ui.count
import fr.enorart.planb.ui.createLabel
import fr.enorart.planb.ui.hhmm
import fr.enorart.planb.ui.isLargeFont
import fr.enorart.planb.ui.pretty
import java.time.LocalTime

/** En dessous de ce nombre de recherches restantes aujourd'hui, l'écran le signale. */
private const val LOW_QUOTA = 100

/**
 * Création de l'Aller ou du Retour, ou ajout d'options : départ, arrivée, heure, propositions, choix.
 * L'étape suivante (« Générer les propositions », puis « Enregistrer N options ») est dans une barre fixe en bas ;
 * les filtres sont repliés tant qu'aucun n'est actif, et la liste descend d'elle-même sur les propositions trouvées.
 */
@Composable
fun NewJourneyScreen(
    state: NewJourneyState,
    vm: NewJourneyViewModel,
    modifier: Modifier = Modifier,
    /** Action secondaire à gauche de la barre du bas (ex. « Passer » au premier lancement). */
    secondaryAction: (@Composable () -> Unit)? = null,
) {
    var pickingTime by remember { mutableStateOf(false) }
    var showFilters by rememberSaveable { mutableStateOf(!state.filters.isEmpty) }
    val focus = LocalFocusManager.current
    val listState = rememberLazyListState()
    // Lieu choisi : le clavier se ferme (évite de relancer une recherche par erreur).
    val select = { end: End, place: Place -> focus.clearFocus(); vm.selectPlace(end, place) }
    // Index de la première proposition dans la liste (les éléments au-dessus sont comptés à la main).
    // Coût en appels : seulement s'il reste peu de recherches aujourd'hui (sinon, voir Paramètres).
    val remaining = state.quota?.remainingToday?.takeIf { it < LOW_QUOTA }
    val firstProposalIndex = (if (remaining != null) 1 else 0) + 4 + 1 + (if (state.error != null) 1 else 0)
    var shownProposals by remember { mutableIntStateOf(state.proposals.size) }
    LaunchedEffect(state.proposals.size) {
        // Nouvelles propositions : on les montre, sans avoir à faire défiler le formulaire.
        if (state.proposals.size > shownProposals) listState.animateScrollToItem(firstProposalIndex + shownProposals)
        shownProposals = state.proposals.size
    }

    val c = PlanBTheme.colors
    val t = PlanBTheme.typography
    val space = PlanBTheme.spacing
    Column(modifier) {
        LazyColumn(
            Modifier.weight(1f).padding(horizontal = space.screen),
            state = listState,
            verticalArrangement = Arrangement.spacedBy(space.ml),
            contentPadding = PaddingValues(bottom = space.screen),
        ) {
            if (remaining != null) item {
                Text("Il te reste ${count(remaining, "recherche")} aujourd'hui.", style = t.detail, color = c.danger)
            }
            item { PlaceInput("Départ", state.origin, state.busy, state.searching == End.ORIGIN, { vm.setQuery(End.ORIGIN, it) }, { vm.searchPlaces(End.ORIGIN) }) { select(End.ORIGIN, it) } }
            item { PlaceInput("Arrivée", state.destination, state.busy, state.searching == End.DESTINATION, { vm.setQuery(End.DESTINATION, it) }, { vm.searchPlaces(End.DESTINATION) }) { select(End.DESTINATION, it) } }
            item {
                val timeText = @Composable { modifier: Modifier ->
                    Column(modifier) {
                        Text("Départ habituel : ${state.time}", style = t.bodyStrong)
                        Text("Pour le prochain jour de semaine", style = t.detail, color = c.onSurfaceMuted)
                    }
                }
                val changeTime = @Composable { PlanBTextButton("Changer l'heure", onClick = { pickingTime = true }) }
                // Grande police : le bouton passe sous le texte au lieu de l'écraser.
                if (isLargeFont()) {
                    Column { timeText(Modifier); changeTime() }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) { timeText(Modifier.weight(1f)); changeTime() }
                }
            }
            item {
                if (showFilters) FiltersSection(state, vm)
                else PlanBTextButton("Plus de critères (lignes à éviter…)", onClick = { showFilters = true })
            }
            item {
                // Propositions déjà affichées : on peut en chercher d'autres (la barre du bas sert à enregistrer).
                if (state.proposals.isNotEmpty() && !state.sameAsLastSearch) {
                    PlanBTextButton("Chercher d'autres propositions", onClick = { focus.clearFocus(); vm.generate() }, enabled = state.canGenerate)
                }
                if (state.sameAsLastSearch && !state.busy) {
                    Text(
                        "Change un lieu, l'heure ou un filtre pour chercher d'autres propositions.",
                        style = t.detail,
                        color = c.onSurfaceMuted,
                    )
                }
            }
            state.error?.let { error ->
                item { Text(error, style = t.body, color = c.danger, modifier = Modifier.clickable(onClick = vm::dismissError)) }
            }
            items(state.proposals, key = { it.option.id }) { proposal ->
                ProposalCard(
                    proposal,
                    selected = proposal.option.id in state.selectedIds,
                    onToggle = { vm.toggle(proposal.option.id) },
                )
            }
            if (state.proposals.isNotEmpty()) {
                item {
                    Text(
                        "Les temps de marche et de correspondance se règlent ensuite dans l'onglet Trajets.",
                        style = t.detail,
                        color = c.onSurfaceMuted,
                    )
                }
            }
        }
        PlanBBottomBar {
            secondaryAction?.invoke()
            if (state.proposals.isEmpty()) {
                PlanBButton(
                    "Générer les propositions",
                    onClick = { focus.clearFocus(); vm.generate() },
                    enabled = state.canGenerate,
                    busy = state.busy,
                    modifier = Modifier.weight(1f),
                )
            } else {
                val options = count(state.selectedIds.size, "option")
                PlanBButton(
                    when {
                        state.selectedIds.isEmpty() -> "Coche tes options"
                        state.request.addToExisting -> "Ajouter $options"
                        else -> "Enregistrer $options"
                    },
                    onClick = vm::save,
                    enabled = state.canSave,
                    busy = state.busy,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    if (pickingTime) TimeDialog(state.time, onDismiss = { pickingTime = false }) { vm.setTime(it); pickingTime = false }
}

/**
 * Après l'enregistrement d'un trajet : création de l'autre proposée (« Aller enregistré · Créer le retour
 * maintenant ? »), lieux déjà inversés.
 */
@Composable
fun FollowUpDialog(followUp: JourneyRequest, onAccept: () -> Unit, onLater: () -> Unit) {
    val places = listOfNotNull(followUp.origin?.name, followUp.destination?.name)
    PlanBConfirmDialog(
        title = "${followUp.role.opposite.label} enregistré",
        text = if (places.size == 2) "${followUp.role.createLabel} maintenant ? ${places.joinToString(" → ")}."
        else "${followUp.role.createLabel} maintenant ?",
        confirmLabel = followUp.role.createLabel,
        onConfirm = onAccept,
        onDismiss = onLater,
        dismissLabel = "Plus tard",
    )
}

@Composable
private fun PlaceInput(
    label: String,
    field: PlaceField,
    busy: Boolean,
    /** Recherche de ce lieu en cours : chargement dans « Chercher ». */
    searching: Boolean,
    onQuery: (String) -> Unit,
    onSearch: () -> Unit,
    onSelect: (Place) -> Unit,
) {
    val space = PlanBTheme.spacing
    Column(verticalArrangement = Arrangement.spacedBy(space.xxs)) {
        val input = @Composable { modifier: Modifier ->
            PlanBTextField(
                field.query, onQuery,
                label = label,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { if (!busy) onSearch() }),
                supportingText = { field.selected?.let { CheckedLabel(it.name) } },
                modifier = modifier,
            )
        }
        val search = @Composable {
            PlanBTextButton("Chercher", onClick = onSearch, enabled = !busy && field.query.isNotBlank(), busy = searching)
        }
        // Grande police : le champ garde toute la largeur, « Chercher » passe dessous.
        if (isLargeFont()) {
            input(Modifier.fillMaxWidth())
            search()
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) { input(Modifier.weight(1f)); search() }
        }
        field.results.take(8).forEach { place ->
            Text(
                "${place.name}  ·  ${place.kind.label()}",
                style = PlanBTheme.typography.body,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelect(place) }
                    .padding(vertical = space.s, horizontal = space.xxs),
            )
        }
    }
}

@Composable
private fun ProposalCard(
    proposal: TripProposal,
    selected: Boolean,
    onToggle: () -> Unit,
) {
    val c = PlanBTheme.colors
    val t = PlanBTheme.typography
    val space = PlanBTheme.spacing
    // Option cochée : carte tonale (le contenu prend `onTonal`).
    PlanBCard(onClick = onToggle, tone = if (selected) PlanBCardTone.Tonal else PlanBCardTone.Default) {
        Column(Modifier.padding(space.ml), verticalArrangement = Arrangement.spacedBy(space.xxs)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    selected, { onToggle() },
                    colors = CheckboxDefaults.colors(checkedColor = c.onTonal, checkmarkColor = c.tonal, uncheckedColor = c.onSurfaceMuted),
                )
                OptionTitle(proposal.option, t.screenTitle, Modifier.weight(1f))
            }
            val duration = clockDuration(proposal.departure, proposal.arrival)
            OptionDetails(proposal.option)
            Text(
                "Exemple : ${proposal.departure.hhmm()} → ${proposal.arrival.hhmm()} · ${duration.pretty()}",
                style = t.detail,
            )
        }
    }
}

/**
 * Filtres de la recherche : familles entières (trains, RER, métros, trams) et lignes particulières.
 * Aucune limite ; ils s'appliquent à la prochaine recherche (les propositions affichées restent).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FiltersSection(state: NewJourneyState, vm: NewJourneyViewModel) {
    var showLines by remember { mutableStateOf(false) }
    val filters = state.filters
    val space = PlanBTheme.spacing
    val close = painterResource(R.drawable.ic_close)
    Column(verticalArrangement = Arrangement.spacedBy(space.xxs)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PlanBSectionLabel("Filtres", Modifier.weight(1f))
            if (!filters.isEmpty) PlanBTextButton("Tout rétablir", onClick = vm::clearFilters)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(space.s)) {
            TransitMode.entries.forEach { mode ->
                PlanBChip(
                    mode.withoutLabel(),
                    selected = mode in filters.excludedModes,
                    onClick = { vm.toggleMode(mode) },
                    leadingIcon = close,
                )
            }
        }
        val lines = state.lines
        when {
            !showLines -> PlanBTextButton(
                "Exclure des lignes précises",
                onClick = { showLines = true; vm.loadLines() },
                enabled = !state.busy || lines != null,
            )
            lines == null -> Skeleton("Chargement des lignes") { ChipBones() }
            else -> {
                LineChips(
                    lines,
                    selected = { line -> line.mode in filters.excludedModes || line.refs.all { it in filters.excludedLineRefs } },
                    enabled = { line -> line.mode !in filters.excludedModes },
                    selectedIcon = R.drawable.ic_close,
                    onClick = vm::toggleLine,
                )
                PlanBTextButton("Masquer les lignes", onClick = { showLines = false })
            }
        }
        Text(filtersSummary(filters, state.lines), style = PlanBTheme.typography.detail, color = PlanBTheme.colors.onSurfaceMuted)
    }
}

/** « Sans RER, sans trams » pour les puces de famille. */
private fun TransitMode.withoutLabel() = when (this) {
    TransitMode.TRAIN -> "Sans trains"
    TransitMode.RER -> "Sans RER"
    TransitMode.METRO -> "Sans métros"
    TransitMode.TRAM -> "Sans trams"
}

/** Résumé des filtres : « Bus toujours exclus · sans trams · lignes exclues : RER D, M13 ». */
internal fun filtersSummary(filters: SearchFilters, lines: List<TransitLine>?): String {
    val parts = mutableListOf("Bus toujours exclus")
    TransitMode.entries.filter { it in filters.excludedModes }.forEach { parts += it.withoutLabel().lowercase() }
    if (filters.excludedLineRefs.isNotEmpty()) {
        val labels = lines?.filter { l -> l.mode !in filters.excludedModes && l.refs.all { it in filters.excludedLineRefs } }
            ?.map { it.label }
        parts += if (labels.isNullOrEmpty()) "${filters.excludedLineRefs.size} ligne(s) exclue(s)"
        else "lignes exclues : ${labels.joinToString(", ")}"
    }
    return parts.joinToString(" · ") + "."
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(initial: LocalTime, onDismiss: () -> Unit, onConfirm: (LocalTime) -> Unit) {
    val picker = rememberTimePickerState(initialHour = initial.hour, initialMinute = initial.minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PlanBTheme.colors.surface,
        shape = PlanBTheme.shapes.hero,
        text = { TimePicker(picker) },
        confirmButton = { PlanBTextButton("OK", onClick = { onConfirm(LocalTime.of(picker.hour, picker.minute)) }) },
        dismissButton = { PlanBOutlinedButton("Annuler", onClick = onDismiss) },
    )
}

private fun Place.Kind.label() = when (this) {
    Place.Kind.STOP_AREA -> "arrêt"
    Place.Kind.ADDRESS -> "adresse"
    Place.Kind.POI -> "lieu"
    Place.Kind.OTHER -> "lieu"
}
