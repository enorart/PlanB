package com.example.planb.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.core.model.Place
import com.example.core.model.SearchFilters
import com.example.core.model.TransitLine
import com.example.core.model.TransitMode
import com.example.core.model.TripProposal
import com.example.planb.debug.pretty
import java.time.Duration
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val HHMM = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.of("Europe/Paris"))

/** Création de l'Aller ou du Retour, ou ajout d'options : départ, arrivée, heure, propositions, choix. */
@Composable
fun NewJourneyScreen(
    state: NewJourneyState,
    vm: NewJourneyViewModel,
    modifier: Modifier = Modifier,
) {
    var pickingTime by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    // Lieu choisi : le clavier se ferme (évite de relancer une recherche par erreur).
    val select = { end: End, place: Place -> focus.clearFocus(); vm.selectPlace(end, place) }

    LazyColumn(modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text(
                "Chaque recherche coûte 1 appel Navitia (1 000 par jour)." +
                    (state.quota?.remainingToday?.let { " Restant aujourd'hui : $it." } ?: ""),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        item { PlaceInput("Départ", state.origin, state.busy, { vm.setQuery(End.ORIGIN, it) }, { vm.searchPlaces(End.ORIGIN) }) { select(End.ORIGIN, it) } }
        item { PlaceInput("Arrivée", state.destination, state.busy, { vm.setQuery(End.DESTINATION, it) }, { vm.searchPlaces(End.DESTINATION) }) { select(End.DESTINATION, it) } }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Départ habituel : ${state.time}", modifier = Modifier.weight(1f))
                TextButton(onClick = { pickingTime = true }) { Text("Changer l'heure") }
            }
            Text("Propositions calculées pour le prochain jour de semaine, à cette heure.", style = MaterialTheme.typography.bodySmall)
        }
        item { FiltersSection(state, vm) }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { focus.clearFocus(); vm.generate() }, enabled = state.canGenerate) {
                    Text(if (state.proposals.isEmpty()) "Générer les propositions" else "Chercher d'autres propositions")
                }
                if (state.busy) CircularProgressIndicator(Modifier.size(24.dp))
            }
        }
        state.error?.let { error ->
            item { Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.clickable(onClick = vm::dismissError)) }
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
                Button(onClick = vm::save, enabled = state.canSave, modifier = Modifier.fillMaxWidth()) {
                    val count = "${state.selectedIds.size} option${if (state.selectedIds.size > 1) "s" else ""}"
                    Text(if (state.request.addToExisting) "Ajouter $count" else "Enregistrer $count")
                }
                Text(
                    "Les temps de marche et de correspondance se règlent ensuite dans « Mes trajets ».",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        }
    }

    if (pickingTime) TimeDialog(state.time, onDismiss = { pickingTime = false }) { vm.setTime(it); pickingTime = false }
}

@Composable
private fun PlaceInput(
    label: String,
    field: PlaceField,
    busy: Boolean,
    onQuery: (String) -> Unit,
    onSearch: () -> Unit,
    onSelect: (Place) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                field.query, onQuery,
                label = { Text(label) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { if (!busy) onSearch() }),
                supportingText = { field.selected?.let { Text("✓ ${it.name}") } },
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onSearch, enabled = !busy && field.query.isNotBlank()) { Text("Chercher") }
        }
        field.results.take(8).forEach { place ->
            Text(
                "${place.name}  ·  ${place.kind.label()}",
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelect(place) }
                    .padding(vertical = 8.dp, horizontal = 4.dp),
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
    Card(
        Modifier.fillMaxWidth().clickable(onClick = onToggle),
        colors = if (selected) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer) else CardDefaults.cardColors(),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(selected, { onToggle() })
                Text(proposal.option.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            }
            val duration = Duration.between(proposal.departure, proposal.arrival)
            Text(
                "Exemple : ${HHMM.format(proposal.departure)} → ${HHMM.format(proposal.arrival)} · ${duration.pretty()} · " +
                    "${proposal.transfers} correspondance${if (proposal.transfers > 1) "s" else ""}",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(proposal.option.summary(), style = MaterialTheme.typography.bodySmall)
            Text("${proposal.option.stopRefs.size} gares à interroger", style = MaterialTheme.typography.bodySmall)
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
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Filtres", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (!filters.isEmpty) TextButton(onClick = vm::clearFilters) { Text("Tout rétablir") }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TransitMode.entries.forEach { mode ->
                FilterChip(
                    selected = mode in filters.excludedModes,
                    onClick = { vm.toggleMode(mode) },
                    label = { Text(mode.withoutLabel()) },
                )
            }
        }
        val lines = state.lines
        when {
            !showLines -> TextButton(
                onClick = { showLines = true; vm.loadLines() },
                enabled = !state.busy || lines != null,
            ) { Text(if (lines == null) "Exclure des lignes précises (1 appel)" else "Exclure des lignes précises") }
            lines == null -> Text("Chargement des lignes…", style = MaterialTheme.typography.bodySmall)
            else -> {
                lines.groupBy { it.mode }.forEach { (mode, modeLines) ->
                    val wholeMode = mode in filters.excludedModes
                    Text(mode.label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        modeLines.forEach { line ->
                            val excluded = wholeMode || line.refs.all { it in filters.excludedLineRefs }
                            FilterChip(
                                selected = excluded,
                                enabled = !wholeMode,
                                onClick = { vm.toggleLine(line) },
                                label = { Text(if (excluded) "✕ ${line.label}" else line.label) },
                            )
                        }
                    }
                }
                TextButton(onClick = { showLines = false }) { Text("Masquer les lignes") }
            }
        }
        Text(filtersSummary(filters, state.lines), style = MaterialTheme.typography.bodySmall)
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
        text = { TimePicker(picker) },
        confirmButton = { TextButton(onClick = { onConfirm(LocalTime.of(picker.hour, picker.minute)) }) { Text("OK") } },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

private fun Place.Kind.label() = when (this) {
    Place.Kind.STOP_AREA -> "arrêt"
    Place.Kind.ADDRESS -> "adresse"
    Place.Kind.POI -> "lieu"
    Place.Kind.OTHER -> "lieu"
}
