package fr.enorart.planb.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import fr.enorart.planb.designsystem.theme.PlanBTheme
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * Squelettes de chargement : blocs gris de la forme du contenu attendu, qui « respirent »
 * doucement. Sans dépendance. Si l'utilisateur a désactivé les animations du téléphone, ils restent fixes.
 * Chaque squelette est annoncé « Chargement » par TalkBack (une seule fois, pas bloc par bloc).
 */

/** Opacité partagée par tous les blocs d'un même squelette (ils respirent ensemble). */
private val LocalPulse = compositionLocalOf<State<Float>?> { null }

/**
 * Conteneur d'un squelette : anime les blocs qu'il contient et les annonce comme un seul élément « [label] ».
 */
@Composable
fun Skeleton(label: String = "Chargement", modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val transition = rememberInfiniteTransition(label = "skeleton")
    val pulse = transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.45f,
        animationSpec = infiniteRepeatable(tween(800, easing = LinearEasing), RepeatMode.Reverse),
        label = "pulse",
    )
    Box(modifier.semantics(mergeDescendants = true) { contentDescription = label }) {
        CompositionLocalProvider(LocalPulse provides pulse) { content() }
    }
}

/** Un bloc gris : une ligne de texte, un bouton, une puce… */
@Composable
fun Bone(width: Dp? = null, height: Dp = 14.dp, modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(6.dp), color: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)) {
    // Hors d'un [Skeleton] : bloc fixe.
    val pulse = LocalPulse.current?.value ?: 1f
    Box(
        modifier
            .then(if (width != null) Modifier.width(width) else Modifier.fillMaxWidth())
            .height(height)
            .alpha(pulse)
            .background(color, shape),
    )
}

/** Squelette d'une carte d'option (accueil, « Mes trajets ») : titre, grande ligne, ligne secondaire. */
@Composable
fun CardBones(hero: Boolean = false) {
    // Même fond et même forme que la carte qu'il annonce (héros ou option, docs/design-system.md).
    val colors = CardDefaults.cardColors(containerColor = if (hero) PlanBTheme.colors.hero else PlanBTheme.colors.surface)
    val shape = if (hero) PlanBTheme.shapes.hero else PlanBTheme.shapes.card
    Card(Modifier.fillMaxWidth(), shape = shape, colors = colors) {
        Column(Modifier.padding(if (hero) 16.dp else 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (hero) {
                Bone(width = 200.dp, height = 32.dp)
                Bone(width = 140.dp, height = 18.dp)
                Bone(width = 220.dp)
                Bone(width = 160.dp, height = 40.dp, shape = RoundedCornerShape(20.dp))
            } else {
                Bone(width = 90.dp, height = 18.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Bone(width = 64.dp, height = 26.dp)
                    Bone(width = 150.dp, height = 18.dp, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
    }
}

/** Squelette d'une liste de puces (lignes de transport). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipBones(count: Int = 12) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Largeurs variées, comme des libellés de lignes (« H », « RER D », « M14 »…).
        val widths = listOf(48, 64, 56, 72, 48, 60)
        repeat(count) { i -> Bone(width = widths[i % widths.size].dp, height = 32.dp, shape = RoundedCornerShape(8.dp)) }
    }
}

/** Squelette d'une liste de lignes de texte (gares d'une ligne, résultats). */
@Composable
fun ListBones(count: Int = 5) {
    Column(Modifier.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        val widths = listOf(180, 140, 210, 160, 120)
        repeat(count) { i -> Bone(width = widths[i % widths.size].dp, height = 16.dp, modifier = Modifier.padding(horizontal = 16.dp)) }
    }
}
