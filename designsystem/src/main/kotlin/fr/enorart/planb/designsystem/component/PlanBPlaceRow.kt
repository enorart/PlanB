package fr.enorart.planb.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import fr.enorart.planb.designsystem.R
import fr.enorart.planb.designsystem.theme.PlanBTheme

/** Icône d'un lieu : arrêt de transport, ou point sur la carte (adresse, point d'intérêt). */
enum class PlanBPlaceIcon { Stop, Pin }

/** Icône à 1,3 fois la taille du titre, comme les pictos de lignes et les icônes de l'info trafic. */
private const val ICON_SCALE = 1.3f

/** Au-delà de cette taille de police (réglage du téléphone), le sous-titre peut passer sur deux lignes. */
private const val LARGE_FONT_SCALE = 1.3f

/**
 * Un lieu dans une liste (résultat de recherche), en version compacte : icône seule à gauche (comme les icônes de type
 * de l'info trafic : sans fond, `onSurfaceMuted`, à la hauteur du titre, elle grandit avec la police), titre suivi des
 * pictos de [lines] (qui passent à la ligne en grande police), puis [subtitle] sur une ligne en `caption`
 * (arrondissement, commune, code postal…).
 * Pas de clic ni de marge extérieure : à poser dans une ligne de [PlanBChoiceList] ou une carte.
 * TalkBack lit la ligne d'un bloc (titre, lignes, sous-titre).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlanBPlaceRow(
    icon: PlanBPlaceIcon,
    title: String,
    subtitle: String?,
    modifier: Modifier = Modifier,
    lines: (@Composable () -> Unit)? = null,
) {
    val c = PlanBTheme.colors
    val t = PlanBTheme.typography
    val space = PlanBTheme.spacing
    Row(
        modifier.semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(space.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val res = when (icon) {
            PlanBPlaceIcon.Stop -> R.drawable.ic_place_stop
            PlanBPlaceIcon.Pin -> R.drawable.ic_place_pin
        }
        // Hauteur de ligne du titre, en dp : suit la taille de police du téléphone.
        val iconSize = with(LocalDensity.current) { (t.bodyStrong.fontSize * ICON_SCALE).toDp() }
        Icon(painterResource(res), contentDescription = null, tint = c.onSurfaceMuted, modifier = Modifier.size(iconSize))
        Column {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(space.xs),
                verticalArrangement = Arrangement.spacedBy(space.xxxs),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, style = t.bodyStrong, color = c.onSurface)
                lines?.invoke()
            }
            subtitle?.let {
                // Une ligne (compact) ; deux en grande police, pour ne pas perdre la commune et le code postal.
                val maxLines = if (LocalDensity.current.fontScale > LARGE_FONT_SCALE) 2 else 1
                Text(it, style = t.caption, color = c.onSurfaceMuted, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Preview(name = "Clair")
@Composable
private fun PlaceRowPreviewLight() = PlaceRowPreview(false)

@Preview(name = "Sombre")
@Composable
private fun PlaceRowPreviewDark() = PlaceRowPreview(true)

@Composable
private fun PlaceRowPreview(dark: Boolean) = PlanBPreviewSurface(dark) {
    PlanBPlaceRow(PlanBPlaceIcon.Stop, "Gare du Nord", "10e arrondissement · Paris 75010") {
        LinePill("D", LineStyle.Known.getValue("D"), size = 18.dp)
        LinePill("H", LineStyle.Known.getValue("H"), size = 18.dp)
    }
    PlanBPlaceRow(PlanBPlaceIcon.Pin, "Musée du Louvre", "Musée · 1er arrondissement · Paris 75001")
    PlanBPlaceRow(PlanBPlaceIcon.Pin, "10 Rue de Rivoli", "4e arrondissement · Paris 75004")
}
