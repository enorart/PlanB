package com.example.planb.tracking

import com.example.planb.ui.rememberHaptics
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import com.example.planb.R
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.engine.TripPhase
import com.example.core.model.Journey
import com.example.planb.home.AlertBanner
import com.example.planb.home.AlertSheet
import com.example.planb.home.AlertSheetContent
import com.example.planb.home.LINE_INFO_TITLE
import com.example.planb.home.TimelineRow
import com.example.planb.home.stopErrorMessages
import com.example.planb.ui.hhmm
import com.example.planb.ui.OptionTitle
import com.example.planb.ui.text
import kotlinx.coroutines.delay
import java.time.Instant


/**
 * Écran « Trajet en cours » : arrivée à jour, où l'on en est, chronologie (étape en cours surlignée), changements de
 * train et info trafic des lignes restantes. Tirer vers le bas rafraîchit.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackingScreen(
    state: TrackingState,
    onRefresh: () -> Unit,
    onMissed: (segmentIndex: Int) -> Unit,
    onTakenEarlier: (segmentIndex: Int, journeyRef: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    // L'heure avance entre deux rafraîchissements : la phase affichée (« dans 4 min ») suit l'horloge.
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000)
            now = Instant.now()
        }
    }
    var sheet by remember { mutableStateOf<AlertSheetContent?>(null) }
    val haptics = rememberHaptics()
    val takenEarlier = { index: Int, ref: String -> haptics.confirm(); onTakenEarlier(index, ref) }
    val status = state.status
    val option = status.trip.option
    sheet?.let { AlertSheet(it, mapOf(option.id to option.name), now, onDismiss = { sheet = null }) }
    var earlierSheet by remember { mutableStateOf<EarlierChoice?>(null) }
    earlierSheet?.let { choice ->
        EarlierTrainsSheet(
            choice,
            onPick = { earlierSheet = null; takenEarlier(choice.segmentIndex, it) },
            onDismiss = { earlierSheet = null },
        )
    }

    val missed = status.missableRides(now)
    val earlier = status.earlierChoice(now)

    PullToRefreshBox(isRefreshing = state.loading, onRefresh = onRefresh, modifier = modifier) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Header(state, now) { sheet = AlertSheetContent("Info trafic · ${option.name}", state.alerts) } }
            if (state.lineAlerts.isNotEmpty()) {
                item {
                    TextButton(onClick = { sheet = AlertSheetContent(LINE_INFO_TITLE, state.lineAlerts) }) {
                        Icon(painterResource(R.drawable.ic_info), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                        Text("$LINE_INFO_TITLE (${state.lineAlerts.size})")
                    }
                }
            }
            val errors = stopErrorMessages(Journey(status.trip.journeyId, option.name, listOf(option)), state.stopErrors)
            if (errors.isNotEmpty()) {
                item {
                    Column { errors.forEach { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) } }
                }
            }
            val changes = status.trip.changes.takeLast(3).reversed()
            if (changes.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Changements", style = MaterialTheme.typography.titleSmall)
                        changes.forEach { Text(it.text(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.tertiary) }
                    }
                }
            }
            val timeline = status.trackedTimeline(now)
            itemsIndexed(timeline) { index, tracked ->
                TimelineRow(
                    tracked.step,
                    past = tracked.state == StepState.PAST,
                    current = tracked.state == StepState.CURRENT,
                    plannedTime = tracked.plannedTime,
                    isLast = index == timeline.lastIndex,
                    gapBelow = 12.dp,   // espacement de la liste
                )
            }
            item {
                state.fetchedAt?.let {
                    // Le suivi se rafraîchit seul : on le dit, plutôt qu'une heure à la seconde.
                    Text("${updatedText(it, now)} · automatique", style = MaterialTheme.typography.bodySmall)
                }
                // Ce qu'on peut avoir à signaler en route, empilé sous la chronologie, seulement quand ça s'applique :
                // « J'ai pris le RER D de 18:33 » (correspondance plus rapide que la marge), « J'ai raté le H de 18:02 » (prochain
                // train, ou parti depuis moins de 2 min : plusieurs boutons possibles).
                if (missed.isNotEmpty() || earlier != null) {
                    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        earlier?.let { EarlierRow(it, takenEarlier) { earlierSheet = it } }
                        missed.forEach { (index, label) ->
                            OutlinedButton(onClick = { haptics.confirm(); onMissed(index) }, modifier = Modifier.fillMaxWidth()) { Text(label) }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

/** « J'ai pris le RER D de 18:33 » (et « Autre » s'il y a plusieurs trains d'avant). */
@Composable
private fun EarlierRow(choice: EarlierChoice, onTakenEarlier: (Int, String) -> Unit, onOther: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        FilledTonalButton(
            onClick = { onTakenEarlier(choice.segmentIndex, choice.trains.first().journeyRef) },
            modifier = Modifier.weight(1f),
        ) { Text(choice.buttonLabel()) }
        if (choice.trains.size > 1) {
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = onOther) { Text("Autre") }
        }
    }
}

/** « Quel train as-tu pris ? » : trains d'avant du segment, un appui les choisit. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EarlierTrainsSheet(choice: EarlierChoice, onPick: (journeyRef: String) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("Quel train as-tu pris ?", style = MaterialTheme.typography.titleLarge)
            Text("Plus tôt que le ${choice.lineLabel} prévu.", style = MaterialTheme.typography.bodyMedium)
            choice.trains.forEach { train ->
                TextButton(onClick = { onPick(train.journeyRef) }, modifier = Modifier.fillMaxWidth()) {
                    Text(train.line(choice.lineLabel), modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun Header(state: TrackingState, now: Instant, onAlerts: () -> Unit) {
    val status = state.status
    val delay = status.arrivalDelayText
    val delayColor = when {
        delay == "à l'heure" || delay.endsWith("d'avance") -> Color(0xFF2E7D32)
        else -> Color(0xFFEF6C00)
    }
    val problem = status.problem
    val arrived = status.phase == TripPhase.ARRIVED
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            OptionTitle(status.trip.option, MaterialTheme.typography.titleSmall)
            if (problem == null) {
                val headline = status.headline(now)
                Text(headline.title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                val detail = listOfNotNull(headline.detail, delay.takeIf { arrived }).joinToString(" · ")
                if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodyLarge)
                if (!arrived) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                        Text("Arrivée ${status.itinerary.arrival.hhmm()}", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.width(8.dp))
                        Text(delay, color = delayColor, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
            } else {
                Text("Arrivée inconnue", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(problem.text(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            AlertBanner(state.alerts, onAlerts)
        }
    }
}
