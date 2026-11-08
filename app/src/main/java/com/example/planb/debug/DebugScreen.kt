package com.example.planb.debug

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.engine.Recommendation
import com.example.core.model.ArrivalSource
import com.example.core.model.Itinerary
import com.example.core.model.Journey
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

/** Durée arrondie à la minute : "6 min", "1 h 12 min". */
internal fun Duration.pretty(): String {
    val minutes = (seconds + 30) / 60
    return if (minutes < 60) "$minutes min" else "${minutes / 60} h %02d min".format(minutes % 60)
}

// ---------------------------------------------------------------------------------------------
// Chronologie d'un itinéraire : une ligne par étape (marche, correspondance, attente, trajet).
// Construite à part de l'affichage pour pouvoir être réutilisée (widget) et testée.
// ---------------------------------------------------------------------------------------------

internal enum class StepKind { WALK, TRANSFER, WAIT, RIDE, ARRIVAL }

internal data class TimelineStep(
    val time: Instant,
    val kind: StepKind,
    val title: String,
    val duration: Duration?,
    val detail: String?,
)

internal fun Itinerary.timeline(): List<TimelineStep> = buildList {
    for (leg in legs) {
        when (leg) {
            is Leg.WalkLeg -> add(TimelineStep(leg.start, StepKind.WALK, "Marche", leg.duration, leg.segment.label))
            is Leg.RideLeg -> {
                val station = leg.segment.boardLabel
                val quay = leg.platform?.let { "Voie $it" } ?: "Quai ${leg.segment.lineLabel}"
                if (leg.staysOnBoard) {
                    add(
                        TimelineStep(
                            leg.readyAt, StepKind.TRANSFER, "Rester dans le train", null,
                            "Ne pas descendre à $station : ce train s'arrête à ${leg.segment.alightLabel}",
                        ),
                    )
                } else {
                    if (!leg.transfer.isZero) {
                        val detail = if (leg.platform != null) "$station, vers voie ${leg.platform}" else station
                        add(TimelineStep(leg.readyAt - leg.transfer, StepKind.TRANSFER, "Correspondance", leg.transfer, detail))
                    }
                    if (!leg.wait.isZero) {
                        val title = if (leg.departureEstimated) "Attente (au plus)" else "Attente"
                        add(TimelineStep(leg.readyAt, StepKind.WAIT, title, leg.wait, "$quay, $station"))
                    }
                }
                val detail = buildString {
                    append("${leg.segment.boardLabel} → ${leg.segment.alightLabel}")
                    if (!leg.staysOnBoard) leg.platform?.let { append(" · voie $it") }
                    leg.destinationName?.let { append("\nDirection $it") }
                    if (leg.departureEstimated) {
                        val headway = leg.estimatedHeadway?.let { " (au pire 1 passage toutes les ${it.pretty()})" }.orEmpty()
                        append("\nDépart estimé, pas encore de temps réel$headway")
                    } else if (leg.arrivalSource == ArrivalSource.ESTIMATED) {
                        append("\nArrivée estimée (hors temps réel)")
                    }
                }
                add(TimelineStep(leg.departure, StepKind.RIDE, leg.segment.lineLabel, leg.rideDuration, detail))
            }
        }
    }
    add(TimelineStep(arrival, StepKind.ARRIVAL, "Arrivée", null, null))
}

// ---------------------------------------------------------------------------------------------

