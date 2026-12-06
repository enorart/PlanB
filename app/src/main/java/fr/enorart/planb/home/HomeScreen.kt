package fr.enorart.planb.home

import fr.enorart.planb.ui.rememberHaptics
import fr.enorart.planb.ui.ClickableCard
import fr.enorart.planb.tracking.updatedText
import kotlinx.coroutines.delay
import androidx.compose.runtime.LaunchedEffect
import fr.enorart.planb.R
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
import fr.enorart.planb.core.engine.Alert
import fr.enorart.planb.core.model.Itinerary
import fr.enorart.planb.core.model.Journey
import fr.enorart.planb.core.model.OptionPlan
import fr.enorart.planb.core.model.PlanStatus
import fr.enorart.planb.core.model.TrackedTrip
import fr.enorart.planb.core.config.JourneyRole
import fr.enorart.planb.tracking.TrackingState
import fr.enorart.planb.tracking.catchUpLabel
import fr.enorart.planb.tracking.catchUpLine
import fr.enorart.planb.tracking.notificationTitle
import fr.enorart.planb.ui.createLabel
import fr.enorart.planb.ui.Skeleton
import fr.enorart.planb.ui.CardBones
import fr.enorart.planb.ui.isLargeFont
import fr.enorart.planb.ui.FittedLabel
import fr.enorart.planb.ui.OptionTitle
import fr.enorart.planb.ui.LineBadge
import fr.enorart.planb.ui.LocalLineVisuals
import fr.enorart.planb.ui.badgeHeight
import fr.enorart.planb.ui.toColorOrNull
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
import fr.enorart.planb.ui.hhmm
import fr.enorart.planb.ui.pretty
import java.time.Instant
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.clip
import fr.enorart.planb.designsystem.component.HeroAction
import fr.enorart.planb.designsystem.component.HeroCard
import fr.enorart.planb.designsystem.component.PlanBFallback
import fr.enorart.planb.designsystem.component.RailLink
import fr.enorart.planb.designsystem.component.TimelineDefaults
import fr.enorart.planb.designsystem.component.TimelineRail
import fr.enorart.planb.designsystem.theme.PlanBTheme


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
    val c = PlanBTheme.colors
    val t = PlanBTheme.typography
    val space = PlanBTheme.spacing
    LazyColumn(
        // Toute la hauteur : le geste fonctionne aussi sous les cartes.
        modifier = Modifier.fillMaxSize().padding(horizontal = space.screen),
        verticalArrangement = Arrangement.spacedBy(space.ml),
    ) {
        val journey = state.journey
        if (journey == null) {
            item {
                if (state.journeysLoaded) {
                    Text("Aucun trajet paramétré", style = t.screenTitle, color = c.onSurface)
                    Text(
                        "Indique ton départ et ton arrivée : l'application te propose des options, " +
                            "puis te dit chaque jour laquelle prendre et quand partir.",
                        style = t.body,
                        color = c.onSurface,
                        modifier = Modifier.padding(vertical = space.s),
                    )
                    Button(onClick = onConfigure) { Text(JourneyRole.OUTBOUND.createLabel) }
                } else {
                    // Lecture des trajets : la forme de l'accueil à venir, plutôt qu'un texte.
                    Skeleton("Chargement des trajets") {
                        Column(verticalArrangement = Arrangement.spacedBy(space.ml)) { CardBones(hero = true); CardBones(); CardBones() }
                    }
                }
            }
            return@LazyColumn
        }
        tracking?.let { item { TrackingBanner(it, onOpenTracking) } }
        item {
            if (state.journeys.size > 1) JourneySelector(state.journeys, journey, onSelectJourney)
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Action secondaire (rôle « tonal ») : l'action principale de l'écran est « Suivre ce trajet ».
                FilledTonalButton(onClick = onRefresh, enabled = !state.loading) { Text("Rafraîchir") }
                Spacer(Modifier.width(space.ml))
                state.fetchedAt?.let { Text(updatedText(it, clock), style = t.detail, color = c.onSurfaceMuted) }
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
                    Column(verticalArrangement = Arrangement.spacedBy(space.ml)) {
                        CardBones(hero = true)
                        if (state.plans.isEmpty()) { CardBones(); CardBones() }
                    }
                }
            } else {
                Card(Modifier.fillMaxWidth(), shape = PlanBTheme.shapes.card, colors = optionCardColors(), border = optionCardBorder()) {
                    Text(
                        "Aucune option possible pour le moment.",
                        style = t.body,
                        color = c.danger,
                        modifier = Modifier.padding(space.screen),
                    )
                }
            }
        }
        // Toute l'info trafic du déplacement, juste sous « Partir à » : un seul bouton, masqué s'il n'y a rien. Les
        // bandeaux des options restent (ce qui touche leur parcours).
        if (alerts.all.isNotEmpty() || alerts.failedLines.isNotEmpty()) {
            item {
                TrafficInfoButton(
                    count = alerts.all.size,
                    failedLines = alerts.failedLines,
                    onClick = { sheet = AlertSheetContent(TRAFFIC_INFO_TITLE, alerts.all, alerts.onRouteIds) },
                )
            }
        }
        val others = state.plans.filter { it.option.id != rec?.plan?.option?.id }
        if (others.isNotEmpty() && rec != null) {
            item {
                Text(
                    "Autres options".uppercase(),
                    style = t.overline,
                    color = c.onSurfaceMuted,
                    modifier = Modifier.padding(top = space.xxs),
                )
            }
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
    val space = PlanBTheme.spacing
    Surface(
        color = PlanBTheme.colors.dangerContainer,
        contentColor = PlanBTheme.colors.onDangerContainer,
        shape = PlanBTheme.shapes.segment,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(start = space.ml, end = space.xxs, top = space.xxs, bottom = space.xxs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) { messages.forEach { Text(it, style = PlanBTheme.typography.body) } }
            TextButton(onClick = onRetry, enabled = retryEnabled) { Text("Réessayer") }
        }
    }
}

