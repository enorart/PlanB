package com.example.planb.home

import com.example.planb.ui.rememberHaptics
import com.example.planb.ui.ClickableCard
import com.example.planb.tracking.updatedText
import kotlinx.coroutines.delay
import androidx.compose.runtime.LaunchedEffect
import com.example.planb.R
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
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
import com.example.planb.ui.createLabel
import com.example.planb.ui.Skeleton
import com.example.planb.ui.CardBones
import com.example.planb.ui.isLargeFont
import com.example.planb.ui.FittedLabel
import com.example.planb.ui.OptionTitle
import com.example.planb.ui.LineBadge
import com.example.planb.ui.LocalLineVisuals
import com.example.planb.ui.badgeHeight
import com.example.planb.ui.toColorOrNull
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.draw.alpha
import com.example.planb.ui.hhmm
import com.example.planb.ui.pretty
import java.time.Instant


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
    // L'heure avance entre deux rafraîchissements : « Mis à jour il y a 2 min » suit l'horloge.
    var clock by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000)
            clock = Instant.now()
        }
    }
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
                    // Lecture des trajets : la forme de l'accueil à venir, plutôt qu'un texte.
                    Skeleton("Chargement des trajets") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { CardBones(hero = true); CardBones(); CardBones() }
                    }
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
                state.fetchedAt?.let { Text(updatedText(it, clock), style = MaterialTheme.typography.bodySmall) }
            }
        }
        val errors = stopErrorMessages(journey, state.stopErrors)
        if (errors.isNotEmpty()) item { StopErrorBanner(errors, onRetry = onRefresh, retryEnabled = !state.loading) }
        // La recommandation est la carte de l'option recommandée, en grand (plus de doublon dans la liste).
        val rec = state.recommendation
        item {
            if (rec != null) {
                val recAlerts = alerts.byOption[rec.plan.option.id].orEmpty()
                OptionCard(
                    rec.plan, itinerary = rec.itinerary, hero = true, alerts = recAlerts,
                    tracked = rec.plan.option.id == trackedOptionId,
                    onTrack = { onTrack(rec.plan, it) },
                    recent = state.recentDepartures[rec.plan.option.id].orEmpty(),
                    onCatchUp = onCatchUp,
                    onOtherDepartures = { otherDepartures = it },
                ) { sheet = AlertSheetContent("Info trafic · ${rec.plan.option.name}", recAlerts) }
            } else if (state.loading) {
                // Premier calcul : squelette de la carte « Partir à » (et des autres options s'il n'y en a pas encore).
                Skeleton("Calcul des départs") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        CardBones(hero = true)
                        if (state.plans.isEmpty()) { CardBones(); CardBones() }
                    }
                }
            } else {
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Text(
                        "Aucune option possible pour le moment.",
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(16.dp),
                    )
                }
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
        val others = state.plans.filter { it.option.id != rec?.plan?.option?.id }
        if (others.isNotEmpty() && rec != null) {
            item { Text("Autres options", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp)) }
        }
        items(others, key = { it.option.id }) { plan ->
            val optionAlerts = alerts.byOption[plan.option.id].orEmpty()
            OptionCard(
                plan, alerts = optionAlerts, modifier = Modifier.animateItem(),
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

/** Erreurs des gares : un seul bandeau, avec « Réessayer ». */
@Composable
private fun StopErrorBanner(messages: List<String>, onRetry: () -> Unit, retryEnabled: Boolean) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { messages.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) } }
            TextButton(onClick = onRetry, enabled = retryEnabled) { Text("Réessayer") }
        }
    }
}

/** Bascule Aller / Retour (affichée quand les deux trajets existent). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun JourneySelector(journeys: List<Journey>, selected: Journey, onSelect: (Journey) -> Unit) {
    val haptics = rememberHaptics()
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        journeys.forEachIndexed { index, journey ->
            SegmentedButton(
                selected = journey.id == selected.id,
                onClick = { if (journey.id != selected.id) haptics.tick(); onSelect(journey) },
                shape = SegmentedButtonDefaults.itemShape(index, journeys.size),
            ) { FittedLabel(journey.name) }
        }
    }
}

/**
 * Carte d'une option, repliée par défaut. [hero] : l'option recommandée, en grand (« Partir à 17:52 », via, arrivée,
 * « Suivre ce trajet » visible sans déplier). Sinon : nom, puis l'heure de départ en gros et l'arrivée à côté.
 * Un appui déplie le détail (récapitulatif des temps et chronologie). L'état est conservé par option
 * (clé = id de l'option) lors des rafraîchissements et de la rotation de l'écran.
 */
