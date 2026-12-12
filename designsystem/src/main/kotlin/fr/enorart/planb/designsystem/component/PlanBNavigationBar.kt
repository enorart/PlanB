package fr.enorart.planb.designsystem.component

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.enorart.planb.designsystem.R
import fr.enorart.planb.designsystem.theme.PlanBTheme

/** Un onglet de la barre de navigation : libellé et icône en trait (`ic_nav_*`). */
data class PlanBNavigationItem(val label: String, @DrawableRes val icon: Int)

/** Hauteur de la barre (hors barre de gestes du système). */
private val BarHeight = 76.dp
/** Icône, et pastille de l'onglet actif derrière elle. */
private val IconSize = 22.dp
private val IndicatorWidth = 56.dp
private val IndicatorHeight = 30.dp

/**
 * Barre de navigation du bas (Départs · Trajets · Paramètres).
 *
 * Fond `surface`, filet `outlineSoft` de 1 dp en haut, 76 dp de haut (plus en grande police si besoin), au-dessus de la
 * barre de gestes. Onglets de largeur égale : icône 22 dp, libellé `navLabel` (13 sp) dessous. Actif : pastille
 * 56 × 30 dp en `pill` et `tonal` derrière l'icône, icône et libellé `onTonal`, libellé en 700 ; les autres :
 * `onSurfaceMuted`, libellé en 600. En grande police, un libellé trop long rétrécit au lieu de passer à la ligne.
 * Accessibilité : la barre est un groupe, chaque onglet un onglet sélectionnable lu par son libellé.
 */
@Composable
fun PlanBNavigationBar(
    items: List<PlanBNavigationItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = PlanBTheme.colors
    Surface(modifier.fillMaxWidth(), color = c.surface, contentColor = c.onSurface) {
        Column {
            HorizontalDivider(thickness = 1.dp, color = c.outlineSoft)
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().heightIn(min = BarHeight).selectableGroup(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEachIndexed { index, item ->
                    NavigationTab(
                        item,
                        selected = index == selectedIndex,
                        onClick = { onSelect(index) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun NavigationTab(item: PlanBNavigationItem, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val c = PlanBTheme.colors
    val content = if (selected) c.onTonal else c.onSurfaceMuted
    val label = PlanBTheme.typography.navLabel.let { if (selected) it else it.copy(fontWeight = FontWeight.SemiBold) }
    Column(
        modifier
            .heightIn(min = BarHeight)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = PlanBTheme.spacing.xxs, vertical = PlanBTheme.spacing.s),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(PlanBTheme.spacing.xxs, Alignment.CenterVertically),
    ) {
        Box(
            Modifier
                .size(IndicatorWidth, IndicatorHeight)
                .then(if (selected) Modifier.background(c.tonal, PlanBTheme.shapes.pill) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(item.icon), contentDescription = null, tint = content, modifier = Modifier.size(IconSize))
        }
        BasicText(
            item.label,
            style = label.copy(color = content),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(minFontSize = MinFittedSize, maxFontSize = label.fontSize, stepSize = FittedStep),
        )
    }
}

private val MinFittedSize = 8.sp
private val FittedStep = 0.5.sp

private val PreviewItems = listOf(
    PlanBNavigationItem("Départs", R.drawable.ic_nav_departs),
    PlanBNavigationItem("Trajets", R.drawable.ic_nav_trajets),
    PlanBNavigationItem("Paramètres", R.drawable.ic_nav_parametres),
)

@Preview(name = "Clair")
@Composable
private fun NavigationBarPreviewLight() = NavigationBarPreview(false)

@Preview(name = "Sombre")
@Composable
private fun NavigationBarPreviewDark() = NavigationBarPreview(true)

@Composable
private fun NavigationBarPreview(dark: Boolean) = PlanBPreviewSurface(dark) {
    PlanBNavigationBar(PreviewItems, selectedIndex = 0, onSelect = {})
    PlanBNavigationBar(PreviewItems, selectedIndex = 2, onSelect = {})
}