@Composable
fun DebugScreen(
    state: DebugUiState,
    onRefresh: () -> Unit,
    onSelectJourney: (Journey) -> Unit,
    onConfigure: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val journey = state.journey
        if (journey == null) {
            item {
                if (state.journeysLoaded) {
                    Text("Aucun trajet paramétré", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "Indique ton départ et ton arrivée : l'application te propose des options, " +
                            "puis te dit chaque jour laquelle prendre et quand partir.",
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                    Button(onClick = onConfigure) { Text("Créer l'aller") }
                } else {
                    Text("Chargement des trajets…")
                }
            }
            return@LazyColumn
        }
        item {
            if (state.journeys.size > 1) JourneySelector(state.journeys, journey, onSelectJourney)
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
                        Text("Erreur $stop : $msg", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        item { RecommendationCard(state.recommendation, loading = state.loading) }
        items(state.plans, key = { it.option.id }) { OptionCard(it, recommended = it == state.recommendation?.plan) }
    }
}

/** Bascule Aller / Retour (affichée quand les deux trajets existent). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun JourneySelector(journeys: List<Journey>, selected: Journey, onSelect: (Journey) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        journeys.forEachIndexed { index, journey ->
            SegmentedButton(
                selected = journey.id == selected.id,
                onClick = { onSelect(journey) },
                shape = SegmentedButtonDefaults.itemShape(index, journeys.size),
            ) { Text(journey.name) }
        }
    }
}

@Composable
private fun RecommendationCard(rec: Recommendation?, loading: Boolean) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            when {
                rec != null -> {
                    Text(
                        "Partir à ${rec.itinerary.leaveAt.hhmm()}",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text("via ${rec.plan.option.name}", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Arrivée ${rec.itinerary.arrival.hhmm()} · ${rec.itinerary.duration.pretty()}" +
                            if (rec.itinerary.isEstimated) " · en partie estimé" else "",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                loading -> Text("Calcul en cours…")
                else -> Text("Aucune option possible pour le moment.", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

/**
 * Carte d'une option, repliée par défaut : nom, statut et résumé (partir / arriver / durée).
 * Un appui déplie le détail (récapitulatif des temps et chronologie). L'état est conservé par option
 * (clé = id de l'option) lors des rafraîchissements et de la rotation de l'écran.
 */
@Composable
private fun OptionCard(plan: OptionPlan, recommended: Boolean) {
    var expanded by rememberSaveable(plan.option.id) { mutableStateOf(false) }
    val itinerary = plan.itineraries.firstOrNull()
    Card(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = itinerary != null) { expanded = !expanded },
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(plan.option.name, style = MaterialTheme.typography.titleLarge)
                    if (recommended) {
                        Text("Recommandée", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
                StatusBadge(plan.status)
            }
            if (itinerary != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Partir à ${itinerary.leaveAt.hhmm()} · arrivée ${itinerary.arrival.hhmm()} · ${itinerary.duration.pretty()}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    Text(if (expanded) "▲" else "▼", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                AnimatedVisibility(visible = expanded) { ItineraryDetail(itinerary) }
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
        PlanStatus.DEGRADED -> "en partie estimé" to Color(0xFFEF6C00)
        PlanStatus.IMPOSSIBLE -> "impossible" to MaterialTheme.colorScheme.error
    }
    Text(label, color = color, style = MaterialTheme.typography.labelLarge)
}

/** Détail dépliable d'un itinéraire : récapitulatif des temps puis chronologie étape par étape. */
@Composable
private fun ItineraryDetail(it: Itinerary) {
    Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        DurationSummary(it)
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        it.timeline().forEach { step -> TimelineRow(step) }
    }
}

/** Récapitulatif : marche / transport / correspondance / attente. */
@Composable
private fun DurationSummary(it: Itinerary) {
    val parts = listOf(
        "Marche" to it.walkTime,
        "Transport" to it.rideTime,
        "Correspondance" to it.transferTime,
        "Attente" to it.waitTime,
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        parts.forEach { (label, d) ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(d.pretty(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(label, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun TimelineRow(step: TimelineStep) {
    val color = when (step.kind) {
        StepKind.RIDE -> MaterialTheme.colorScheme.primary
        StepKind.TRANSFER, StepKind.WAIT -> MaterialTheme.colorScheme.tertiary
        StepKind.WALK -> MaterialTheme.colorScheme.onSurfaceVariant
        StepKind.ARRIVAL -> MaterialTheme.colorScheme.onSurface
    }
    Row(Modifier.fillMaxWidth()) {
        Text(
            step.time.hhmm(),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(52.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                buildString {
                    append(step.title)
                    step.duration?.let { append(" · ${it.pretty()}") }
                },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = color,
            )
            step.detail?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
