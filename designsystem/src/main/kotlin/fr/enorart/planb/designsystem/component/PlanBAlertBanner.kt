package fr.enorart.planb.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import fr.enorart.planb.designsystem.R
import fr.enorart.planb.designsystem.theme.PlanBTheme

/** Gravité d'un bandeau : interruption (`dangerContainer`) ou autre perturbation (`warningContainer`). */
enum class PlanBAlertTone { Danger, Warning }

private val AlertIconSize = 18.dp

/**
 * Bandeau d'info trafic dans une carte d'option ou le héros du suivi : icône du type, titre (2 lignes au plus),
 * « +N » s'il y a d'autres alertes, chevron. Rayon `segment`, marges `spacing.m` / `spacing.xs`, texte `bodyStrong`,
 * au moins `touchTarget` de haut. Toute la surface ouvre le détail (rôle bouton).
 */
@Composable
fun PlanBAlertBanner(
    text: String,
    icon: Painter,
    iconDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: PlanBAlertTone = PlanBAlertTone.Warning,
    moreCount: Int = 0,
) {
    val c = PlanBTheme.colors
    val space = PlanBTheme.spacing
    val (container, content) = when (tone) {
        PlanBAlertTone.Danger -> c.dangerContainer to c.onDangerContainer
        PlanBAlertTone.Warning -> c.warningContainer to c.onWarningContainer
    }
    Row(
        modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = space.touchTarget)
            .clip(PlanBTheme.shapes.segment)
            .background(container)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = space.m, vertical = space.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(space.s),
    ) {
        Icon(icon, contentDescription = iconDescription, tint = content, modifier = Modifier.size(AlertIconSize))
        Text(
            text,
            style = PlanBTheme.typography.bodyStrong,
            color = content,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (moreCount > 0) Text("+$moreCount", style = PlanBTheme.typography.badge, color = content)
        Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = "Détail", tint = content)
    }
}

@Preview(name = "Clair")
@Composable
private fun AlertBannerPreviewLight() = AlertBannerPreview(false)

@Preview(name = "Sombre")
@Composable
private fun AlertBannerPreviewDark() = AlertBannerPreview(true)

@Composable
private fun AlertBannerPreview(dark: Boolean) = PlanBPreviewSurface(dark) {
    val info = painterResource(R.drawable.ic_info)
    PlanBAlertBanner("Info trafic · Champ de Mars non desservie", info, "Perturbation", onClick = {})
    PlanBAlertBanner(
        "Info trafic · Trafic interrompu entre Stade de France et Creil jusqu'à la fin de service",
        info,
        "Interruption",
        onClick = {},
        tone = PlanBAlertTone.Danger,
        moreCount = 2,
    )
}
