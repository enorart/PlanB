package com.example.planb.settings

import androidx.compose.runtime.LaunchedEffect
import com.example.planb.ui.rememberHaptics
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ExperimentalMaterial3Api
import com.example.planb.R
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import com.example.planb.ui.ProgressButton
import com.example.planb.ui.BottomActionBar
import com.example.planb.ui.LineBadge
import com.example.planb.ui.badgeHeight
import com.example.planb.ui.Skeleton
import com.example.planb.ui.Bone
import com.example.planb.ui.CardBones
import com.example.planb.ui.ChipBones
import com.example.planb.ui.ListBones
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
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
import com.example.planb.ui.hhmm
import com.example.planb.ui.minutesCeil
import com.example.planb.ui.pretty
import java.time.Duration

private val OK_GREEN = Color(0xFF2E7D32)

/**
 * Éditeur d'une option : segments (marches et trains), réglages, vérification de chaque train par le calculateur.
 * Sert à créer une option à la main et à modifier n'importe quelle option.
 */
@Composable
fun OptionEditorScreen(
    state: OptionEditorState,
    vm: OptionEditorViewModel,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    LaunchedEffect(state.error) { if (state.error != null) haptics.reject() }
    Column(modifier) {
    Column(
        Modifier
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!state.loaded) {
            if (state.error != null) Text(state.error)
            else Skeleton("Chargement de l'option") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Bone(height = 56.dp, shape = RoundedCornerShape(4.dp))
                    CardBones()
                    CardBones()
                }
            }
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
                // Sans transport, les marches (départ → ?, ? → arrivée) n'ont pas encore de sens : masquées.
                is Segment.Walk -> if (state.rides.isNotEmpty()) WalkCard(segment) { vm.setWalk(index, it) }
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
        }

        OutlinedButton(
            onClick = vm::startAddRide,
            enabled = !state.busy && state.picker == null,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Ajouter un train") }

        if (state.picker == null) exampleText(state)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.clickable(onClick = vm::dismissError)) }
    }
    // Barre fixe : « Enregistrer » vérifie d'abord les trains ajoutés ou modifiés (refus avec un message si l'un est
    // impossible), toujours à portée du pouce.
    BottomActionBar {
        ProgressButton(
            "Enregistrer",
            onClick = vm::save,
            enabled = state.loaded && state.rides.isNotEmpty() && state.picker == null,
            busy = state.busy && state.picker == null,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    }
    // Choix d'un train : tiroir qui monte du bas, ses boutons à la place de « Enregistrer ».
    if (state.picker != null) PickerSheet(state, vm)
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Logo de la ligne, puis « montée → descente ».
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LineBadge(ride.lineRef, ride.lineLabel, height = badgeHeight(MaterialTheme.typography.titleMedium))
                    Text("${ride.boardLabel} → ${ride.alightLabel}", style = MaterialTheme.typography.titleMedium)
                }
                IconButton(onClick = onEdit, enabled = !busy) {
                    Icon(painterResource(R.drawable.ic_edit), contentDescription = "Modifier le train ${ride.lineLabel}")
                }
                IconButton(onClick = onRemove, enabled = !busy) {
                    Icon(
                        painterResource(R.drawable.ic_delete),
                        contentDescription = "Retirer le train ${ride.lineLabel}",
                        tint = if (busy) LocalContentColor.current else MaterialTheme.colorScheme.error,
                    )
                }
            }
            when (status) {
                RideStatus.Trusted -> Unit
                RideStatus.Unchecked -> Text("À vérifier", style = MaterialTheme.typography.bodySmall)
                is RideStatus.Ok -> CheckedLabel(
                    "Vérifié · exemple ${status.departure.hhmm()} → ${status.arrival.hhmm()}",
                    color = OK_GREEN, style = MaterialTheme.typography.bodySmall,
                )
                is RideStatus.Impossible -> Text(status.reason, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            if (isTransfer) {
                MinutesStepper(
                    label = "Marge de correspondance à ${ride.boardLabel}",
                    help = "Marche comprise",
                    value = ride.transferMargin,
                    onChange = onMargin,
                )
            }
            // Réglages rarement utiles : repliés.
            val hasAdvanced = ride.fallbackHeadway != null || !ride.typicalRide.isZero
            if (hasAdvanced) {
                var advanced by rememberSaveable(ride.lineRef, ride.boardStopRef, ride.alightStopRef) { mutableStateOf(false) }
                TextButton(onClick = { advanced = !advanced }) {
                    Text(if (advanced) "Masquer les réglages avancés" else "Réglages avancés")
                }
                if (advanced) {
                    ride.fallbackHeadway?.let { headway ->
                        MinutesStepper(
                            label = "Fréquence de secours",
                            help = "Utilisée si le temps réel donne moins de 2 passages.",
                            value = headway,
                            min = 1,
                            onChange = onHeadway,
                        )
                    }
                    if (!ride.typicalRide.isZero) {
                        Text("Durée habituelle : ${ride.typicalRide.minutesCeil()} min", style = MaterialTheme.typography.bodyMedium)
                        Text("Utilisée si le temps réel manque.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

/**
 * Choix d'un train (ajout ou modification) dans un tiroir : ligne, puis gare de montée, puis gare de descente.
 * « Annuler » et « Valider » restent en bas, à la place de « Enregistrer » ; « Valider » vérifie le train (1 appel).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PickerSheet(state: OptionEditorState, vm: OptionEditorViewModel) {
    val picker = state.picker ?: return
    ModalBottomSheet(onDismissRequest = vm::cancelPicker, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().imePadding()) {
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(if (picker.replaceIndex == null) "Ajouter un train" else "Modifier le train", style = MaterialTheme.typography.titleLarge)
                val lines = state.lines
                val line = picker.line
                when {
                    lines == null -> Skeleton("Chargement des lignes") { ChipBones() }
                    line == null -> {
                        Text("1. Ligne", style = MaterialTheme.typography.bodyMedium)
                        LineChips(lines, selected = { false }, onClick = vm::pickLine)
                    }
                    else -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Ligne", style = MaterialTheme.typography.bodyMedium)
                                LineBadge(line.refs.first(), line.label)
                            }
                            TextButton(onClick = vm::cancelLine) { Text("Changer") }
                        }
                        val stops = state.stopsOf(line)
                        if (stops == null) {
                            Skeleton("Chargement des gares") { ListBones() }
                        } else {
                            StopChooser("2. Gare de montée", stops, picker.board, vm::pickBoard)
                            if (picker.board != null) {
                                StopChooser("3. Gare de descente", stops.filter { it.stopRef != picker.board.stopRef }, picker.alight, vm::pickAlight)
                            }
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(onClick = vm::cancelPicker, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("Annuler") }
                ProgressButton(
                    "Valider",
                    onClick = vm::confirmPicker,
                    enabled = picker.complete,
                    busy = state.busy,
                    modifier = Modifier.weight(1f),
                )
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
        // Recherche souple (tirets, accents, abréviations, petites fautes), meilleurs résultats d'abord.
        val matches = searchByName(stops, query) { it.name }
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
        "$wait${ride.lineLabel} ${ok.departure.hhmm()} ${ride.boardLabel} → ${ok.arrival.hhmm()} ${ride.alightLabel}"
    }
    return if (parts.isEmpty()) null else "Exemple (prochain jour de semaine) : " + parts.joinToString(" · ")
}

/** Compteur en minutes : « − 4 min + ». */
@Composable
private fun MinutesStepper(label: String, value: Duration, onChange: (Duration) -> Unit, min: Long = 0, help: String? = null) {
    val minutes = value.minutesCeil()
    Column {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        help?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { onChange(Duration.ofMinutes(minutes - 1)) }, enabled = minutes > min) { Text("−") }
            // 80 dp, élargi en grande police plutôt que de couper « 10 min ».
            Text(
                "$minutes min",
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.widthIn(min = 80.dp).padding(horizontal = 4.dp),
                style = MaterialTheme.typography.titleMedium,
            )
            OutlinedButton(onClick = { onChange(Duration.ofMinutes(minutes + 1)) }) { Text("+") }
        }
    }
}
