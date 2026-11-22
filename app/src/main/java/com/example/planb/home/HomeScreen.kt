package com.example.planb.home

import com.example.planb.R
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.core.engine.Alert
import com.example.core.engine.Recommendation
import com.example.core.model.Itinerary
import com.example.core.model.Journey
import com.example.core.model.OptionPlan
import com.example.core.model.PlanStatus
import com.example.core.model.TrackedTrip
import com.example.core.config.JourneyRole
import com.example.planb.tracking.TrackingState
import com.example.planb.tracking.catchUpLabel
import com.example.planb.tracking.catchUpLine
import com.example.planb.tracking.notificationTitle
import com.example.planb.ui.PARIS
import com.example.planb.ui.createLabel
import com.example.planb.ui.hhmm
import com.example.planb.ui.pretty
import java.time.Instant
import java.time.format.DateTimeFormatter

private val HHMMSS = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(PARIS)

/**
 * Écran « Prochains départs ». Tirer la liste vers le bas rafraîchit, comme le bouton « Rafraîchir » ; l'indicateur
 * du haut s'affiche pendant tout chargement, quel que soit ce qui l'a déclenché.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: HomeUiState,
    onRefresh: () -> Unit,
    onSelectJourney: (Journey) -> Unit,
    onConfigure: () -> Unit,
    onTrack: (OptionPlan, Itinerary) -> Unit,
    modifier: Modifier = Modifier,
    /** Rattrapage : suivre un trajet conseillé plus tôt et déjà commencé (« Déjà en route ? »). */
    onCatchUp: (TrackedTrip) -> Unit = {},
    /** Suivi en cours : bandeau en haut de l'écran, et l'option suivie n'a plus de bouton « Suivre ». */
    tracking: TrackingState? = null,
    onOpenTracking: () -> Unit = {},
    /** En bas de la liste (ex. carte « Ajoute Plan B à ton écran d'accueil »). */
    footer: (@Composable () -> Unit)? = null,
) {
    PullToRefreshBox(isRefreshing = state.loading, onRefresh = onRefresh, modifier = modifier) {
        HomeContent(state, onRefresh, onSelectJourney, onConfigure, onTrack, tracking, onOpenTracking, onCatchUp, footer)
    }
}

