package fr.enorart.planb.home

import fr.enorart.planb.designsystem.component.PlanBBottomSheet
import androidx.compose.foundation.background
import androidx.compose.ui.semantics.heading
import java.util.Locale
import fr.enorart.planb.designsystem.component.PlanBTrafficInfoChip
import fr.enorart.planb.designsystem.theme.PlanBTheme
import fr.enorart.planb.R
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.enorart.planb.core.engine.Alert
import fr.enorart.planb.core.engine.AlertKind
import fr.enorart.planb.core.engine.kind
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.semantics.semantics
import fr.enorart.planb.core.model.DisruptionEffect
import fr.enorart.planb.ui.LineBadge
import fr.enorart.planb.ui.badgeHeight
import androidx.compose.foundation.layout.FlowRow
import java.time.Instant

/** Contenu de la feuille de détail : un titre et les alertes à détailler. */
internal data class AlertSheetContent(
    val title: String,
    val alerts: List<Alert>,
    /** Tiroir de toute l'info trafic : ids des perturbations qui touchent le trajet ; null = pas de mention. */
    val onRouteIds: Set<String>? = null,
)

/**
 * Bandeau d'une ligne, dans une carte d'option : titre de la perturbation la plus grave, « +N » s'il y en a d'autres.
 * Rien n'est affiché sans alerte.
 */
@Composable
internal fun AlertBanner(alerts: List<Alert>, onClick: () -> Unit) {
    val first = alerts.firstOrNull() ?: return
    val (container, content) = colorsOf(first.disruption.effect)
    Surface(
        onClick = onClick,
        color = container,
        contentColor = content,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(first.kind.icon), contentDescription = first.kind.label(1), modifier = Modifier.padding(end = 8.dp).size(18.dp))
            Text(
                "Info trafic · ${first.disruption.title}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            val more = alerts.size - 1
            if (more > 0) Text("+$more", style = MaterialTheme.typography.labelLarge)
            Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = "Détail")
        }
    }
}

/** Titre du tiroir de toute l'info trafic (accueil et suivi). */
internal const val TRAFFIC_INFO_TITLE = "Info trafic"

/**
 * Sous la carte « Partir à » (et dans le suivi) : un seul bouton « Info trafic (3) » pour toute l'info trafic du
 * déplacement, qui touche ou non le trajet (choix de l'utilisatrice du 05/12/2026 : un seul endroit à regarder).
 * Masqué sans alerte ; les lignes dont l'info n'a pas pu être lue sont signalées dessous.
 */
@Composable
internal fun TrafficInfoButton(count: Int, failedLines: List<String>, loading: Boolean = false, onClick: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(PlanBTheme.spacing.xxs)) {
        // Sans perturbation, pas de puce (seul le message « indisponible » peut rester).
        if (count > 0) PlanBTrafficInfoChip(count = count, onClick = onClick, loading = loading)
        if (failedLines.isNotEmpty()) {
            Text(
                "Info trafic indisponible : ${failedLines.joinToString(", ")}",
                style = PlanBTheme.typography.detail,
                color = PlanBTheme.colors.onSurfaceMuted,
            )
        }
    }
}

/** Tiroir de détail ([PlanBBottomSheet]) : alertes regroupées par type, titre, plages, lignes et options, texte complet. */
@Composable
internal fun AlertSheet(content: AlertSheetContent, optionNames: Map<String, String>, now: Instant, onDismiss: () -> Unit) {
    PlanBBottomSheet(onDismiss = onDismiss, title = content.title) {
        // Regroupées par type, du plus grave au plus prévisible ; groupes vides masqués.
        val groups = content.alerts.groupBy { it.kind }
        AlertKind.entries.filter { it in groups }.forEach { kind ->
            val alerts = groups.getValue(kind)
            KindHeader(kind, alerts.size, Modifier.padding(top = PlanBTheme.spacing.s))
            alerts.forEachIndexed { index, alert ->
                if (index > 0) HorizontalDivider(color = PlanBTheme.colors.outlineSoft)
                AlertDetail(alert, optionNames, now, content.onRouteIds?.let { alert.disruption.id in it })
            }
        }
    }
}

