package com.example.planb.preferences

import androidx.compose.ui.Alignment
import com.example.planb.R
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Paramètres : la clé API PRIM (voir sa fin, la remplacer, la supprimer), puis les sections suivantes ([sections],
 * ex. les widgets). Une nouvelle clé ne remplace l'ancienne qu'une fois acceptée par PRIM.
 */
@Composable
fun PreferencesScreen(
    apiKey: String?,
    state: ApiKeyState,
    vm: ApiKeyViewModel,
    onDeleteKey: () -> Unit,
    modifier: Modifier = Modifier,
    /** Feuille « Utilisation de ta clé », ouverte par le (i) de la carte de la clé (null : pas de bouton). */
    usageSheet: (@Composable (onDismiss: () -> Unit) -> Unit)? = null,
    sections: @Composable () -> Unit = {},
) {
    var showUsage by rememberSaveable { mutableStateOf(false) }
    if (showUsage) usageSheet?.invoke { showUsage = false }
    var replacing by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    // Nouvelle clé enregistrée : le formulaire se referme (le message de succès reste affiché).
    LaunchedEffect(state.saved) { if (state.saved) replacing = false }

    Column(
        modifier
            .padding(horizontal = 16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Clé API PRIM", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    if (usageSheet != null) {
                        IconButton(onClick = { showUsage = true }) {
                            Icon(painterResource(R.drawable.ic_info), contentDescription = "Utilisation de ta clé")
                        }
                    }
                }
                Text(
                    if (apiKey != null) "Enregistrée sur ce téléphone (${maskedApiKey(apiKey)})" else "Aucune clé enregistrée",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (!replacing) {
                    state.message?.takeIf { state.saved }?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    // Grande police : les boutons passent l'un sous l'autre au lieu de s'écraser.
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { vm.reset(); replacing = true }) { Text("Remplacer la clé") }
                        OutlinedButton(onClick = { confirmDelete = true }) { Text("Supprimer la clé") }
                    }
                }
            }
        }
        if (replacing) {
            Text(
                "La clé actuelle reste utilisée tant que la nouvelle n'a pas été vérifiée.",
                style = MaterialTheme.typography.bodySmall,
            )
            ApiKeyForm(state, vm)
            TextButton(onClick = { vm.reset(); replacing = false }) { Text("Annuler") }
        }
        sections()
        Spacer(Modifier.height(16.dp))
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Supprimer la clé ?") },
            text = { Text("Sans clé, Plan B ne peut plus rien calculer : il faudra en saisir une nouvelle.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDeleteKey() }) { Text("Supprimer") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Annuler") } },
        )
    }
}
