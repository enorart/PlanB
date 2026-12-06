package fr.enorart.planb.tracking

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import fr.enorart.planb.designsystem.component.PlanBOutlinedButton
import fr.enorart.planb.designsystem.component.PlanBTextButton
import fr.enorart.planb.designsystem.component.PlanBTonalButton
import fr.enorart.planb.ui.rememberHaptics
import androidx.compose.foundation.layout.height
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.runtime.CompositionLocalProvider
import fr.enorart.planb.designsystem.component.HeroCard
import fr.enorart.planb.designsystem.theme.PlanBTheme
import fr.enorart.planb.core.engine.TripPhase
import fr.enorart.planb.core.model.Journey
import fr.enorart.planb.home.AlertBanner
import fr.enorart.planb.home.AlertSheet
import fr.enorart.planb.home.AlertSheetContent
import fr.enorart.planb.home.TRAFFIC_INFO_TITLE
import fr.enorart.planb.home.TrafficInfoButton
import fr.enorart.planb.home.TimelineRow
import fr.enorart.planb.home.stopErrorMessages
import fr.enorart.planb.ui.hhmm
import fr.enorart.planb.ui.OptionTitle
import fr.enorart.planb.ui.text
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

    val c = PlanBTheme.colors
    val t = PlanBTheme.typography
    val space = PlanBTheme.spacing
    PullToRefreshBox(isRefreshing = state.loading, onRefresh = onRefresh, modifier = modifier) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = space.screen),
            verticalArrangement = Arrangement.spacedBy(space.ml),
        ) {
            item { Header(state, now) { sheet = AlertSheetContent("Info trafic · ${option.name}", state.alerts) } }
            // Toute l'info trafic des lignes restantes, comme sur l'accueil.
            if (state.allAlerts.isNotEmpty()) {
                item {
                    TrafficInfoButton(state.allAlerts.size, failedLines = emptyList()) {
                        sheet = AlertSheetContent(TRAFFIC_INFO_TITLE, state.allAlerts, state.onRouteAlertIds)
                    }
                }
            }
            val errors = stopErrorMessages(Journey(status.trip.journeyId, option.name, listOf(option)), state.stopErrors)
            if (errors.isNotEmpty()) {
                item {
                    Column { errors.forEach { Text(it, color = c.danger, style = t.body) } }
                }
            }
            val changes = status.trip.changes.takeLast(3).reversed()
            if (changes.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(space.xxxs)) {
                        Text("Changements", style = t.bodyStrong, color = c.onSurface)
                        changes.forEach { Text(it.text(), style = t.body, color = c.transfer) }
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
                    gapBelow = space.ml,   // espacement de la liste
                )
            }
            item {
                state.fetchedAt?.let {
                    // Le suivi se rafraîchit seul : on le dit, plutôt qu'une heure à la seconde.
                    Text("${updatedText(it, now)} · automatique", style = t.detail, color = c.onSurfaceMuted)
                }
                // Ce qu'on peut avoir à signaler en route, empilé sous la chronologie, seulement quand ça s'applique :
                // « J'ai pris le RER D de 18:33 » (correspondance plus rapide que la marge), « J'ai raté le H de 18:02 » (prochain
                // train, ou parti depuis moins de 2 min : plusieurs boutons possibles).
                if (missed.isNotEmpty() || earlier != null) {
                    Column(Modifier.padding(top = space.ml), verticalArrangement = Arrangement.spacedBy(space.s)) {
                        earlier?.let { EarlierRow(it, takenEarlier) { earlierSheet = it } }
                        missed.forEach { (index, label) ->
                            PlanBOutlinedButton(label, onClick = { haptics.confirm(); onMissed(index) }, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
                Spacer(Modifier.height(space.screen))
            }
        }
    }
}

/** « J'ai pris le RER D de 18:33 » (et « Autre » s'il y a plusieurs trains d'avant). */
@Composable
private fun EarlierRow(choice: EarlierChoice, onTakenEarlier: (Int, String) -> Unit, onOther: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        PlanBTonalButton(
            choice.buttonLabel(),
            onClick = { onTakenEarlier(choice.segmentIndex, choice.trains.first().journeyRef) },
            modifier = Modifier.weight(1f),
        )
        if (choice.trains.size > 1) {
            Spacer(Modifier.width(PlanBTheme.spacing.s))
            PlanBTextButton("Autre", onClick = onOther)
        }
    }
}

/** « Quel train as-tu pris ? » : trains d'avant du segment, un appui les choisit. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EarlierTrainsSheet(choice: EarlierChoice, onPick: (journeyRef: String) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = PlanBTheme.spacing.screen).padding(bottom = PlanBTheme.spacing.xl).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(PlanBTheme.spacing.xxs),
        ) {
            Text("Quel train as-tu pris ?", style = PlanBTheme.typography.screenTitle, color = PlanBTheme.colors.onSurface)
            Text("Plus tôt que le ${choice.lineLabel} prévu.", style = PlanBTheme.typography.body, color = PlanBTheme.colors.onSurface)
            choice.trains.forEach { train ->
                TextButton(onClick = { onPick(train.journeyRef) }, modifier = Modifier.fillMaxWidth()) {
                    Text(train.line(choice.lineLabel), modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/**
 * En-tête du suivi ([HeroCard]) : trajet, action du moment en grand (« Pars dans 10 min »), arrivée et retard. Le
 * retard est une pastille (`onTime` / `late` sur leur fond) : lisible sur le fond du héros, en clair comme en sombre.
 */
@Composable
private fun Header(state: TrackingState, now: Instant, onAlerts: () -> Unit) {
    val c = PlanBTheme.colors
    val t = PlanBTheme.typography
    val space = PlanBTheme.spacing
    val status = state.status
    val delay = status.arrivalDelayText
    val onTime = delay == "à l'heure" || delay.endsWith("d'avance")
    val problem = status.problem
    val arrived = status.phase == TripPhase.ARRIVED
    HeroCard {
        CompositionLocalProvider(LocalContentColor provides c.onHero) {
            OptionTitle(status.trip.option, t.bodyStrong)
            if (problem == null) {
                val headline = status.headline(now)
                Text(headline.title, style = t.heroTime, color = c.onHero)
                val detail = listOfNotNull(headline.detail, delay.takeIf { arrived }).joinToString(" · ")
                if (detail.isNotEmpty()) Text(detail, style = t.body, color = c.onHeroMuted)
                if (!arrived) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = space.xxs)) {
                        Text("Arrivée ${status.itinerary.arrival.hhmm()}", style = t.bodyStrong, color = c.onHero)
                        Spacer(Modifier.width(space.s))
                        Text(
                            delay,
                            color = if (onTime) c.onTime else c.late,
                            style = t.bodyStrong,
                            modifier = Modifier
                                .background(if (onTime) c.onTimeContainer else c.lateContainer, PlanBTheme.shapes.pill)
                                .padding(horizontal = space.s, vertical = space.xxxs),
                        )
                    }
                }
            } else {
                Text("Arrivée inconnue", style = t.heroTime, color = c.onHero)
                Text(
                    problem.text(),
                    color = c.onDangerContainer,
                    style = t.body,
                    modifier = Modifier
                        .background(c.dangerContainer, PlanBTheme.shapes.segment)
                        .padding(horizontal = space.m, vertical = space.xs),
                )
            }
            AlertBanner(state.alerts, onAlerts)
        }
    }
}