/** Bascule Aller / Retour (affichée quand les deux trajets existent). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun JourneySelector(journeys: List<Journey>, selected: Journey, onSelect: (Journey) -> Unit) {
    val haptics = rememberHaptics()
    val c = PlanBTheme.colors
    // Piste `surfaceMuted`, segment choisi `segmentSelected` (docs/design-system.md).
    val colors = SegmentedButtonDefaults.colors(
        activeContainerColor = c.segmentSelected,
        activeContentColor = c.onSegmentSelected,
        activeBorderColor = c.outline,
        inactiveContainerColor = c.surfaceMuted,
        inactiveContentColor = c.onSurfaceMuted,
        inactiveBorderColor = c.outline,
    )
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(vertical = PlanBTheme.spacing.xxs)) {
        journeys.forEachIndexed { index, journey ->
            SegmentedButton(
                selected = journey.id == selected.id,
                onClick = { if (journey.id != selected.id) haptics.tick(); onSelect(journey) },
                shape = SegmentedButtonDefaults.itemShape(index, journeys.size),
                colors = colors,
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
    val toggle = if (itinerary != null) ({ expanded = !expanded }) else null
    if (hero) {
        HeroOptionCard(plan, alerts, tracked, onTrack, recent, onCatchUp, onOtherDepartures, itinerary, expanded, toggle, modifier, onAlerts)
        return
    }
    val c = PlanBTheme.colors
    val t = PlanBTheme.typography
    val space = PlanBTheme.spacing
    ClickableCard(
        onClick = toggle,
        modifier = modifier.fillMaxWidth(),
        colors = optionCardColors(),
        shape = PlanBTheme.shapes.card,
        border = optionCardBorder(),
    ) {
        Column(Modifier.padding(space.ml), verticalArrangement = Arrangement.spacedBy(space.xxs)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OptionTitle(plan.option, t.bodyStrong, Modifier.weight(1f))
                StatusBadge(plan.status)
            }
            if (itinerary != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Grande police : l'arrivée passe sous l'heure de départ au lieu de se coincer à côté.
                    FlowRow(
                        Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(space.s),
                        itemVerticalAlignment = Alignment.Bottom,
                    ) {
                        Text(itinerary.leaveAt.hhmm(), style = t.optionTime, color = c.onSurface)
                        Text(
                            "arrivée ${itinerary.arrival.hhmm()} · ${itinerary.shownDuration.pretty()}",
                            style = t.body,
                            color = c.onSurfaceMuted,
                            modifier = Modifier.padding(bottom = space.xxxs),
                        )
                    }
                    ExpandIcon(expanded, c.onSurfaceMuted)
                }
            }
            if (tracked) Text("Suivi en cours", style = t.badge, color = c.link)
            AlertBanner(alerts, onAlerts)
            if (itinerary != null) {
                AnimatedVisibility(visible = expanded) {
                    Column {
                        ItineraryDetail(itinerary)
                        if (!tracked) {
                            OutlinedButton(onClick = { onTrack(itinerary) }, modifier = Modifier.padding(top = space.s)) {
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

/**
 * Carte de l'option recommandée ([HeroCard]) : « Partir à 17:52 », via, arrivée, « Suivre ce trajet » ([HeroAction])
 * visible sans déplier. Le détail déplié est posé sur un panneau `surface`, lisible sur le fond du héros.
 */