@Composable
private fun HomeContent(
    state: HomeUiState,
    onRefresh: () -> Unit,
    onSelectJourney: (Journey) -> Unit,
    onConfigure: () -> Unit,
    onTrack: (OptionPlan, Itinerary) -> Unit,
    tracking: TrackingState?,
    onOpenTracking: () -> Unit,
    onCatchUp: (TrackedTrip) -> Unit,
    footer: (@Composable () -> Unit)?,
) {
    val trackedOptionId = tracking?.status?.trip?.option?.id
    var sheet by remember { mutableStateOf<AlertSheetContent?>(null) }
    var otherDepartures by remember { mutableStateOf<List<TrackedTrip>?>(null) }
    otherDepartures?.let { trips ->
        OtherDeparturesSheet(trips, onPick = { otherDepartures = null; onCatchUp(it) }, onDismiss = { otherDepartures = null })
    }
    val alerts = state.alerts
    val now = state.fetchedAt ?: Instant.now()
    sheet?.let { content ->
        val names = state.journey?.options.orEmpty().associate { it.id to it.name }
        AlertSheet(content, names, now, onDismiss = { sheet = null })
    }
    LazyColumn(
        // Toute la hauteur : le geste fonctionne aussi sous les cartes.
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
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
                    Button(onClick = onConfigure) { Text(JourneyRole.OUTBOUND.createLabel) }
                } else {
                    Text("Chargement des trajets…")
                }
            }
            return@LazyColumn
        }
        tracking?.let { item { TrackingBanner(it, onOpenTracking) } }
        item {
            if (state.journeys.size > 1) JourneySelector(state.journeys, journey, onSelectJourney)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = onRefresh, enabled = !state.loading) { Text("Rafraîchir") }
                Spacer(Modifier.width(12.dp))
                state.fetchedAt?.let { Text("Données de ${HHMMSS.format(it)}", style = MaterialTheme.typography.bodySmall) }
            }
        }
        val errors = stopErrorMessages(journey, state.stopErrors)
        if (errors.isNotEmpty()) {
            item {
                Column {
                    errors.forEach { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
                }
            }
        }
        item {
            val rec = state.recommendation
            val recAlerts = rec?.let { alerts.byOption[it.plan.option.id] }.orEmpty()
            RecommendationCard(
                rec, loading = state.loading, alerts = recAlerts,
                onTrack = rec?.takeIf { it.plan.option.id != trackedOptionId }?.let { r -> { onTrack(r.plan, r.itinerary) } },
            ) {
                sheet = AlertSheetContent("Info trafic · ${rec?.plan?.option?.name}", recAlerts)
            }
        }
        // Le reste de l'info trafic, juste sous « Partir à » : deux petits boutons, masqués s'il n'y a rien.
        if (alerts.onLines.isNotEmpty() || alerts.upcomingWorks.isNotEmpty() || alerts.failedLines.isNotEmpty()) {
            item {
                AlertButtons(
                    infoCount = alerts.onLines.size,
                    worksCount = alerts.upcomingWorks.size,
                    failedLines = alerts.failedLines,
                    onInfo = { sheet = AlertSheetContent(LINE_INFO_TITLE, alerts.onLines) },
                    onWorks = { sheet = AlertSheetContent("Travaux des 7 prochains jours", alerts.upcomingWorks) },
                )
            }
        }
        items(state.plans, key = { it.option.id }) { plan ->
            val optionAlerts = alerts.byOption[plan.option.id].orEmpty()
            OptionCard(
                plan, recommended = plan == state.recommendation?.plan, alerts = optionAlerts,
                tracked = plan.option.id == trackedOptionId,
                onTrack = { onTrack(plan, it) },
                recent = state.recentDepartures[plan.option.id].orEmpty(),
                onCatchUp = onCatchUp,
                onOtherDepartures = { otherDepartures = it },
            ) {
                sheet = AlertSheetContent("Info trafic · ${plan.option.name}", optionAlerts)
            }
        }
        footer?.let { item { it() } }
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
private fun RecommendationCard(
    rec: Recommendation?,
    loading: Boolean,
    alerts: List<Alert>,
    /** Null : option déjà suivie (pas de bouton). */
    onTrack: (() -> Unit)?,
    onAlerts: () -> Unit,
) {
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
                        "Arrivée ${rec.itinerary.arrival.hhmm()} · ${rec.itinerary.shownDuration.pretty()}" +
                            if (rec.itinerary.isEstimated) " · en partie estimé" else "",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    AlertBanner(alerts, onAlerts)
                    onTrack?.let { Button(onClick = it) { Text(TRACK_LABEL) } }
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
private fun OptionCard(
    plan: OptionPlan,
    recommended: Boolean,
    alerts: List<Alert>,
    tracked: Boolean,
    onTrack: (Itinerary) -> Unit,
    /** Départs récents déjà passés de cette option (rattrapage), du plus récent au plus ancien. */
    recent: List<TrackedTrip>,
    onCatchUp: (TrackedTrip) -> Unit,
    onOtherDepartures: (List<TrackedTrip>) -> Unit,
    onAlerts: () -> Unit,
) {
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
                    if (tracked) {
                        Text("Suivi en cours", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
                    }
                }
                StatusBadge(plan.status)
            }
            AlertBanner(alerts, onAlerts)
            if (itinerary != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Partir à ${itinerary.leaveAt.hhmm()} · arrivée ${itinerary.arrival.hhmm()} · ${itinerary.shownDuration.pretty()}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        painterResource(if (expanded) R.drawable.ic_expand_less else R.drawable.ic_expand_more),
                        contentDescription = if (expanded) "Replier" else "Déplier",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AnimatedVisibility(visible = expanded) {
                    Column {
                        ItineraryDetail(itinerary)
                        if (!tracked) {
                            OutlinedButton(onClick = { onTrack(itinerary) }, modifier = Modifier.padding(top = 8.dp)) {
                                Text(TRACK_LABEL)
                            }
                            CatchUpRow(recent, onCatchUp, onOtherDepartures)
                        }
                    }
                }
            }
            // Option sans itinéraire (ex. dernier train déjà pris) : rien à déplier, le rattrapage est affiché directement.
            if (itinerary == null && !tracked) CatchUpRow(recent, onCatchUp, onOtherDepartures)
            ProblemBanner(shownProblems(plan, hasAlertBanner = alerts.isNotEmpty()))
        }
    }
}

