package com.example.planb.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.core.config.isTransfer
import com.example.core.model.LineStop
import com.example.core.model.Segment
import com.example.planb.debug.pretty
import java.time.Duration
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val HHMM = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.of("Europe/Paris"))
private val OK_GREEN = Color(0xFF2E7D32)

/**
 * Éditeur d'une option : segments (marches et trains), réglages, vérification de chaque train par le calculateur.
 * Sert à créer une option à la main et à modifier n'importe quelle option.
 */
@Composable
fun OptionEditorScreen(
    state: OptionEditorState,
    vm: OptionEditorViewModel,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .padding(horizontal = 16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!state.loaded) {
            Text(state.error ?: "Chargement…")
            return@Column
        }
        OutlinedTextField(
            state.name, vm::setName,
            label = { Text("Nom de l'option") },
            placeholder = { Text("Nom automatique : les lignes") },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        if (state.rides.isNotEmpty()) OptionDetails(state.option)

        state.segments.forEachIndexed { index, item ->
            when (val segment = item.segment) {
                is Segment.Walk -> WalkCard(segment) { vm.setWalk(index, it) }
                is Segment.Ride -> RideCard(
                    segment, item.status,
                    isTransfer = state.option.isTransfer(index),
                    busy = state.busy,
                    onMargin = { vm.setTransferMargin(index, it) },
                    onHeadway = { vm.setFallbackHeadway(index, it) },
                    onEdit = { vm.startEditRide(index) },
                    onRemove = { vm.removeSegment(index) },
                )
            }
            if (state.picker?.replaceIndex == index) PickerCard(state, vm)
        }

        if (state.picker != null && state.picker.replaceIndex == null) {
            PickerCard(state, vm)
        } else if (state.picker == null) {
            OutlinedButton(onClick = vm::startAddRide, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                Text("Ajouter un train")
            }
        }

        if (state.rides.isNotEmpty() && state.picker == null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(onClick = { vm.verify(all = true) }, enabled = !state.busy) {
                    Text("Vérifier l'enchaînement (${state.rides.size} appel${if (state.rides.size > 1) "s" else ""})")
                }
                if (state.busy) CircularProgressIndicator(Modifier.size(24.dp))
            }
            exampleText(state)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }

        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.clickable(onClick = vm::dismissError)) }
        if (!state.canSave && state.rides.isNotEmpty() && state.picker == null && !state.busy) {
            Text(
                "Chaque train ajouté ou modifié doit être vérifié avant l'enregistrement.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 16.dp)) {
            OutlinedButton(onClick = onCancel) { Text("Annuler") }
            Button(onClick = vm::save, enabled = state.canSave) { Text("Enregistrer") }
        }
    }
}

@Composable
private fun WalkCard(walk: Segment.Walk, onChange: (Duration) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            MinutesStepper(label = "Marche · ${walk.label}", value = walk.duration, onChange = onChange)
        }
    }
}

@Composable
private fun RideCard(
    ride: Segment.Ride,
    status: RideStatus,
    isTransfer: Boolean,
    busy: Boolean,
    onMargin: (Duration) -> Unit,
    onHeadway: (Duration) -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${ride.lineLabel} · ${ride.boardLabel} → ${ride.alightLabel}", style = MaterialTheme.typography.titleMedium)
            when (status) {
                RideStatus.Trusted -> Unit
                RideStatus.Unchecked -> Text("À vérifier", style = MaterialTheme.typography.bodySmall)
                is RideStatus.Ok -> Text(
                    "✓ Vérifié · exemple ${HHMM.format(status.departure)} → ${HHMM.format(status.arrival)}",
                    color = OK_GREEN, style = MaterialTheme.typography.bodySmall,
                )
                is RideStatus.Impossible -> Text(status.reason, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            if (isTransfer) {
                MinutesStepper(
                    label = "Correspondance à ${ride.boardLabel} (marge avant ce train, marche comprise)",
                    value = ride.transferMargin,
                    onChange = onMargin,
                )
            }
            ride.fallbackHeadway?.let { headway ->
                MinutesStepper(
                    label = "Fréquence de secours : utilisée seulement si le temps réel donne moins de 2 passages " +
                        "(sinon, le plus grand écart entre les passages connus est mesuré)",
                    value = headway,
                    min = 1,
                    onChange = onHeadway,
                )
            }
            if (!ride.typicalRide.isZero) {
                Text(
                    "Durée habituelle : ${ride.typicalRide.toMinutesCeil()} min (utilisée seulement si le temps réel manque)",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onEdit, enabled = !busy) { Text("Modifier") }
                TextButton(onClick = onRemove, enabled = !busy) { Text("Retirer") }
            }
        }
    }
}

