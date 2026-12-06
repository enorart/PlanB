package fr.enorart.planb.widget

import fr.enorart.planb.R
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import fr.enorart.planb.ui.BottomActionBar
import fr.enorart.planb.ui.FittedLabel
import android.app.TimePickerDialog
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import fr.enorart.planb.core.config.RefreshPlan
import fr.enorart.planb.core.config.WidgetConfig
import fr.enorart.planb.core.config.WidgetJourney
import fr.enorart.planb.core.config.byRole
import fr.enorart.planb.core.config.JourneyRole
import fr.enorart.planb.core.engine.WidgetSchedule
import fr.enorart.planb.core.model.Journey
import fr.enorart.planb.PlanBApplication
import fr.enorart.planb.designsystem.theme.PlanBTheme
import java.time.DayOfWeek
import java.time.LocalTime

/**
 * Réglages d'un widget (facultatifs) : ouverte par le système à la pose (Android 8 à 11) ou par « Modifier le
 * widget » (appui long, Android 12+), par la section « Widgets » des Paramètres, et après un ajout depuis l'application.
 * Le widget reste posé même sans enregistrer (réglages par défaut).
 */
class WidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val widgetId = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        val container = (application as PlanBApplication).container
        setContent {
            PlanBTheme {
                var config by remember { mutableStateOf<WidgetConfig?>(null) }
                var journeys by remember { mutableStateOf<List<Journey>>(emptyList()) }
                var others by remember { mutableStateOf<List<WidgetConfig>>(emptyList()) }
                LaunchedEffect(widgetId) {
                    journeys = container.journeyStore.journeys.value ?: container.journeyStore.load()
                    config = container.widgetConfigs.get(widgetId).withDefaultsFor(journeys)
                    others = container.widgets.placedConfigs().filter { it.widgetId != widgetId }
                }
                config?.let { current ->
                    WidgetConfigScreen(
                        config = current,
                        journeys = journeys,
                        others = others,
                        schedule = container.widgetSchedule,
                        onChange = { config = it },
                        onSave = {
                            container.widgets.save(current)
                            finish()
                        },
                        // Sans enregistrer : le widget garde ses réglages précédents (ou ceux par défaut).
                        onClose = ::finish,
                    )
                }
            }
        }
    }

    companion object {
        /** Ouvre les réglages du widget [widgetId] (depuis l'application). */
        fun intent(context: Context, widgetId: Int): Intent =
            Intent(context, WidgetConfigActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
    }
}

