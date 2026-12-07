package fr.enorart.planb.designsystem.component

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import fr.enorart.planb.designsystem.theme.PlanBTheme

/** Largeur du pouce au repos et quand on le tient, hauteur minimale, écart avec le bord droit. */
private val ThumbWidth = 4.dp
private val ThumbWidthDragging = 8.dp
private val ThumbMinHeight = 32.dp
private val ThumbInset = 4.dp

/** Géométrie d'une liste paresseuse, estimée d'après les éléments visibles (hauteurs proches les unes des autres). */
private class ListGeometry(val itemSize: Float, val scrolled: Float, val scrollRange: Float, val viewport: Float) {
    val contentSize get() = scrollRange + viewport
}

private fun LazyListState.geometry(): ListGeometry? {
    val info = layoutInfo
    val visible = info.visibleItemsInfo
    if (visible.isEmpty() || info.totalItemsCount == 0) return null
    val itemSize = visible.sumOf { it.size + info.mainAxisItemSpacing }.toFloat() / visible.size
    val viewport = (info.viewportEndOffset - info.viewportStartOffset).toFloat()
    val content = itemSize * info.totalItemsCount
    val range = (content - viewport).coerceAtLeast(0f)
    if (range <= 0f) return null
    val scrolled = (firstVisibleItemIndex * itemSize + firstVisibleItemScrollOffset).coerceIn(0f, range)
    return ListGeometry(itemSize, scrolled, range, viewport)
}

/**
 * Ascenseur d'une liste paresseuse ([state]) : à poser à droite de la liste, sur toute sa hauteur.
 * Visible seulement quand la liste dépasse ; on le fait glisser (ou on touche la bande) pour parcourir toute la liste.
 * La bande tactile fait `touchTarget` de large ; le pouce, fin au repos (`onSurfaceMuted`), s'élargit tenu (`link`).
 * Ignoré par TalkBack : la liste se parcourt déjà au geste.
 */
@Composable
fun PlanBScrollbar(state: LazyListState, modifier: Modifier = Modifier) {
    val c = PlanBTheme.colors
    var dragging by remember { mutableStateOf(false) }
    val idle = c.onSurfaceMuted
    val held = c.link

    // Amène la liste à la position qui place le centre du pouce sous le doigt.
    fun jumpTo(y: Float, trackHeight: Float, minThumbPx: Float) {
        val g = state.geometry() ?: return
        val thumb = (trackHeight * g.viewport / g.contentSize).coerceIn(minThumbPx, trackHeight)
        val travel = trackHeight - thumb
        if (travel <= 0f) return
        val fraction = ((y - thumb / 2) / travel).coerceIn(0f, 1f)
        val target = fraction * g.scrollRange
        val index = (target / g.itemSize).toInt().coerceIn(0, state.layoutInfo.totalItemsCount - 1)
        state.requestScrollToItem(index, (target - index * g.itemSize).toInt())
    }

    Box(
        modifier
            .fillMaxHeight()
            .width(PlanBTheme.spacing.touchTarget)
            .clearAndSetSemantics {}
            .pointerInput(state) {
                detectTapGestures { if (state.geometry() != null) jumpTo(it.y, size.height.toFloat(), ThumbMinHeight.toPx()) }
            }
            .pointerInput(state) {
                detectVerticalDragGestures(
                    onDragStart = {
                        if (state.geometry() != null) {
                            dragging = true
                            jumpTo(it.y, size.height.toFloat(), ThumbMinHeight.toPx())
                        }
                    },
                    onDragEnd = { dragging = false },
                    onDragCancel = { dragging = false },
                    onVerticalDrag = { change, _ ->
                        if (dragging) {
                            change.consume()
                            jumpTo(change.position.y, size.height.toFloat(), ThumbMinHeight.toPx())
                        }
                    },
                )
            }
            // Lu pendant le dessin : défiler redessine le pouce sans recomposer.
            .drawBehind {
                val g = state.geometry() ?: return@drawBehind
                val track = size.height
                val thumb = (track * g.viewport / g.contentSize).coerceIn(ThumbMinHeight.toPx(), track)
                val top = (track - thumb) * (g.scrolled / g.scrollRange)
                val w = (if (dragging) ThumbWidthDragging else ThumbWidth).toPx()
                drawRoundRect(
                    color = if (dragging) held else idle,
                    topLeft = Offset(size.width - ThumbInset.toPx() - w, top),
                    size = Size(w, thumb),
                    cornerRadius = CornerRadius(w / 2),
                )
            },
    )
}
