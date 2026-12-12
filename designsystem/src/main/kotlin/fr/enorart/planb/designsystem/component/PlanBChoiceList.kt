package fr.enorart.planb.designsystem.component

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import fr.enorart.planb.designsystem.theme.PlanBTheme

/** Hauteur maximale : environ 5 lignes et demie, la ligne coupée en bas montre qu'il y a une suite. */
private val ChoiceListMaxHeight = 264.dp
private val ChoiceListBorder = 1.dp

/**
 * Liste de choix défilante dont chaque élément est un simple texte (gares d'une ligne) : voir la version à contenu
 * libre ci-dessous.
 */
@Composable
fun <T> PlanBChoiceList(
    items: List<T>,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    key: ((T) -> Any)? = null,
    emptyText: String? = null,
) = PlanBChoiceList(items, onSelect, modifier, key, emptyText) { item ->
    Text(label(item), style = PlanBTheme.typography.body, color = PlanBTheme.colors.onSurface)
}

/**
 * Liste de choix défilante : un cadre de hauteur bornée, une ligne touchable par élément (au moins `touchTarget` de
 * haut, rôle bouton, contenu dessiné par [itemContent], par exemple un [PlanBPlaceRow]), et un [PlanBScrollbar] à
 * droite dès que la liste dépasse.
 * Utilisable dans un tiroir qui défile déjà ([PlanBBottomSheet]) : la liste défile d'abord, puis le tiroir.
 * Quand [items] change (nouvelle saisie), la liste revient en haut. Vide : [emptyText], s'il est donné.
 * [key] : identifiant stable et **unique** de chaque élément (facultatif).
 */
@Composable
fun <T> PlanBChoiceList(
    items: List<T>,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    key: ((T) -> Any)? = null,
    emptyText: String? = null,
    itemContent: @Composable (T) -> Unit,
) {
    val c = PlanBTheme.colors
    val space = PlanBTheme.spacing
    if (items.isEmpty()) {
        emptyText?.let { Text(it, style = PlanBTheme.typography.detail, color = c.onSurfaceMuted, modifier = modifier.padding(vertical = space.s)) }
        return
    }
    val state = rememberLazyListState()
    LaunchedEffect(items) { state.scrollToItem(0) }
    val shape = PlanBTheme.shapes.segment
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(max = ChoiceListMaxHeight)
            .clip(shape)
            .background(c.surface)
            .border(ChoiceListBorder, c.outlineSoft, shape),
    ) {
        LazyColumn(Modifier.weight(1f), state = state) {
            itemsIndexed(items, key = key?.let { k -> { _: Int, item: T -> k(item) } }) { index, item ->
                // Filet en retrait (comme le texte) : il s'arrête aussi avant la gouttière de l'ascenseur.
                if (index > 0) HorizontalDivider(Modifier.padding(start = space.ml), thickness = ChoiceListBorder, color = c.outlineSoft)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = space.touchTarget)
                        .clickable(role = Role.Button) { onSelect(item) }
                        // Lignes compactes : la hauteur minimale `touchTarget` reste garantie.
                        .padding(horizontal = space.ml, vertical = space.xs),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    itemContent(item)
                }
            }
        }
        // Gouttière de l'ascenseur, hors de la liste : aucune ligne n'a de zone morte sous le pouce.
        if (state.canScrollForward || state.canScrollBackward) PlanBScrollbar(state)
    }
}

@Preview(name = "Clair")
@Composable
private fun ChoiceListPreviewLight() = ChoiceListPreview(false)

@Preview(name = "Sombre")
@Composable
private fun ChoiceListPreviewDark() = ChoiceListPreview(true)

@Composable
private fun ChoiceListPreview(dark: Boolean) = PlanBPreviewSurface(dark) {
    PlanBChoiceList((1..30).map { "Gare $it" }, label = { it }, onSelect = {})
    PlanBChoiceList(listOf("Gare A", "Gare B"), label = { it }, onSelect = {})
    PlanBChoiceList(emptyList<String>(), label = { it }, onSelect = {}, emptyText = "Aucune gare ne correspond")
}
