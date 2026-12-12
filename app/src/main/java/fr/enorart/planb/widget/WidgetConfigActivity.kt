package fr.enorart.planb.widget

import androidx.compose.runtime.collectAsState
import fr.enorart.planb.ui.ApplyThemeToWindow
import fr.enorart.planb.ui.isDark

import fr.enorart.planb.designsystem.component.PlanBTimeField
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import fr.enorart.planb.PlanBApplication
import fr.enorart.planb.R
import fr.enorart.planb.core.config.JourneyRole
import fr.enorart.planb.core.config.RefreshPlan
import fr.enorart.planb.core.config.WidgetConfig
import fr.enorart.planb.core.config.WidgetJourney
import fr.enorart.planb.core.config.byRole
import fr.enorart.planb.core.engine.WidgetSchedule
import fr.enorart.planb.core.model.Journey
import fr.enorart.planb.designsystem.component.PlanBBottomBar
import fr.enorart.planb.designsystem.component.PlanBButton
import fr.enorart.planb.designsystem.component.PlanBChip
import fr.enorart.planb.designsystem.component.PlanBSectionLabel
import fr.enorart.planb.designsystem.component.PlanBSegmentedControl
import fr.enorart.planb.designsystem.component.PlanBTextButton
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
            val dark = container.themeMode.collectAsState().value.isDark()
            PlanBTheme(darkTheme = dark) {
                ApplyThemeToWindow(dark)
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
    Scaffold(
        Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    // Même fond que l'écran : pas de bandeau séparé en haut.
                    containerColor = PlanBTheme.colors.background,
                    scrolledContainerColor = PlanBTheme.colors.background,
                ),
                title = { Text("Widget Plan B", style = PlanBTheme.typography.screenTitle) },
                navigationIcon = {
                    IconButton(onClick = onClose) { Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Retour sans enregistrer") }
                },
            )
        },
        // Enregistrer reste visible en bas, même quand les plages horaires allongent l'écran.
        bottomBar = {
            PlanBBottomBar {
                PlanBButton("Enregistrer", onClick = onSave, modifier = Modifier.fillMaxWidth())
            }
        },
    ) { padding ->
        val c = PlanBTheme.colors
        val t = PlanBTheme.typography
        val space = PlanBTheme.spacing
        Column(
            Modifier.padding(padding).padding(horizontal = space.screen).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(space.ml),
        ) {
            Text("Tous les réglages sont facultatifs et modifiables (appui long sur le widget).", style = t.body, color = c.onSurfaceMuted)

            PlanBSectionLabel("Déplacement affiché")
            val choices = listOf(WidgetJourney.OUTBOUND to "Aller", WidgetJourney.RETURN to "Retour", WidgetJourney.AUTO to "Auto")
            PlanBSegmentedControl(
                labels = choices.map { it.second },
                selectedIndex = choices.indexOfFirst { it.first == config.journey },
                onSelect = { onChange(config.copy(journey = choices[it].first)) },
            )
            if (config.journey == WidgetJourney.AUTO) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Retour à partir de", Modifier.padding(end = space.s), style = t.body)
                    PlanBTimeField(config.switchAt, onTimeChange = { onChange(config.copy(switchAt = it)) }, dialogTitle = "Retour à partir de")
                }
            }

            HorizontalDivider(color = c.outlineSoft)
            PlanBSectionLabel("Rafraîchissement")
            val plan = config.refresh
            PlanBSegmentedControl(
                labels = listOf("Manuel", "Auto"),
                selectedIndex = if (plan.auto) 1 else 0,
                onSelect = { onChange(config.copy(refresh = plan.copy(auto = it == 1))) },
            )
            if (!plan.auto) {
                Text("Le widget se met à jour quand tu appuies sur ↻, ou quand l'application calcule.", style = t.body)
            } else {
                Text("Plages horaires", style = t.bodyStrong)
                plan.windows.forEachIndexed { index, window ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PlanBTimeField(
                            window.start,
                            onTimeChange = { time -> plan.withWindowTime(index, start = time)?.let { onChange(config.copy(refresh = it)) } },
                            dialogTitle = "Début de la plage",
                            contentDescription = "Début de la plage ${index + 1} : ${window.start.hhmm()}",
                        )
                        Text("→", Modifier.padding(horizontal = space.s), style = t.body)
                        PlanBTimeField(
                            window.end,
                            onTimeChange = { time -> plan.withWindowTime(index, end = time)?.let { onChange(config.copy(refresh = it)) } },
                            dialogTitle = "Fin de la plage",
                            contentDescription = "Fin de la plage ${index + 1} : ${window.end.hhmm()}",
                        )
                        if (plan.windows.size > 1) {
                            PlanBTextButton("Retirer", onClick = { onChange(config.copy(refresh = plan.withoutWindow(index))) }, destructive = true)
                        }
                    }
                }
                if (plan.windows.size < RefreshPlan.MAX_WINDOWS) {
                    PlanBTextButton("+ Ajouter une plage", onClick = { onChange(config.copy(refresh = plan.withAddedWindow())) })
                }
                Text("Jours", style = t.bodyStrong)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(space.xs)) {
                    DayOfWeek.entries.forEach { day ->
                        PlanBChip(day.shortLabel, selected = day in plan.days, onClick = { onChange(config.copy(refresh = plan.toggled(day))) })
                    }
                }
                Text("Fréquence", style = t.bodyStrong)
                PlanBSegmentedControl(
                    labels = RefreshPlan.FREQUENCIES.map { "${it.toMinutes()} min" },
                    selectedIndex = RefreshPlan.FREQUENCIES.indexOf(plan.every),
                    onSelect = { onChange(config.copy(refresh = plan.copy(every = RefreshPlan.FREQUENCIES[it]))) },
                )
                Text("Coût de ce widget : ${schedule.dailyCalls(listOf(config), journeys).text()}", style = t.body)
                if (others.any { it.refresh.auto }) {
                    Text("Tous les widgets : ${schedule.dailyCalls(others + config, journeys).text()}", style = t.body)
                }
            }

        }
    }
}