/** Choix d'un train : ligne, puis gare de montée, puis gare de descente. */
@Composable
private fun PickerCard(state: OptionEditorState, vm: OptionEditorViewModel) {
    val picker = state.picker ?: return
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (picker.replaceIndex == null) "Ajouter un train" else "Modifier le train", style = MaterialTheme.typography.titleMedium)
            val lines = state.lines
            val line = picker.line
            when {
                lines == null -> Text("Chargement des lignes…", style = MaterialTheme.typography.bodySmall)
                line == null -> {
                    Text("1. Ligne", style = MaterialTheme.typography.bodyMedium)
                    LineChips(lines, selected = { false }, onClick = vm::pickLine)
                }
                else -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Ligne ${line.label}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = vm::cancelLine) { Text("Changer") }
                    }
                    val stops = state.stopsOf(line)
                    if (stops == null) {
                        Text("Chargement des gares…", style = MaterialTheme.typography.bodySmall)
                    } else {
                        StopChooser("2. Gare de montée", stops, picker.board, vm::pickBoard)
                        if (picker.board != null) {
                            StopChooser("3. Gare de descente", stops.filter { it.stopRef != picker.board.stopRef }, picker.alight, vm::pickAlight)
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = vm::cancelPicker) { Text("Annuler") }
                Button(onClick = vm::confirmPicker, enabled = picker.complete && !state.busy) { Text("Valider et vérifier (1 appel)") }
            }
        }
    }
}

/** Choix d'une gare dans la liste d'une ligne : saisie pour filtrer, puis toucher la gare. */
@Composable
private fun StopChooser(label: String, stops: List<LineStop>, selected: LineStop?, onSelect: (LineStop?) -> Unit) {
    if (selected != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$label : ${selected.name}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = { onSelect(null) }) { Text("Changer") }
        }
        return
    }
    var query by remember(label) { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        OutlinedTextField(query, { query = it }, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        val matches = stops.filter { it.name.normalizedForSearch().contains(query.normalizedForSearch()) }
        matches.take(8).forEach { stop ->
            Text(
                stop.name,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelect(stop) }
                    .padding(vertical = 8.dp, horizontal = 4.dp),
            )
        }
        if (matches.size > 8) Text("… ${matches.size - 8} autres : affiner la saisie", style = MaterialTheme.typography.bodySmall)
    }
}

/** « Exemple lundi : H 08:05 Taverny → 08:27 Épinay · attente 6 min · H 08:33 → 08:36 Saint-Denis ». */
internal fun exampleText(state: OptionEditorState): String? {
    val parts = state.segments.mapNotNull { item ->
        val ride = item.segment as? Segment.Ride ?: return@mapNotNull null
        val ok = item.status as? RideStatus.Ok ?: return null   // exemple complet seulement si tout est vérifié
        val wait = ok.wait?.takeIf { !it.isZero }?.let { "attente ${it.pretty()} · " }.orEmpty()
        "$wait${ride.lineLabel} ${HHMM.format(ok.departure)} ${ride.boardLabel} → ${HHMM.format(ok.arrival)} ${ride.alightLabel}"
    }
    return if (parts.isEmpty()) null else "Exemple (prochain jour de semaine) : " + parts.joinToString(" · ")
}

/** Compteur en minutes : « − 4 min + ». */
@Composable
private fun MinutesStepper(label: String, value: Duration, onChange: (Duration) -> Unit, min: Long = 0) {
    val minutes = value.toMinutesCeil()
    Column {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { onChange(Duration.ofMinutes(minutes - 1)) }, enabled = minutes > min) { Text("−") }
            Text("$minutes min", textAlign = TextAlign.Center, modifier = Modifier.width(80.dp), style = MaterialTheme.typography.titleMedium)
            OutlinedButton(onClick = { onChange(Duration.ofMinutes(minutes + 1)) }) { Text("+") }
        }
    }
}

/** Minutes arrondies au supérieur (les durées éditées sont toujours des minutes entières). */
private fun Duration.toMinutesCeil(): Long = (seconds + 59) / 60

/** Recherche insensible à la casse et aux accents (« epinay » trouve « Épinay - Villetaneuse »). */
private fun String.normalizedForSearch(): String =
    java.text.Normalizer.normalize(lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")