@Composable
private fun HeroOptionCard(
    plan: OptionPlan,
    alerts: List<Alert>,
    tracked: Boolean,
    onTrack: (Itinerary) -> Unit,
    recent: List<TrackedTrip>,
    onCatchUp: (TrackedTrip) -> Unit,
    onOtherDepartures: (List<TrackedTrip>) -> Unit,
    itinerary: Itinerary?,
    expanded: Boolean,
    onToggle: (() -> Unit)?,
    modifier: Modifier,
    onAlerts: () -> Unit,
) {
    val c = PlanBTheme.colors
    val t = PlanBTheme.typography
    val space = PlanBTheme.spacing
    val click = onToggle?.let { Modifier.clip(PlanBTheme.shapes.hero).clickable(onClick = it) } ?: Modifier
    HeroCard(modifier.then(click)) {
        CompositionLocalProvider(LocalContentColor provides c.onHero) {
            if (itinerary != null) {
                Text("Partir à ${itinerary.leaveAt.hhmm()}", style = t.heroTime, color = c.onHero)
                OptionTitle(plan.option, t.bodyStrong, prefix = "via")
                Text(
                    "Arrivée ${itinerary.arrival.hhmm()} · ${itinerary.shownDuration.pretty()}" +
                        if (itinerary.isEstimated) " · en partie estimé" else "",
                    style = t.detail,
                    color = c.onHeroMuted,
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OptionTitle(plan.option, t.bodyStrong, Modifier.weight(1f))
                    StatusBadge(plan.status)
                }
            }
            AlertBanner(alerts, onAlerts)
            if (itinerary != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!tracked) HeroAction(TRACK_LABEL, onClick = { onTrack(itinerary) })
                    else Text("Suivi en cours", style = t.bodyStrong, color = c.onHero)
                    Spacer(Modifier.weight(1f))
                    ExpandIcon(expanded, c.onHero)
                }
                AnimatedVisibility(visible = expanded) {
                    Surface(
                        color = c.surface,
                        contentColor = c.onSurface,
                        shape = PlanBTheme.shapes.card,
                        modifier = Modifier.fillMaxWidth().padding(top = space.xxs),
                    ) {
                        Column(Modifier.padding(horizontal = space.ml, vertical = space.s)) {
                            ItineraryDetail(itinerary)
                            if (!tracked) CatchUpRow(recent, onCatchUp, onOtherDepartures)
                        }
                    }
                }
            }
            if (itinerary == null && !tracked) CatchUpRow(recent, onCatchUp, onOtherDepartures)
            ProblemBanner(shownProblems(plan, hasAlertBanner = alerts.isNotEmpty()))
        }
    }
}

