package fr.enorart.planb.designsystem.component

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import fr.enorart.planb.designsystem.theme.PlanBTheme

/**
 * Dialogue de confirmation : titre, explication, « [confirmLabel] » et « [dismissLabel] ».
 * [destructive] : le bouton de confirmation est en couleur `danger` (« Supprimer », « Arrêter »).
 */
@Composable
fun PlanBConfirmDialog(
    title: String,
    text: String?,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismissLabel: String = "Annuler",
    destructive: Boolean = false,
) {
    val c = PlanBTheme.colors
    val t = PlanBTheme.typography
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        titleContentColor = c.onSurface,
        textContentColor = c.onSurfaceMuted,
        shape = PlanBTheme.shapes.hero,
        title = { Text(title, style = t.screenTitle) },
        text = text?.let { { Text(it, style = t.body) } },
        confirmButton = { PlanBTextButton(confirmLabel, onClick = onConfirm, destructive = destructive) },
        dismissButton = { PlanBTextButton(dismissLabel, onClick = onDismiss) },
    )
}

@Preview(name = "Clair")
@Composable
private fun DialogPreviewLight() = DialogPreview(false)

@Preview(name = "Sombre")
@Composable
private fun DialogPreviewDark() = DialogPreview(true)

@Composable
private fun DialogPreview(dark: Boolean) = PlanBPreviewSurface(dark) {
    PlanBConfirmDialog(
        title = "Supprimer l'option « H + RER D » ?",
        text = "Elle sera retirée du trajet « Aller ».",
        confirmLabel = "Supprimer",
        onConfirm = {},
        onDismiss = {},
        destructive = true,
    )
}
