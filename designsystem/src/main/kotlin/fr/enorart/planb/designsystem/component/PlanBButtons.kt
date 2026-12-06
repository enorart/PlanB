package fr.enorart.planb.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import fr.enorart.planb.designsystem.theme.PlanBTheme

/*
 * Boutons Plan B : forme `pill`, zone tactile ≥ `touchTarget`, texte `bodyStrong`.
 * - PlanBButton : action principale d'un écran hors carte héros (« Enregistrer », « Générer les propositions »).
 *   Bleu en clair, pervenche en sombre : l'orange reste à la carte héros (HeroAction) et au plan B.
 * - PlanBTonalButton : action secondaire (« Rafraîchir », « Ajouter une option »).
 * - PlanBOutlinedButton : action neutre (« Annuler », « Ajouter un train », « − » / « + »).
 * - PlanBTextButton : lien d'action (« Changer », « Modifier ») ; [destructive] = couleur `danger` (« Supprimer »).
 */

private val SpinnerStroke = 2.dp

/** Icône et chargement éventuels, puis le texte. */
@Composable
private fun RowScope.ButtonContent(text: String, icon: Painter?, busy: Boolean) {
    when {
        busy -> CircularProgressIndicator(Modifier.size(ButtonDefaults.IconSize), color = LocalContentColor.current, strokeWidth = SpinnerStroke)
        icon != null -> Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
    }
    if (busy || icon != null) Spacer(Modifier.width(ButtonDefaults.IconSpacing))
    Text(text, style = PlanBTheme.typography.bodyStrong)
}

/** Bouton principal ; [busy] : chargement à la place de l'icône, bouton désactivé pendant l'appel. */
@Composable
fun PlanBButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busy: Boolean = false,
    icon: Painter? = null,
) {
    Button(
        onClick = onClick,
        enabled = enabled && !busy,
        modifier = modifier.heightIn(min = PlanBTheme.spacing.touchTarget),
        shape = PlanBTheme.shapes.pill,
    ) { ButtonContent(text, icon, busy) }
}

@Composable
fun PlanBTonalButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: Painter? = null) {
    val c = PlanBTheme.colors
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = PlanBTheme.spacing.touchTarget),
        shape = PlanBTheme.shapes.pill,
        colors = ButtonDefaults.filledTonalButtonColors(containerColor = c.tonal, contentColor = c.onTonal),
    ) { ButtonContent(text, icon, busy = false) }
}

@Composable
fun PlanBOutlinedButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: Painter? = null,
) {
    val c = PlanBTheme.colors
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = PlanBTheme.spacing.touchTarget),
        shape = PlanBTheme.shapes.pill,
        border = BorderStroke(ButtonDefaults.outlinedButtonBorder(enabled).width, if (enabled) c.outline else c.outlineSoft),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = c.onSurface),
    ) { ButtonContent(text, icon, busy = false) }
}

@Composable
fun PlanBTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    destructive: Boolean = false,
    busy: Boolean = false,
) {
    val c = PlanBTheme.colors
    TextButton(
        onClick = onClick,
        enabled = enabled && !busy,
        modifier = modifier.heightIn(min = PlanBTheme.spacing.touchTarget),
        shape = PlanBTheme.shapes.pill,
        colors = ButtonDefaults.textButtonColors(contentColor = if (destructive) c.danger else c.link),
    ) { ButtonContent(text, icon = null, busy = busy) }
}

@Preview(name = "Clair")
@Composable
private fun ButtonsPreviewLight() = ButtonsPreview(false)

@Preview(name = "Sombre")
@Composable
private fun ButtonsPreviewDark() = ButtonsPreview(true)

@Composable
private fun ButtonsPreview(dark: Boolean) = PlanBPreviewSurface(dark) {
    PlanBButton("Enregistrer", onClick = {})
    PlanBButton("Vérification…", onClick = {}, busy = true)
    Row {
        PlanBTonalButton("Rafraîchir", onClick = {})
        PlanBOutlinedButton("Annuler", onClick = {})
    }
    Row {
        PlanBTextButton("Changer", onClick = {})
        PlanBTextButton("Supprimer", onClick = {}, destructive = true)
    }
}