/** Carte d'option : fond `surface`, bord `outlineSoft` (docs/design-system.md). */
@Composable
private fun optionCardColors() = CardDefaults.cardColors(containerColor = PlanBTheme.colors.surface, contentColor = PlanBTheme.colors.onSurface)

@Composable
private fun optionCardBorder() = BorderStroke(1.dp, PlanBTheme.colors.outlineSoft)

/** Chevron « voir le détail » / « replier le détail ». */
@Composable
private fun ExpandIcon(expanded: Boolean, tint: Color) {
    Icon(
        painterResource(if (expanded) R.drawable.ic_expand_less else R.drawable.ic_expand_more),
        contentDescription = if (expanded) "Replier le détail" else "Voir le détail",
        tint = tint,
    )
}

/** Raisons d'échec d'une option, dans un bloc comme le bandeau d'info trafic. Rien sans raison. */
@Composable
private fun ProblemBanner(problems: List<String>) {
    if (problems.isEmpty()) return
    val space = PlanBTheme.spacing
    Surface(
        color = PlanBTheme.colors.dangerContainer,
        contentColor = PlanBTheme.colors.onDangerContainer,
        shape = PlanBTheme.shapes.segment,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = space.m, vertical = space.xs), verticalArrangement = Arrangement.spacedBy(space.xxxs)) {
            problems.forEach { Text(it, style = PlanBTheme.typography.body) }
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
        modifier = Modifier.padding(top = PlanBTheme.spacing.xxs),
        horizontalArrangement = Arrangement.spacedBy(PlanBTheme.spacing.s),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Déjà en route ?", style = PlanBTheme.typography.body)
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
            Modifier.fillMaxWidth().padding(horizontal = PlanBTheme.spacing.screen).padding(bottom = PlanBTheme.spacing.xl).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(PlanBTheme.spacing.xxs),
        ) {
            Text("Déjà en route ? · ${trips.first().option.name}", style = PlanBTheme.typography.screenTitle, color = PlanBTheme.colors.onSurface)
            Text("Choisis le départ que tu as pris.", style = PlanBTheme.typography.body, color = PlanBTheme.colors.onSurface)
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
    val c = PlanBTheme.colors
    Card(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
        shape = PlanBTheme.shapes.card,
        colors = CardDefaults.cardColors(containerColor = c.tonal, contentColor = c.onTonal),
    ) {
        Row(Modifier.padding(PlanBTheme.spacing.ml), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                OptionTitle(status.trip.option, PlanBTheme.typography.bodyStrong, prefix = "Trajet en cours ·")
                Text(status.notificationTitle(), style = PlanBTheme.typography.body)
            }
            Text("Voir", style = PlanBTheme.typography.bodyStrong, color = c.link)
        }
    }
}

/** Espace insécable. */
private const val NBSP = '\u00A0'

internal const val TRACK_LABEL = "Suivre ce trajet"

/**
 * Statut d'une option, seulement s'il y a quelque chose à signaler : « ~ estimé » discret (souvent le métro, au-delà de
 * son temps réel), « impossible » en rouge. Le temps réel est la norme : rien n'est affiché.
 */
@Composable
private fun StatusBadge(status: PlanStatus) {
    when (status) {
        PlanStatus.OK -> Unit
        PlanStatus.DEGRADED -> Text("~ estimé", color = PlanBTheme.colors.onSurfaceMuted, style = PlanBTheme.typography.detail)
        PlanStatus.IMPOSSIBLE -> Text("impossible", color = PlanBTheme.colors.danger, style = PlanBTheme.typography.bodyStrong)
    }
}

