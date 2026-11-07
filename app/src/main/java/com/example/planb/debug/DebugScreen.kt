package com.example.planb.debug

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.model.ArrivalSource
import com.example.core.model.Itinerary
import com.example.core.model.Leg
import com.example.core.model.OptionPlan
import com.example.core.model.PlanStatus
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val PARIS = ZoneId.of("Europe/Paris")
private val HHMM = DateTimeFormatter.ofPattern("HH:mm").withZone(PARIS)
private val HHMMSS = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(PARIS)

private fun Instant.hhmm() = HHMM.format(this)
private fun Duration.min() = "${toMinutes()} min"

@Composable
fun DebugScreen(state: DebugUiState, onRefresh: () -> Unit, modifier: Modifier = Modifier) {
    LazyColumn(
        modifier = modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("Plan B — ${state.journey.name}", style = MaterialTheme.typography.headlineMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = onRefresh, enabled = !state.loading) { Text("Rafraîchir") }
                Spacer(Modifier.width(12.dp))
                if (state.loading) {
                    CircularProgressIndicator(Modifier.size(24.dp))
                } else {
                    state.fetchedAt?.let { Text("Données de ${HHMMSS.format(it)}", style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
        if (state.stopErrors.isNotEmpty()) {
            item {
                Column {
                    state.stopErrors.forEach { (stop, msg) ->
                        Text("⚠ $stop : $msg", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        items(state.plans) { OptionCard(it) }
    }
}

@Composable
private fun OptionCard(plan: OptionPlan) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(plan.option.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                StatusBadge(plan.status)
            }
            plan.itineraries.forEachIndexed { i, it ->
                if (i > 0) HorizontalDivider()
                ItineraryBlock(it, highlighted = i == 0)
            }
            plan.problems.forEach {
                Text("• $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun StatusBadge(status: PlanStatus) {
    val (label, color) = when (status) {
        PlanStatus.OK -> "temps réel" to Color(0xFF2E7D32)
        PlanStatus.DEGRADED -> "estimé" to Color(0xFFEF6C00)
        PlanStatus.IMPOSSIBLE -> "impossible" to MaterialTheme.colorScheme.error
    }
    Text(label, color = color, style = MaterialTheme.typography.labelLarge)
}

@Composable
private fun ItineraryBlock(it: Itinerary, highlighted: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            "Partir à ${it.leaveAt.hhmm()} → arrivée ${it.arrival.hhmm()}  (${it.duration.min()})",
            style = if (highlighted) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
            fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Normal,
        )
        it.legs.forEachIndexed { i, leg ->
            val text = when (leg) {
                is Leg.WalkLeg -> "🚶 ${leg.segment.label} : ${leg.start.hhmm()} → ${leg.end.hhmm()}"
                is Leg.RideLeg -> buildString {
                    if (i > 0 && !leg.wait.isZero) append("   attente ${leg.wait.min()}\n")
                    append("🚆 ${leg.segment.lineLabel} ${leg.departure.hhmm()} ${leg.segment.boardLabel}")
                    append(" → ${leg.arrival.hhmm()} ${leg.segment.alightLabel}")
                    if (leg.arrivalSource == ArrivalSource.ESTIMATED) append(" (estimé)")
                    leg.destinationName?.let { append("\n   direction $it") }
                }
            }
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
