package fr.enorart.planb.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import fr.enorart.planb.R
import fr.enorart.planb.core.config.isTransfer
import fr.enorart.planb.core.model.LineStop
import fr.enorart.planb.core.model.Segment
import fr.enorart.planb.designsystem.component.PlanBBottomBar
import fr.enorart.planb.designsystem.component.PlanBButton
import fr.enorart.planb.designsystem.component.PlanBCard
import fr.enorart.planb.designsystem.component.PlanBOutlinedButton
import fr.enorart.planb.designsystem.component.PlanBSectionLabel
import fr.enorart.planb.designsystem.component.PlanBTextButton
import fr.enorart.planb.designsystem.component.PlanBTextField
import fr.enorart.planb.designsystem.theme.PlanBTheme
import fr.enorart.planb.ui.Bone
import fr.enorart.planb.ui.CardBones
import fr.enorart.planb.ui.ChipBones
import fr.enorart.planb.ui.LineBadge
import fr.enorart.planb.ui.ListBones
import fr.enorart.planb.ui.Skeleton
import fr.enorart.planb.ui.badgeHeight
import fr.enorart.planb.ui.hhmm
import fr.enorart.planb.ui.minutesCeil
import fr.enorart.planb.ui.pretty
import fr.enorart.planb.ui.rememberHaptics
import java.time.Duration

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
    val c = PlanBTheme.colors
    val t = PlanBTheme.typography
    val space = PlanBTheme.spacing
    Column(modifier) {
    Column(
        Modifier
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = space.screen)
            .padding(bottom = space.screen),
        verticalArrangement = Arrangement.spacedBy(space.ml),
    ) {
        if (!state.loaded) {
            if (state.error != null) Text(state.error, style = t.body, color = c.danger)
            else Skeleton("Chargement de l'option") {
                Column(verticalArrangement = Arrangement.spacedBy(space.ml)) {
                    // Champ « Nom de l'option ».
                    Bone(height = space.touchTarget, shape = PlanBTheme.shapes.segment)
                    CardBones()
                    CardBones()
                }
            }
            return@Column
        }
        PlanBTextField(
            state.name, vm::setName,
            label = "Nom de l'option",
            placeholder = "Nom automatique : les lignes",
            modifier = Modifier.fillMaxWidth(),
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

        PlanBOutlinedButton(
            "Ajouter un train",
            onClick = vm::startAddRide,
            enabled = !state.busy && state.picker == null,
            modifier = Modifier.fillMaxWidth(),
            icon = painterResource(R.drawable.ic_add),
        )

        if (state.picker == null) exampleText(state)?.let { Text(it, style = t.detail, color = c.onSurfaceMuted) }
        state.error?.let { Text(it, style = t.body, color = c.danger, modifier = Modifier.clickable(onClick = vm::dismissError)) }
    }
    // Barre fixe : « Enregistrer » vérifie d'abord les trains ajoutés ou modifiés (refus avec un message si l'un est
    // impossible), toujours à portée du pouce.
    PlanBBottomBar {
        PlanBButton(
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
    PlanBCard {
        Column(Modifier.padding(PlanBTheme.spacing.ml)) {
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
    val c = PlanBTheme.colors
    val t = PlanBTheme.typography
    val space = PlanBTheme.spacing
    PlanBCard {
        Column(Modifier.padding(space.ml), verticalArrangement = Arrangement.spacedBy(space.s)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Logo de la ligne, puis « montée → descente ».
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(space.s)) {
                    LineBadge(ride.lineRef, ride.lineLabel, height = badgeHeight(t.bodyStrong))
                    Text("${ride.boardLabel} → ${ride.alightLabel}", style = t.bodyStrong)
                }
                IconButton(onClick = onEdit, enabled = !busy) {
                    Icon(painterResource(R.drawable.ic_edit), contentDescription = "Modifier le train ${ride.lineLabel}")
                }
                IconButton(onClick = onRemove, enabled = !busy) {
                    Icon(
                        painterResource(R.drawable.ic_delete),
                        contentDescription = "Retirer le train ${ride.lineLabel}",
                        tint = if (busy) LocalContentColor.current else c.danger,
                    )
                }
            }
            when (status) {
                RideStatus.Trusted -> Unit
                RideStatus.Unchecked -> Text("À vérifier", style = t.detail, color = c.onSurfaceMuted)
                is RideStatus.Ok -> CheckedLabel(
                    "Vérifié · exemple ${status.departure.hhmm()} → ${status.arrival.hhmm()}",
                    color = c.onTime, style = t.detail,
                )
                is RideStatus.Impossible -> Text(status.reason, color = c.danger, style = t.detail)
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
                PlanBTextButton(if (advanced) "Masquer les réglages avancés" else "Réglages avancés", onClick = { advanced = !advanced })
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
                        Text("Durée habituelle : ${ride.typicalRide.minutesCeil()} min", style = t.body)
                        Text("Utilisée si le temps réel manque.", style = t.detail, color = c.onSurfaceMuted)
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
    val c = PlanBTheme.colors
    val t = PlanBTheme.typography
    val space = PlanBTheme.spacing
    ModalBottomSheet(
        onDismissRequest = vm::cancelPicker,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surface,
        contentColor = c.onSurface,
    ) {
        Column(Modifier.fillMaxWidth().imePadding()) {
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = space.screen),
                verticalArrangement = Arrangement.spacedBy(space.s),
            ) {
                Text(if (picker.replaceIndex == null) "Ajouter un train" else "Modifier le train", style = t.screenTitle)
                val lines = state.lines
                val line = picker.line
                when {
                    lines == null -> Skeleton("Chargement des lignes") { ChipBones() }
                    line == null -> {
                        PlanBSectionLabel("1. Ligne")
                        LineChips(lines, selected = { false }, onClick = vm::pickLine)
                    }
                    else -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(space.s)) {
                                Text("Ligne", style = t.body)
                                LineBadge(line.refs.first(), line.label)
                            }
                            PlanBTextButton("Changer", onClick = vm::cancelLine)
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
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = space.screen, vertical = space.ml),
                horizontalArrangement = Arrangement.spacedBy(space.ml),
            ) {
                PlanBOutlinedButton("Annuler", onClick = vm::cancelPicker, modifier = Modifier.weight(1f))
                PlanBButton(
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
    val t = PlanBTheme.typography
    val space = PlanBTheme.spacing
    if (selected != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$label : ${selected.name}", style = t.body, modifier = Modifier.weight(1f))
            PlanBTextButton("Changer", onClick = { onSelect(null) })
        }
        return
    }
    var query by remember(label) { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(space.xxxs)) {
        PlanBTextField(query, { query = it }, label = label, modifier = Modifier.fillMaxWidth())
        // Recherche souple (tirets, accents, abréviations, petites fautes), meilleurs résultats d'abord.
        val matches = searchByName(stops, query) { it.name }
        matches.take(8).forEach { stop ->
            Text(
                stop.name,
                style = t.body,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelect(stop) }
                    .padding(vertical = space.s, horizontal = space.xxs),
            )
        }
        if (matches.size > 8) {
            Text("… ${matches.size - 8} autres : affiner la saisie", style = t.detail, color = PlanBTheme.colors.onSurfaceMuted)
        }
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
    val t = PlanBTheme.typography
    val space = PlanBTheme.spacing
    Column {
        Text(label, style = t.body)
        help?.let { Text(it, style = t.detail, color = PlanBTheme.colors.onSurfaceMuted) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            PlanBOutlinedButton("−", onClick = { onChange(Duration.ofMinutes(minutes - 1)) }, enabled = minutes > min)
            // Largeur minimale (2 zones tactiles), élargie en grande police plutôt que de couper « 10 min ».
            Text(
                "$minutes min",
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.widthIn(min = space.touchTarget * 2).padding(horizontal = space.xxs),
                style = t.bodyStrong,
            )
            PlanBOutlinedButton("+", onClick = { onChange(Duration.ofMinutes(minutes + 1)) })
        }
    }
}