/** Détail dépliable d'un itinéraire : récapitulatif des temps puis chronologie étape par étape. */
@Composable
private fun ItineraryDetail(it: Itinerary) {
    val space = PlanBTheme.spacing
    Column(Modifier.padding(top = space.xs), verticalArrangement = Arrangement.spacedBy(space.xs)) {
        DurationSummary(it)
        HorizontalDivider(Modifier.padding(vertical = space.xxs), color = PlanBTheme.colors.outlineSoft)
        val steps = it.timeline()
        steps.forEachIndexed { i, step -> TimelineRow(step, isLast = i == steps.lastIndex, gapBelow = space.xs) }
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
            Text(d.pretty(), style = PlanBTheme.typography.bodyStrong, color = PlanBTheme.colors.onSurface)
            Text(label, style = PlanBTheme.typography.detail, color = PlanBTheme.colors.onSurfaceMuted)
        }
    }
    if (!isLargeFont()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            parts.forEach { (label, d) -> cell(label, d, Modifier) }
        }
    } else {
        // Grande police : 4 colonnes ne tiennent plus (« Correspondance » coupé lettre par lettre), grille 2 × 2.
        Column(verticalArrangement = Arrangement.spacedBy(PlanBTheme.spacing.xs)) {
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
    val c = PlanBTheme.colors
    val t = PlanBTheme.typography
    val space = PlanBTheme.spacing
    val color = when {
        past -> c.onSurfaceMuted
        else -> when (step.kind) {
            StepKind.RIDE, StepKind.ARRIVAL -> c.onSurface
            StepKind.TRANSFER, StepKind.WAIT -> c.transfer
            StepKind.WALK -> c.onSurfaceMuted
        }
    }
    // Étape en cours (suivi) : fond surligné dessiné autour de la ligne, sans la décaler (le rail reste aligné).
    val highlight = c.tonal
    val highlightShape = PlanBTheme.shapes.segment
    val rowModifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min).let { m ->
        if (!current) m else m.drawBehind {
            val inset = space.xxs.toPx()
            val box = Size(size.width + 2 * inset, size.height + 2 * inset)
            val radius = highlightShape.topStart.toPx(box, this)
            drawRoundRect(highlight, topLeft = Offset(-inset, -inset), size = box, cornerRadius = CornerRadius(radius))
        }
    }
    // Colonne d'heure : largeur minimale du design system, élargie si « 00:00 » n'y tient pas (grande police).
    val timeStyle = t.bodyStrong
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val minTime = TimelineDefaults.TimeColumnMinWidth
    val timeWidth = remember(timeStyle, density) {
        maxOf(minTime, with(density) { measurer.measure("00:00", timeStyle).size.width.toDp() } + space.s)
    }
    val lineColor = step.lineRef?.let { LocalLineVisuals.current.color(it)?.toColorOrNull() } ?: c.onSurfaceMuted
    Row(rowModifier) {
        Column(Modifier.width(timeWidth)) {
            Text(step.time.hhmm(), style = timeStyle, color = if (past) c.onSurfaceMuted else c.onSurface)
            plannedTime?.let {
                Text(it.hhmm(), style = t.detail, textDecoration = TextDecoration.LineThrough, color = c.onSurfaceMuted)
            }
        }
        TimelineRail(
            link = when {
                isLast -> RailLink.None
                step.kind == StepKind.RIDE -> RailLink.Line
                else -> RailLink.Dots
            },
            lineColor = if (past) c.outline else lineColor,
            dotColor = if (past) c.outline else c.walk,
            ringColor = when {
                past -> c.outline
                step.kind == StepKind.ARRIVAL -> c.arrival
                else -> c.onSurface
            },
            firstLineHeight = with(density) { timeStyle.lineHeight.toDp() },
            gapBelow = gapBelow,
        )
        Column(Modifier.weight(1f).padding(start = space.xxs)) {
            val titleStyle = t.bodyStrong.copy(color = color)
            val duration = step.duration?.let { " · ${it.pretty().replace(' ', NBSP)}" }.orEmpty()   // « 5 min » jamais coupé
            // Train : picto de la ligne (« [13] · 7 min »), comme dans les titres.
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
                Text(it, style = t.detail, color = if (past) c.onSurfaceMuted else c.onSurface)
            }
            // « Plan B · Suivant à 08:46 (+10 min) » : badge du design system.
            step.planB?.let { PlanBFallback(it, Modifier.padding(top = space.xxs)) }
        }
    }
}
