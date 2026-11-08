package com.example.planb.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.core.config.isTransfer
import com.example.core.config.renamed
import com.example.core.config.withFallbackHeadway
import com.example.core.config.withTransferMargin
import com.example.core.config.withWalk
import com.example.core.model.RouteOption
import com.example.core.model.Segment
import java.time.Duration

/**
 * Réglage d'une option : nom, temps de marche, marges de correspondance, fréquence de repli.
 * Les modifications restent un brouillon tant que l'utilisateur n'a pas appuyé sur « Enregistrer ».
 */
@Composable
fun OptionEditorScreen(
    option: RouteOption,
    onSave: (RouteOption) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var draft by remember(option.id) { mutableStateOf(option) }
    var name by remember(option.id) { mutableStateOf(option.name) }

    Column(
        modifier
            .padding(horizontal = 16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedTextField(name, { name = it }, label = { Text("Nom de l'option") }, singleLine = true, modifier = Modifier.fillMaxWidth())

        draft.segments.forEachIndexed { index, segment ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (segment) {
                        is Segment.Walk -> MinutesStepper(
                            label = "Marche · ${segment.label}",
                            value = segment.duration,
                            onChange = { draft = draft.withWalk(index, it) },
                        )
                        is Segment.Ride -> {
                            Text(
                                "${segment.lineLabel} · ${segment.boardLabel} → ${segment.alightLabel}",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            if (draft.isTransfer(index)) {
                                MinutesStepper(
                                    label = "Correspondance à ${segment.boardLabel} (marge avant ce train)",
                                    value = segment.transferMargin,
                                    onChange = { draft = draft.withTransferMargin(index, it) },
                                )
                            }
                            segment.fallbackHeadway?.let { headway ->
                                MinutesStepper(
                                    label = "Fréquence de secours : utilisée seulement si le temps réel donne moins de 2 passages " +
                                        "(sinon, le plus grand écart entre les passages connus est mesuré)",
                                    value = headway,
                                    min = 1,
                                    onChange = { draft = draft.withFallbackHeadway(index, it) },
                                )
                            }
                            Text(
                                "Durée habituelle : ${segment.typicalRide.toMinutesCeil()} min (utilisée seulement si le temps réel manque)",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onCancel) { Text("Annuler") }
            Button(onClick = { onSave(draft.renamed(name)) }) { Text("Enregistrer") }
        }
    }
}

/** Compteur en minutes : « − 4 min + ». */
@Composable
private fun MinutesStepper(label: String, value: Duration, onChange: (Duration) -> Unit, min: Long = 0) {
    val minutes = value.toMinutesCeil()
    Column {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { onChange(Duration.ofMinutes(minutes - 1)) }, enabled = minutes > min) { Text("−") }
            Text("$minutes min", textAlign = TextAlign.Center, modifier = Modifier.width(80.dp), style = MaterialTheme.typography.titleMedium)
            OutlinedButton(onClick = { onChange(Duration.ofMinutes(minutes + 1)) }) { Text("+") }
        }
    }
}

/** Minutes arrondies au supérieur (les durées éditées sont toujours des minutes entières). */
private fun Duration.toMinutesCeil(): Long = (seconds + 59) / 60