/** Raisons d'échec d'une option, dans un bloc comme le bandeau d'info trafic. Rien sans raison. */
@Composable
private fun ProblemBanner(problems: List<String>) {
    if (problems.isEmpty()) return
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            problems.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

/**
 * Rattrapage : « Déjà en route ? [Départ de 17:53] Autre départ ». Rien si aucun départ récent n'est connu
 * (l'app n'avait rien calculé avant le départ).
 */
@Composable
private fun CatchUpRow(recent: List<TrackedTrip>, onCatchUp: (TrackedTrip) -> Unit, onOther: (List<TrackedTrip>) -> Unit) {
    val latest = recent.firstOrNull() ?: return
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
        Text("Déjà en route ?", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.width(8.dp))
        FilledTonalButton(onClick = { onCatchUp(latest) }) { Text(latest.catchUpLabel()) }
        if (recent.size > 1) {
            TextButton(onClick = { onOther(recent) }) { Text("Autre départ") }
        }
    }
}

/** Liste des départs récents d'une option ; un appui démarre le suivi. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OtherDeparturesSheet(trips: List<TrackedTrip>, onPick: (TrackedTrip) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("Déjà en route ? · ${trips.first().option.name}", style = MaterialTheme.typography.titleLarge)
            Text("Choisis le départ que tu as pris.", style = MaterialTheme.typography.bodyMedium)
            trips.forEach { trip ->
                TextButton(onClick = { onPick(trip) }, modifier = Modifier.fillMaxWidth()) {
                    Text(trip.catchUpLine(), modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/** Rappel du trajet suivi, quand on consulte les autres options. */
@Composable
private fun TrackingBanner(tracking: TrackingState, onOpen: () -> Unit) {
    val status = tracking.status
    Card(
        Modifier.fillMaxWidth().clickable(onClick = onOpen),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Trajet en cours · ${status.trip.option.name}", style = MaterialTheme.typography.titleSmall)
                Text(status.notificationTitle(), style = MaterialTheme.typography.bodyMedium)
            }
            Text("Voir", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
}

internal const val TRACK_LABEL = "Suivre ce trajet"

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
    val shown = it.shownBreakdown()
    val parts = listOf(
        "Marche" to shown.walk,
        "Transport" to shown.ride,
        "Correspondance" to shown.transfer,
        "Attente" to shown.wait,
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

/**
 * Une étape de la chronologie. Suivi d'un trajet : [past] grise l'étape, [current] la surligne, [plannedTime] affiche
 * l'heure prévue barrée sous l'heure actuelle.
 */
@Composable
internal fun TimelineRow(step: TimelineStep, past: Boolean = false, current: Boolean = false, plannedTime: Instant? = null) {
    val color = when {
        past -> MaterialTheme.colorScheme.outline
        else -> when (step.kind) {
            StepKind.RIDE -> MaterialTheme.colorScheme.primary
            StepKind.TRANSFER, StepKind.WAIT -> MaterialTheme.colorScheme.tertiary
            StepKind.WALK -> MaterialTheme.colorScheme.onSurfaceVariant
            StepKind.ARRIVAL -> MaterialTheme.colorScheme.onSurface
        }
    }
    val rowModifier = if (current) {
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(8.dp)).padding(4.dp)
    } else Modifier.fillMaxWidth()
    Row(rowModifier) {
        Column(Modifier.width(52.dp)) {
            Text(
                step.time.hhmm(),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = if (past) MaterialTheme.colorScheme.outline else Color.Unspecified,
            )
            plannedTime?.let {
                Text(
                    it.hhmm(),
                    style = MaterialTheme.typography.bodySmall,
                    textDecoration = TextDecoration.LineThrough,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
        }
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
            step.detail?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = if (past) MaterialTheme.colorScheme.outline else Color.Unspecified)
            }
        }
    }
}
