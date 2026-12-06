package fr.enorart.planb.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import fr.enorart.planb.designsystem.theme.PlanBTheme

/** Ton d'une [PlanBCard]. */
enum class PlanBCardTone {
    /** Carte ordinaire : fond `surface`, bord `outlineSoft` (options, trajets, réglages). */
    Default,
    /** Carte mise en avant : fond `tonal` (option cochée, trajet en cours, suggestion). */
    Tonal,
    /** Problème : fond `dangerContainer`. */
    Danger,
}

/** Épaisseur du bord des cartes ordinaires. */
private val CardBorder = 1.dp

/**
 * Carte Plan B (rayon `card`). Avec [onClick] : cliquable (ondulation, rôle bouton pour TalkBack) ; sans, carte simple.
 * Le contenu gère son propre intérieur (souvent `spacing.ml`).
 */
@Composable
fun PlanBCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    tone: PlanBCardTone = PlanBCardTone.Default,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = PlanBTheme.colors
    val (container, onContainer) = when (tone) {
        PlanBCardTone.Default -> c.surface to c.onSurface
        PlanBCardTone.Tonal -> c.tonal to c.onTonal
        PlanBCardTone.Danger -> c.dangerContainer to c.onDangerContainer
    }
    val colors = CardDefaults.cardColors(containerColor = container, contentColor = onContainer)
    val border = if (tone == PlanBCardTone.Default) BorderStroke(CardBorder, c.outlineSoft) else null
    val shape = PlanBTheme.shapes.card
    if (onClick != null) Card(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = shape, colors = colors, border = border, content = content)
    else Card(modifier = modifier.fillMaxWidth(), shape = shape, colors = colors, border = border, content = content)
}

@Preview(name = "Clair")
@Composable
private fun CardPreviewLight() = CardPreview(false)

@Preview(name = "Sombre")
@Composable
private fun CardPreviewDark() = CardPreview(true)

@Composable
private fun CardPreview(dark: Boolean) = PlanBPreviewSurface(dark) {
    val t = PlanBTheme.typography
    val pad = Modifier.padding(PlanBTheme.spacing.ml)
    PlanBCard(onClick = {}) { Text("Aller", style = t.screenTitle, modifier = pad) }
    PlanBCard(tone = PlanBCardTone.Tonal) { Text("Option cochée", style = t.bodyStrong, modifier = pad) }
    PlanBCard(tone = PlanBCardTone.Danger) { Text("Train impossible", style = t.body, modifier = pad) }
}
