package com.example.planb.widget

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.core.config.WidgetConfig
import com.example.core.engine.WidgetSchedule
import com.example.core.model.Journey

/** Écran « Widgets » (menu) : widgets posés, leurs réglages, ajout d'un widget à l'écran d'accueil. */
@Composable
fun WidgetsScreen(
    placed: List<WidgetConfig>?,
    journeys: List<Journey>,
    schedule: WidgetSchedule,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var pinRefused by rememberSaveable { mutableStateOf(false) }
    LazyColumn(
        modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                "Le widget affiche sur ton écran d'accueil quand partir et par quelle option. Tu peux en poser " +
                    "plusieurs, par exemple un pour l'Aller et un pour le Retour.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        item {
            Button(onClick = { pinRefused = !WidgetPins.request(context) }) { Text("Ajouter un widget à l'écran d'accueil") }
            if (pinRefused) Text(PIN_INSTRUCTIONS, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
        }
        val widgets = placed.orEmpty()
        if (widgets.isEmpty()) {
            item {
                Text(
                    if (placed == null) "Recherche des widgets posés…" else "Aucun widget posé : aucun rafraîchissement automatique.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            return@LazyColumn
        }
        itemsIndexed(widgets, key = { _, it -> it.widgetId }) { index, config ->
            WidgetCard(context, index + 1, config)
        }
        item {
            val total = schedule.dailyCalls(widgets, journeys)
            Text("Rafraîchissement automatique, tous widgets : ${total.text()}", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun WidgetCard(context: Context, number: Int, config: WidgetConfig) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Widget $number", style = MaterialTheme.typography.titleSmall)
                Text(config.summary(), style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = { context.startActivity(WidgetConfigActivity.intent(context, config.widgetId)) }) { Text("Modifier") }
        }
    }
}

/** Petite carte de l'accueil tant qu'aucun widget n'est posé : fait connaître le widget. */
@Composable
fun WidgetHintCard(onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var pinRefused by rememberSaveable { mutableStateOf(false) }
    Card(modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(12.dp)) {
            Text("Ajoute Plan B à ton écran d'accueil", style = MaterialTheme.typography.titleSmall)
            Text("Quand partir et par quelle option, sans ouvrir l'application.", style = MaterialTheme.typography.bodyMedium)
            if (pinRefused) Text(PIN_INSTRUCTIONS, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
            Row {
                TextButton(onClick = { pinRefused = !WidgetPins.request(context) }) { Text("Ajouter le widget") }
                TextButton(onClick = onDismiss) { Text("Plus tard") }
            }
        }
    }
}

private const val PIN_INSTRUCTIONS =
    "Ton écran d'accueil ne permet pas l'ajout depuis l'application : appui long sur l'écran d'accueil → Widgets → Plan B."
