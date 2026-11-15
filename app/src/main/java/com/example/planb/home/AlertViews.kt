package com.example.planb.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.engine.Alert
import com.example.core.model.DisruptionEffect
import java.time.Instant

/** Contenu de la feuille de détail : un titre et les alertes à détailler. */
internal data class AlertSheetContent(val title: String, val alerts: List<Alert>)

/**
 * Bandeau d'une ligne, dans une carte d'option : titre de la perturbation la plus grave, « +N » s'il y en a d'autres.
 * Rien n'est affiché sans alerte.
 */
@Composable
internal fun AlertBanner(alerts: List<Alert>, onClick: () -> Unit) {
    val first = alerts.firstOrNull() ?: return
    val (container, content) = colorsOf(first.disruption.effect)
    Surface(
        color = container,
        contentColor = content,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Info trafic · ${first.disruption.title}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            val more = alerts.size - 1
            Text(if (more > 0) "+$more ›" else "›", style = MaterialTheme.typography.labelLarge)
        }
    }
}

internal const val INFO_EMOJI = "ℹ️"
internal const val WORKS_EMOJI = "🚧"

/**
 * Sous la carte « Partir à » : « ℹ️ (3) » (infos sur tes lignes) et « 🚧 (1) » (travaux à venir).
 * Un bouton sans alerte n'est pas affiché.
 */
@Composable
internal fun AlertButtons(
    infoCount: Int,
    worksCount: Int,
    failedLines: List<String>,
    onInfo: () -> Unit,
    onWorks: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (infoCount > 0) {
                AssistChip(
                    onClick = onInfo,
                    label = { Text("$INFO_EMOJI ($infoCount)") },
                    modifier = Modifier.semantics { contentDescription = "Infos sur tes lignes : $infoCount" },
                )
            }
            if (worksCount > 0) {
                AssistChip(
                    onClick = onWorks,
                    label = { Text("$WORKS_EMOJI ($worksCount)") },
                    modifier = Modifier.semantics { contentDescription = "Travaux à venir : $worksCount" },
                )
            }
        }
        if (failedLines.isNotEmpty()) {
            Text(
                "Info trafic indisponible : ${failedLines.joinToString(", ")}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Détail : titre, plages, lignes et options concernées, texte complet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AlertSheet(content: AlertSheetContent, optionNames: Map<String, String>, now: Instant, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(content.title, style = MaterialTheme.typography.titleLarge)
            content.alerts.forEachIndexed { index, alert ->
                if (index > 0) HorizontalDivider()
                AlertDetail(alert, optionNames, now)
            }
        }
    }
}

@Composable
private fun AlertDetail(alert: Alert, optionNames: Map<String, String>, now: Instant) {
    val d = alert.disruption
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            d.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (d.effect == DisruptionEffect.NO_SERVICE) MaterialTheme.colorScheme.error else Color.Unspecified,
        )
        periodsText(d.periods, now).takeIf { it.isNotEmpty() }?.let {
            Text(it.replaceFirstChar(Char::uppercase), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        }
        Text(
            concernedText(alert.lineLabels, alert.optionIds.mapNotNull(optionNames::get)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        d.message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }
}

/** Interruption : couleurs d'erreur ; autres perturbations : couleurs tertiaires, plus discrètes. */
@Composable
private fun colorsOf(effect: DisruptionEffect): Pair<Color, Color> = when (effect) {
    DisruptionEffect.NO_SERVICE -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    else -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
}