@Composable
private fun OptionCard(
    plan: OptionPlan,
    alerts: List<Alert>,
    tracked: Boolean,
    onTrack: (Itinerary) -> Unit,
    /** Départs récents déjà passés de cette option (rattrapage), du plus récent au plus ancien. */
    recent: List<TrackedTrip>,
    onCatchUp: (TrackedTrip) -> Unit,
    onOtherDepartures: (List<TrackedTrip>) -> Unit,
    itinerary: Itinerary? = plan.itineraries.firstOrNull(),
    hero: Boolean = false,
    modifier: Modifier = Modifier,
    onAlerts: () -> Unit,
) {
    var expanded by rememberSaveable(plan.option.id) { mutableStateOf(false) }
    ClickableCard(
        onClick = if (itinerary != null) ({ expanded = !expanded }) else null,
        modifier = modifier.fillMaxWidth(),
        colors = if (hero) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer) else CardDefaults.cardColors(),
    ) {
        Column(Modifier.padding(if (hero) 16.dp else 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (hero && itinerary != null) {
                Text("Partir à ${itinerary.leaveAt.hhmm()}", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                OptionTitle(plan.option, MaterialTheme.typography.titleMedium, prefix = "via")
                Text(
                    "Arrivée ${itinerary.arrival.hhmm()} · ${itinerary.shownDuration.pretty()}" +
                        if (itinerary.isEstimated) " · en partie estimé" else "",
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OptionTitle(plan.option, MaterialTheme.typography.titleMedium, Modifier.weight(1f))
                    StatusBadge(plan.status)
                }
                if (itinerary != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // Grande police : l'arrivée passe sous l'heure de départ au lieu de se coincer à côté.
                        FlowRow(
                            Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            itemVerticalAlignment = Alignment.Bottom,
                        ) {
                            Text(itinerary.leaveAt.hhmm(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            Text(
                                "arrivée ${itinerary.arrival.hhmm()} · ${itinerary.shownDuration.pretty()}",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 2.dp),
                            )
                        }
                        ExpandIcon(expanded)
                    }
                }
            }
            if (tracked && !hero) Text("Suivi en cours", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
            AlertBanner(alerts, onAlerts)
            if (itinerary != null) {
                // Carte principale : « Suivre ce trajet » visible sans déplier, le chevron à droite.
                if (hero) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!tracked) Button(onClick = { onTrack(itinerary) }) { Text(TRACK_LABEL) }
                        else Text("Suivi en cours", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.tertiary)
                        Spacer(Modifier.weight(1f))
                        ExpandIcon(expanded)
                    }
                }
                AnimatedVisibility(visible = expanded) {
                    Column {
                        ItineraryDetail(itinerary)
                        if (!tracked) {
                            if (!hero) {
                                OutlinedButton(onClick = { onTrack(itinerary) }, modifier = Modifier.padding(top = 8.dp)) {
                                    Text(TRACK_LABEL)
                                }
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

/** Chevron « voir le détail » / « replier le détail ». */
@Composable
private fun ExpandIcon(expanded: Boolean) {
    Icon(
        painterResource(if (expanded) R.drawable.ic_expand_less else R.drawable.ic_expand_more),
        contentDescription = if (expanded) "Replier le détail" else "Voir le détail",
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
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
    // Grande police : les boutons passent à la ligne au lieu de s'écraser.
    FlowRow(
        modifier = Modifier.padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Déjà en route ?", style = MaterialTheme.typography.bodyMedium)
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
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                OptionTitle(status.trip.option, MaterialTheme.typography.titleSmall, prefix = "Trajet en cours ·")
                Text(status.notificationTitle(), style = MaterialTheme.typography.bodyMedium)
            }
            Text("Voir", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
}

/** Espace insécable. */
private const val NBSP = '\u00A0'

/**
 * Rail vertical d'une étape, façon Google Maps : un rond creux à l'heure de l'étape, puis jusqu'au rond suivant une
 * barre pleine à la couleur de la ligne (train) ou des pointillés gris (marche, correspondance, attente). Grisé pour
 * une étape passée du suivi. Le rond est centré sur la première ligne de texte, quelle que soit la taille de police.
 */
@Composable
private fun TimelineRail(step: TimelineStep, past: Boolean, isLast: Boolean, gapBelow: Dp) {
    val visuals = LocalLineVisuals.current
    val outline = MaterialTheme.colorScheme.outline
    val lineColor = when {
        past -> outline
        else -> step.lineRef?.let { visuals.color(it)?.toColorOrNull() } ?: MaterialTheme.colorScheme.primary
    }
    val dots = if (past) outline else MaterialTheme.colorScheme.onSurfaceVariant
    val ring = if (past) outline else MaterialTheme.colorScheme.onSurface
    val firstLine = with(LocalDensity.current) { MaterialTheme.typography.bodyMedium.lineHeight.toDp() }
    Canvas(Modifier.width(24.dp).fillMaxHeight()) {
        val cx = size.width / 2
        val cy = firstLine.toPx() / 2
        val radius = 5.dp.toPx()
        if (!isLast) {
            val start = cy + radius
            // Jusqu'au haut du rond de l'étape suivante (même position dans sa ligne), espace entre les lignes compris.
            val end = size.height + gapBelow.toPx() + cy - radius
            if (step.kind == StepKind.RIDE) {
                drawLine(lineColor, Offset(cx, start), Offset(cx, end), strokeWidth = 6.dp.toPx())
            } else {
                val spacing = 7.dp.toPx()
                var y = start + spacing / 2
                while (y < end - 1.dp.toPx()) {
                    drawCircle(dots, radius = 2.dp.toPx(), center = Offset(cx, y))
                    y += spacing
                }
            }
        }
        drawCircle(ring, radius = radius, center = Offset(cx, cy), style = Stroke(width = 2.5.dp.toPx()))
    }
}

internal const val TRACK_LABEL = "Suivre ce trajet"

/**
 * Statut d'une option, seulement s'il y a quelque chose à signaler : « ~ estimé » discret (souvent le métro, au-delà de
 * son temps réel), « impossible » en rouge. Le temps réel est la norme : rien n'est affiché.
 */
@Composable
private fun StatusBadge(status: PlanStatus) {
    when (status) {
        PlanStatus.OK -> Unit
        PlanStatus.DEGRADED -> Text("~ estimé", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        PlanStatus.IMPOSSIBLE -> Text("impossible", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelLarge)
    }
}

/** Détail dépliable d'un itinéraire : récapitulatif des temps puis chronologie étape par étape. */
@Composable
private fun ItineraryDetail(it: Itinerary) {
    Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        DurationSummary(it)
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        val steps = it.timeline()
        steps.forEachIndexed { i, step -> TimelineRow(step, isLast = i == steps.lastIndex, gapBelow = 6.dp) }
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
    val cell = @Composable { label: String, d: java.time.Duration, modifier: Modifier ->
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(d.pretty(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelSmall)
        }
    }
    if (!isLargeFont()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            parts.forEach { (label, d) -> cell(label, d, Modifier) }
        }
    } else {
        // Grande police : 4 colonnes ne tiennent plus (« Correspondance » coupé lettre par lettre), grille 2 × 2.
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            parts.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth()) { pair.forEach { (label, d) -> cell(label, d, Modifier.weight(1f)) } }
            }
        }
    }
}

/**
 * Une étape de la chronologie. Suivi d'un trajet : [past] grise l'étape, [current] la surligne, [plannedTime] affiche
 * l'heure prévue barrée sous l'heure actuelle.
 */
@Composable
internal fun TimelineRow(
    step: TimelineStep,
    past: Boolean = false,
    current: Boolean = false,
    plannedTime: Instant? = null,
    /** Dernière étape (arrivée) : rond seul, sans trait dessous. */
    isLast: Boolean = false,
    /** Espace laissé par la liste sous cette ligne : le trait le franchit pour rejoindre le rond suivant. */
    gapBelow: Dp = 0.dp,
) {
    val color = when {
        past -> MaterialTheme.colorScheme.outline
        else -> when (step.kind) {
            StepKind.RIDE -> MaterialTheme.colorScheme.primary
            StepKind.TRANSFER, StepKind.WAIT -> MaterialTheme.colorScheme.tertiary
            StepKind.WALK -> MaterialTheme.colorScheme.onSurfaceVariant
            StepKind.ARRIVAL -> MaterialTheme.colorScheme.onSurface
        }
    }
    // Étape en cours (suivi) : fond surligné dessiné autour de la ligne, sans la décaler (le rail reste aligné).
    val highlight = MaterialTheme.colorScheme.secondaryContainer
    val rowModifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min).let { m ->
        if (!current) m else m.drawBehind {
            val inset = 4.dp.toPx()
            drawRoundRect(
                highlight,
                topLeft = Offset(-inset, -inset),
                size = Size(size.width + 2 * inset, size.height + 2 * inset),
                cornerRadius = CornerRadius(8.dp.toPx()),
            )
        }
    }
    // Colonne d'heure : 52 dp, élargie si « 00:00 » n'y tient pas (grande police), même largeur sur chaque ligne.
    val timeStyle = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val timeWidth = remember(timeStyle, density) {
        maxOf(52.dp, with(density) { measurer.measure("00:00", timeStyle).size.width.toDp() } + 8.dp)
    }
    Row(rowModifier) {
        Column(Modifier.width(timeWidth)) {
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
        TimelineRail(step, past, isLast, gapBelow)
        Column(Modifier.weight(1f).padding(start = 4.dp)) {
            val titleStyle = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold, color = color)
            val duration = step.duration?.let { " · ${it.pretty().replace(' ', NBSP)}" }.orEmpty()   // « 5 min » jamais coupé
            // Train : logo de la ligne (« [13] · 7 min »), ou pastille à sa couleur (V, TER), comme dans les titres.
            val lineRef = step.lineRef
            if (lineRef != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LineBadge(lineRef, step.title, Modifier.alpha(if (past) 0.5f else 1f), height = badgeHeight(titleStyle))
                    Text(duration, style = titleStyle)
                }
            } else {
                Text(step.title + duration, style = titleStyle)
            }
            step.detail?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = if (past) MaterialTheme.colorScheme.outline else Color.Unspecified)
            }
        }
    }
}
