package fr.enorart.planb.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerColors
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import fr.enorart.planb.designsystem.theme.PlanBTheme
import java.time.LocalTime

/** Présentation du sélecteur : cadran (aiguille) ou saisie au clavier. */
enum class PlanBTimePickerMode { Dial, Keyboard }

/**
 * Fenêtre de choix d'une heure (24 h), aux couleurs Plan B : fond `surface`, rayon `hero`, cadran `surfaceMuted`,
 * aiguille `link`, champs heure / minute `tonal` quand ils sont actifs. [title] facultatif (`screenTitle`).
 * [allowModeSwitch] : lien « Saisir au clavier » / « Choisir sur le cadran » sous le sélecteur.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanBTimePickerDialog(
    initial: LocalTime,
    onConfirm: (LocalTime) -> Unit,
    onDismiss: () -> Unit,
    title: String? = null,
    confirmLabel: String = "OK",
    dismissLabel: String = "Annuler",
    initialMode: PlanBTimePickerMode = PlanBTimePickerMode.Dial,
    allowModeSwitch: Boolean = true,
) {
    val state = rememberTimePickerState(initialHour = initial.hour, initialMinute = initial.minute, is24Hour = true)
    var mode by rememberSaveable { mutableStateOf(initialMode) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PlanBTheme.colors.surface,
        shape = PlanBTheme.shapes.hero,
        title = title?.let {
            { Text(it, style = PlanBTheme.typography.screenTitle, color = PlanBTheme.colors.onSurface, modifier = Modifier.semantics { heading() }) }
        },
        text = {
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(PlanBTheme.spacing.s),
            ) {
                when (mode) {
                    PlanBTimePickerMode.Dial -> TimePicker(state, colors = planBTimePickerColors())
                    PlanBTimePickerMode.Keyboard -> TimeInput(state, colors = planBTimePickerColors())
                }
                if (allowModeSwitch) {
                    PlanBTextButton(
                        if (mode == PlanBTimePickerMode.Dial) "Saisir au clavier" else "Choisir sur le cadran",
                        onClick = {
                            mode = if (mode == PlanBTimePickerMode.Dial) PlanBTimePickerMode.Keyboard else PlanBTimePickerMode.Dial
                        },
                    )
                }
            }
        },
        confirmButton = { PlanBTextButton(confirmLabel, onClick = { onConfirm(LocalTime.of(state.hour, state.minute)) }) },
        dismissButton = { PlanBOutlinedButton(dismissLabel, onClick = onDismiss) },
    )
}

/** Couleurs du sélecteur Material, reprises des jetons Plan B (aucune couleur Material par défaut). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun planBTimePickerColors(): TimePickerColors {
    val c = PlanBTheme.colors
    return TimePickerDefaults.colors(
        containerColor = c.surface,
        clockDialColor = c.surfaceMuted,
        clockDialSelectedContentColor = c.surface,
        clockDialUnselectedContentColor = c.onSurface,
        selectorColor = c.link,
        periodSelectorBorderColor = c.outline,
        periodSelectorSelectedContainerColor = c.tonal,
        periodSelectorUnselectedContainerColor = c.surface,
        periodSelectorSelectedContentColor = c.onTonal,
        periodSelectorUnselectedContentColor = c.onSurfaceMuted,
        timeSelectorSelectedContainerColor = c.tonal,
        timeSelectorUnselectedContainerColor = c.surfaceMuted,
        timeSelectorSelectedContentColor = c.onTonal,
        timeSelectorUnselectedContentColor = c.onSurface,
    )
}

/**
 * Heure affichée dans un bouton à contour (« 07:30 ») ; un appui ouvre [PlanBTimePickerDialog]. Le choix est
 * renvoyé par [onTimeChange]. [dialogTitle] : titre de la fenêtre (ex. « Début de la plage »). TalkBack lit
 * [contentDescription] s'il est fourni (ex. « Début de la plage : 07:30 »), sinon l'heure.
 */
@Composable
fun PlanBTimeField(
    time: LocalTime,
    onTimeChange: (LocalTime) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    dialogTitle: String? = null,
    contentDescription: String? = null,
    initialMode: PlanBTimePickerMode = PlanBTimePickerMode.Dial,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val label = "%02d:%02d".format(time.hour, time.minute)
    PlanBOutlinedButton(
        label,
        onClick = { open = true },
        enabled = enabled,
        modifier = modifier.then(
            if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier,
        ),
    )
    if (open) {
        PlanBTimePickerDialog(
            initial = time,
            onConfirm = { open = false; onTimeChange(it) },
            onDismiss = { open = false },
            title = dialogTitle,
            initialMode = initialMode,
        )
    }
}

@Preview(name = "Clair")
@Composable
private fun TimeFieldPreviewLight() = TimeFieldPreview(false)

@Preview(name = "Sombre")
@Composable
private fun TimeFieldPreviewDark() = TimeFieldPreview(true)

@Composable
private fun TimeFieldPreview(dark: Boolean) = PlanBPreviewSurface(dark) {
    PlanBTimeField(LocalTime.of(7, 30), onTimeChange = {})
    PlanBTimeField(LocalTime.of(18, 0), onTimeChange = {}, enabled = false)
}

// La fenêtre elle-même ne s'affiche pas dans l'aperçu statique : on montre le cadran et la saisie avec les couleurs Plan B.
@OptIn(ExperimentalMaterial3Api::class)
@Preview(name = "Cadran clair", heightDp = 900)
@Composable
private fun TimePickerPreviewLight() = PlanBPreviewSurface(false) {
    TimePicker(rememberTimePickerState(8, 12, true), colors = planBTimePickerColors())
    TimeInput(rememberTimePickerState(8, 12, true), colors = planBTimePickerColors())
}

@OptIn(ExperimentalMaterial3Api::class)
@Preview(name = "Cadran sombre", heightDp = 900)
@Composable
private fun TimePickerPreviewDark() = PlanBPreviewSurface(true) {
    TimePicker(rememberTimePickerState(8, 12, true), colors = planBTimePickerColors())
    TimeInput(rememberTimePickerState(8, 12, true), colors = planBTimePickerColors())
}