/** Première configuration : la seconde plage (soir) est proposée si un Retour existe. */
private fun WidgetConfig.withDefaultsFor(journeys: List<Journey>): WidgetConfig =
    if (refresh.auto || refresh.windows != listOf(RefreshPlan.MORNING) || journeys.byRole(JourneyRole.RETURN) == null) this
    else copy(refresh = refresh.copy(windows = listOf(RefreshPlan.MORNING, RefreshPlan.EVENING)))

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun WidgetConfigScreen(
    config: WidgetConfig,
    journeys: List<Journey>,
    others: List<WidgetConfig>,
    schedule: WidgetSchedule,
    onChange: (WidgetConfig) -> Unit,
    onSave: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    Scaffold(
        Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    // Même fond que l'écran : pas de bandeau séparé en haut.
                    containerColor = PlanBTheme.colors.background,
                    scrolledContainerColor = PlanBTheme.colors.background,
                ),
                title = { Text("Widget Plan B") },
                navigationIcon = {
                    IconButton(onClick = onClose) { Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Retour sans enregistrer") }
                },
            )
        },
        // Enregistrer reste visible en bas, même quand les plages horaires allongent l'écran.
        bottomBar = {
            BottomActionBar {
                Button(onClick = onSave, modifier = Modifier.fillMaxWidth()) { Text("Enregistrer") }
            }
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Tous les réglages sont facultatifs et modifiables (appui long sur le widget).", style = MaterialTheme.typography.bodyMedium)

            Text("Déplacement affiché", style = MaterialTheme.typography.titleMedium)
            val choices = listOf(WidgetJourney.OUTBOUND to "Aller", WidgetJourney.RETURN to "Retour", WidgetJourney.AUTO to "Auto")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                choices.forEachIndexed { i, (value, label) ->
                    SegmentedButton(
                        selected = config.journey == value,
                        onClick = { onChange(config.copy(journey = value)) },
                        shape = SegmentedButtonDefaults.itemShape(i, choices.size),
                    ) { FittedLabel(label) }
                }
            }
            if (config.journey == WidgetJourney.AUTO) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Retour à partir de", Modifier.padding(end = 8.dp))
                    TimeButton(context, config.switchAt) { onChange(config.copy(switchAt = it)) }
                }
            }

            HorizontalDivider()
            Text("Rafraîchissement", style = MaterialTheme.typography.titleMedium)
            val plan = config.refresh
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(false to "Manuel", true to "Auto").forEachIndexed { i, (auto, label) ->
                    SegmentedButton(
                        selected = plan.auto == auto,
                        onClick = { onChange(config.copy(refresh = plan.copy(auto = auto))) },
                        shape = SegmentedButtonDefaults.itemShape(i, 2),
                    ) { FittedLabel(label) }
                }
            }
            if (!plan.auto) {
                Text("Le widget se met à jour quand tu appuies sur ↻, ou quand l'application calcule.", style = MaterialTheme.typography.bodyMedium)
            } else {
                Text("Plages horaires", style = MaterialTheme.typography.titleSmall)
                plan.windows.forEachIndexed { index, window ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TimeButton(context, window.start) { t -> plan.withWindowTime(index, start = t)?.let { onChange(config.copy(refresh = it)) } }
                        Text("→", Modifier.padding(horizontal = 8.dp))
                        TimeButton(context, window.end) { t -> plan.withWindowTime(index, end = t)?.let { onChange(config.copy(refresh = it)) } }
                        if (plan.windows.size > 1) {
                            TextButton(onClick = { onChange(config.copy(refresh = plan.withoutWindow(index))) }) { Text("Retirer") }
                        }
                    }
                }
                if (plan.windows.size < RefreshPlan.MAX_WINDOWS) {
                    TextButton(onClick = { onChange(config.copy(refresh = plan.withAddedWindow())) }) { Text("+ Ajouter une plage") }
                }
                Text("Jours", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DayOfWeek.entries.forEach { day ->
                        FilterChip(
                            selected = day in plan.days,
                            onClick = { onChange(config.copy(refresh = plan.toggled(day))) },
                            label = { Text(day.shortLabel) },
                        )
                    }
                }
                Text("Fréquence", style = MaterialTheme.typography.titleSmall)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    RefreshPlan.FREQUENCIES.forEachIndexed { i, every ->
                        SegmentedButton(
                            selected = plan.every == every,
                            onClick = { onChange(config.copy(refresh = plan.copy(every = every))) },
                            shape = SegmentedButtonDefaults.itemShape(i, RefreshPlan.FREQUENCIES.size),
                        ) { FittedLabel("${every.toMinutes()} min") }
                    }
                }
                Text("Coût de ce widget : ${schedule.dailyCalls(listOf(config), journeys).text()}", style = MaterialTheme.typography.bodyMedium)
                if (others.any { it.refresh.auto }) {
                    Text(
                        "Tous les widgets : ${schedule.dailyCalls(others + config, journeys).text()}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

        }
    }
}

/** Heure affichée sur un bouton ; un appui ouvre le sélecteur d'heure du système (24 h). */
@Composable
private fun TimeButton(context: Context, time: LocalTime, onPick: (LocalTime) -> Unit) {
    OutlinedButton(onClick = {
        TimePickerDialog(context, { _, h, m -> onPick(LocalTime.of(h, m)) }, time.hour, time.minute, true).show()
    }) { Text(time.hhmm()) }
}