@Composable
private fun AlertDetail(alert: Alert, optionNames: Map<String, String>, now: Instant, onRoute: Boolean? = null) {
    val c = PlanBTheme.colors
    val t = PlanBTheme.typography
    val space = PlanBTheme.spacing
    val d = alert.disruption
    val withLogos = alert.lineRefs.isNotEmpty() && alert.lineRefs.size == alert.lineLabels.size
    Column(verticalArrangement = Arrangement.spacedBy(space.xxs)) {
        val titleColor = if (d.effect == DisruptionEffect.NO_SERVICE) c.danger else c.onSurface
        if (withLogos) {
            // Titre précédé des logos des lignes ; « RER D : » en tête du titre devient le logo.
            Row(horizontalArrangement = Arrangement.spacedBy(space.s)) {
                Row(horizontalArrangement = Arrangement.spacedBy(space.xxs), modifier = Modifier.padding(top = space.xxxs)) {
                    alert.lineRefs.zip(alert.lineLabels).forEach { (ref, label) -> LineBadge(ref, label, height = badgeHeight(t.bodyStrong)) }
                }
                Text(titleWithoutLine(d.title, alert.lineLabels), style = t.bodyStrong, color = titleColor, modifier = Modifier.weight(1f))
            }
        } else {
            Text(d.title, style = t.bodyStrong, color = titleColor)
        }
        periodsText(d.periods, now).takeIf { it.isNotEmpty() }?.let {
            Text(it.replaceFirstChar(Char::uppercase), style = t.detail, color = c.onSurface)
        }
        // Lignes déjà dans le titre (logos) : il ne reste que les options touchées.
        // Tiroir de toute l'info trafic : touche-t-elle le trajet (pastille), ou seulement une de tes lignes ?
        onRoute?.let {
            if (it) {
                Text(
                    "Sur ton trajet",
                    style = t.detail,
                    color = c.onTonal,
                    modifier = Modifier
                        .background(c.tonal, PlanBTheme.shapes.pill)
                        .padding(horizontal = space.s, vertical = space.xxxs),
                )
            } else {
                Text("Sur tes lignes", style = t.detail, color = c.onSurfaceMuted)
            }
        }
        val concerned = concernedText(if (withLogos) emptyList() else alert.lineLabels, alert.optionIds.mapNotNull(optionNames::get))
        if (concerned.isNotBlank()) {
            Text(concerned, style = t.detail, color = c.onSurfaceMuted)
        }
        d.message?.let { Text(it, style = t.body, color = c.onSurface) }
    }
}

/** En-tête d'un groupe du tiroir : icône du type et surtitre, ex. « PERTURBATIONS · 2 ». */
@Composable
private fun KindHeader(kind: AlertKind, count: Int, modifier: Modifier = Modifier) {
    val c = PlanBTheme.colors
    val t = PlanBTheme.typography
    val color = if (kind == AlertKind.INTERRUPTION) c.danger else c.onSurfaceMuted
    Row(modifier.semantics(mergeDescendants = true) { heading() }, verticalAlignment = Alignment.CenterVertically) {
        // À la taille du texte : grandit avec la police du téléphone.
        Icon(painterResource(kind.icon), contentDescription = null, tint = color, modifier = Modifier.size(badgeHeight(t.bodyStrong)))
        Spacer(Modifier.width(PlanBTheme.spacing.s))
        Text("${kind.label(count)} · $count".uppercase(Locale.FRENCH), style = t.overline, color = color)
    }
}

/** Icône d'un type : croix (interruption, arrêt non desservi), « ! » (perturbation), plot (travaux). */
private val AlertKind.icon: Int
    get() = when (this) {
        AlertKind.INTERRUPTION -> R.drawable.ic_cancel
        AlertKind.DISRUPTION -> R.drawable.ic_warning
        AlertKind.WORKS -> R.drawable.ic_traffic_cone
    }

/** Libellé d'un type, au singulier pour une seule info. */
internal fun AlertKind.label(count: Int): String = when (this) {
    AlertKind.INTERRUPTION -> if (count > 1) "Interruptions" else "Interruption"
    AlertKind.DISRUPTION -> if (count > 1) "Perturbations" else "Perturbation"
    AlertKind.WORKS -> "Travaux"
}

/** Interruption : couleurs d'erreur ; autres perturbations : couleurs tertiaires, plus discrètes. */
@Composable
private fun colorsOf(effect: DisruptionEffect): Pair<Color, Color> = when (effect) {
    DisruptionEffect.NO_SERVICE -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    else -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
}
