package fr.enorart.planb.preferences

import fr.enorart.planb.designsystem.R as DesignR
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import fr.enorart.planb.designsystem.component.PlanBCard
import fr.enorart.planb.designsystem.component.PlanBConfirmDialog
import fr.enorart.planb.designsystem.component.PlanBSegmentedControl
import fr.enorart.planb.designsystem.component.PlanBTextButton
import fr.enorart.planb.designsystem.component.PlanBTonalButton
import fr.enorart.planb.designsystem.theme.PlanBTheme
import fr.enorart.planb.ui.ThemeMode

/**
 * Paramètres : la clé API PRIM (voir sa fin, la remplacer, la supprimer), le thème (Clair, Sombre, Système), puis les
 * sections suivantes ([sections], ex. les widgets) et la carte « À propos » ([AboutSheet]). Une nouvelle clé ne remplace l'ancienne qu'une fois acceptée par
 * PRIM.
 */
@Composable
fun PreferencesScreen(
    apiKey: String?,
    state: ApiKeyState,
    vm: ApiKeyViewModel,
    onDeleteKey: () -> Unit,
    modifier: Modifier = Modifier,
    themeMode: ThemeMode = ThemeMode.DEFAULT,
    onThemeChange: (ThemeMode) -> Unit = {},
    /** Feuille « Utilisation de ta clé », ouverte par le (i) de la carte de la clé (null : pas de bouton). */
    usageSheet: (@Composable (onDismiss: () -> Unit) -> Unit)? = null,
    sections: @Composable () -> Unit = {},
) {
    var showUsage by rememberSaveable { mutableStateOf(false) }
    if (showUsage) usageSheet?.invoke { showUsage = false }
    var showAbout by rememberSaveable { mutableStateOf(false) }
    if (showAbout) AboutSheet(onDismiss = { showAbout = false })
    var replacing by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    // Nouvelle clé enregistrée : le formulaire se referme (le message de succès reste affiché).
    LaunchedEffect(state.saved) { if (state.saved) replacing = false }

    val c = PlanBTheme.colors
    val t = PlanBTheme.typography
    val space = PlanBTheme.spacing
    Column(
        modifier
            .padding(horizontal = space.screen)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(space.ml),
    ) {
        PlanBCard {
            Column(Modifier.padding(space.ml), verticalArrangement = Arrangement.spacedBy(space.s)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Clé API PRIM", style = t.screenTitle, modifier = Modifier.weight(1f))
                    if (usageSheet != null) {
                        IconButton(onClick = { showUsage = true }) {
                            Icon(painterResource(DesignR.drawable.ic_info), contentDescription = "Utilisation de ta clé", tint = c.link)
                        }
                    }
                }
                Text(
                    if (apiKey != null) "Enregistrée sur ce téléphone (${maskedApiKey(apiKey)})" else "Aucune clé enregistrée",
                    style = t.body,
                    color = c.onSurfaceMuted,
                )
                if (!replacing) {
                    state.message?.takeIf { state.saved }?.let { Text(it, style = t.detail, color = c.onTime) }
                    // Grande police : les boutons passent l'un sous l'autre au lieu de s'écraser.
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(space.s), verticalArrangement = Arrangement.spacedBy(space.s)) {
                        PlanBTonalButton("Remplacer la clé", onClick = { vm.reset(); replacing = true })
                        PlanBTextButton("Supprimer la clé", onClick = { confirmDelete = true }, destructive = true)
                    }
                }
            }
        }
        if (replacing) {
            Text(
                "La clé actuelle reste utilisée tant que la nouvelle n'a pas été vérifiée.",
                style = t.detail,
                color = c.onSurfaceMuted,
            )
            ApiKeyForm(state, vm)
            PlanBTextButton("Annuler", onClick = { vm.reset(); replacing = false })
        }
        ThemeCard(themeMode, onThemeChange)
        sections()
        AboutCard(onClick = { showAbout = true })
        Spacer(Modifier.height(space.screen))
    }

    if (confirmDelete) {
        PlanBConfirmDialog(
            title = "Supprimer la clé ?",
            text = "Sans clé, Plan B ne peut plus rien calculer : il faudra en saisir une nouvelle.",
            confirmLabel = "Supprimer",
            onConfirm = { confirmDelete = false; onDeleteKey() },
            onDismiss = { confirmDelete = false },
            destructive = true,
        )
    }
}

/** Thème de l'application : Clair, Sombre ou celui du téléphone (le widget suit toujours le téléphone). */
@Composable
private fun ThemeCard(mode: ThemeMode, onChange: (ThemeMode) -> Unit) {
    val t = PlanBTheme.typography
    val space = PlanBTheme.spacing
    val modes = ThemeMode.entries
    PlanBCard {
        Column(Modifier.padding(space.ml), verticalArrangement = Arrangement.spacedBy(space.s)) {
            Text("Thème", style = t.screenTitle)
            PlanBSegmentedControl(
                labels = modes.map { it.label },
                selectedIndex = modes.indexOf(mode),
                onSelect = { onChange(modes[it]) },
            )
        }
    }
}
