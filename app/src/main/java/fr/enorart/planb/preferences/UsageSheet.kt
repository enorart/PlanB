package fr.enorart.planb.preferences

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.enorart.planb.core.config.WidgetConfig
import fr.enorart.planb.core.engine.WidgetSchedule
import fr.enorart.planb.core.model.Journey
import fr.enorart.planb.settings.costText
import fr.enorart.planb.widget.text

/**
 * « Utilisation de ta clé » : le seul endroit où sont regroupés les coûts en appels (par trajet, à chaque
 * rafraîchissement ; widgets, par jour). Feuille ouverte par le (i) de la carte « Clé API PRIM » des Paramètres.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UsageSheet(journeys: List<Journey>, placedWidgets: List<WidgetConfig>, schedule: WidgetSchedule, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Utilisation de ta clé", style = MaterialTheme.typography.titleLarge)
            Text(
                "Ta clé API permet d'interroger Île-de-France Mobilités : 1 000 appels chaque jour pour les horaires, " +
                    "1 000 pour les recherches et l'info trafic.",
                style = MaterialTheme.typography.bodyMedium,
            )
            journeys.forEach { journey ->
                Text("${journey.name} : ${costText(journey)}.", style = MaterialTheme.typography.bodyMedium)
            }
            if (placedWidgets.any { it.refresh.auto }) {
                Text(
                    "Widgets (rafraîchissement automatique) : ${schedule.dailyCalls(placedWidgets, journeys).text()}.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Text("Logos des lignes : 1 appel par semaine au plus.", style = MaterialTheme.typography.bodyMedium)
        }
    }
}
