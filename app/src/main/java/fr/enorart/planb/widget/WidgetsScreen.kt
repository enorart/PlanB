package fr.enorart.planb.widget

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import fr.enorart.planb.R
import fr.enorart.planb.core.config.WidgetConfig
import fr.enorart.planb.designsystem.component.PlanBCard
import fr.enorart.planb.designsystem.component.PlanBCardTone
import fr.enorart.planb.designsystem.component.PlanBTextButton
import fr.enorart.planb.designsystem.component.PlanBTonalButton
import fr.enorart.planb.designsystem.theme.PlanBTheme

/**
 * Section « Widgets » des Paramètres (sous la clé PRIM) : widgets posés, leurs réglages, ajout d'un widget à l'écran
 * d'accueil. Le coût du rafraîchissement automatique est dans « Utilisation de ta clé ».
 */
@Composable
fun WidgetsSection(placed: List<WidgetConfig>?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var pinRefused by rememberSaveable { mutableStateOf(false) }
    val c = PlanBTheme.colors
    val t = PlanBTheme.typography
    val space = PlanBTheme.spacing
    PlanBCard(modifier) {
        Column(Modifier.padding(space.ml), verticalArrangement = Arrangement.spacedBy(space.s)) {
            Text("Widgets", style = t.screenTitle)
            Text(
                "Le widget affiche sur ton écran d'accueil quand partir et par quelle option. Tu peux en poser " +
                    "plusieurs, par exemple un pour l'Aller et un pour le Retour.",
                style = t.body,
                color = c.onSurfaceMuted,
            )
            val widgets = placed.orEmpty()
            if (widgets.isEmpty()) {
                Text(
                    if (placed == null) "Recherche des widgets posés…" else "Aucun widget posé : aucun rafraîchissement automatique.",
                    style = t.body,
                )
            }
            widgets.forEachIndexed { index, config -> WidgetCard(context, index + 1, config) }
            PlanBTonalButton(
                "Ajouter un widget à l'écran d'accueil",
                onClick = { pinRefused = !WidgetPins.request(context) },
                icon = painterResource(R.drawable.ic_add),
            )
            if (pinRefused) Text(PIN_INSTRUCTIONS, style = t.body)
        }
    }
}

@Composable
private fun WidgetCard(context: Context, number: Int, config: WidgetConfig) {
    val space = PlanBTheme.spacing
    PlanBCard(onClick = { context.startActivity(WidgetConfigActivity.intent(context, config.widgetId)) }) {
        Row(Modifier.padding(space.ml), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Widget $number", style = PlanBTheme.typography.bodyStrong)
                Text(config.summary(), style = PlanBTheme.typography.body, color = PlanBTheme.colors.onSurfaceMuted)
            }
            Spacer(Modifier.width(space.s))
            PlanBTextButton("Modifier", onClick = { context.startActivity(WidgetConfigActivity.intent(context, config.widgetId)) })
        }
    }
}

/** Petite carte de l'accueil tant qu'aucun widget n'est posé : fait connaître le widget. */
@Composable
fun WidgetHintCard(onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var pinRefused by rememberSaveable { mutableStateOf(false) }
    val t = PlanBTheme.typography
    PlanBCard(modifier, tone = PlanBCardTone.Tonal) {
        Column(Modifier.padding(PlanBTheme.spacing.ml)) {
            Text("Ajoute Plan B à ton écran d'accueil", style = t.bodyStrong)
            Text("Quand partir et par quelle option, sans ouvrir l'application.", style = t.body)
            if (pinRefused) Text(PIN_INSTRUCTIONS, style = t.detail, modifier = Modifier.padding(top = PlanBTheme.spacing.xxs))
            Row {
                PlanBTextButton("Ajouter le widget", onClick = { pinRefused = !WidgetPins.request(context) })
                PlanBTextButton("Plus tard", onClick = onDismiss)
            }
        }
    }
}

private const val PIN_INSTRUCTIONS =
    "Ton écran d'accueil ne permet pas l'ajout depuis l'application : appui long sur l'écran d'accueil → Widgets → Plan B."
