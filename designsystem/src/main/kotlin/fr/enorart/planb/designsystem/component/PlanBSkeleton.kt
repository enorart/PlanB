package fr.enorart.planb.designsystem.component

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fr.enorart.planb.designsystem.theme.PlanBTheme

/*
 * Squelettes de chargement : blocs de la forme du contenu attendu, qui « respirent » doucement.
 * Si l'utilisateur a désactivé les animations du téléphone, ils restent fixes.
 * Chaque squelette est annoncé une seule fois par TalkBack (« Chargement »), pas bloc par bloc.
 * Les dimensions des blocs imitent le contenu (lignes de texte, heure, bouton) : ce sont des constantes du composant.
 */

/** Opacité du bloc par rapport à la couleur du contenu autour (`onSurface` sur une carte, `onHero` sur le héros). */
private const val BoneAlpha = 0.12f

/** Respiration : de l'opacité pleine à [PulseLow], aller-retour en [PulseMillis]. */
private const val PulseLow = 0.45f
private const val PulseMillis = 800

private val BoneShape = RoundedCornerShape(6.dp)
private val TextLine = 14.dp

/** Opacité partagée par tous les blocs d'un même squelette (ils respirent ensemble). */
private val LocalPulse = compositionLocalOf<State<Float>?> { null }

/** Conteneur d'un squelette : anime les blocs qu'il contient et les annonce comme un seul élément « [label] ». */
@Composable
fun PlanBSkeleton(label: String = "Chargement", modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val transition = rememberInfiniteTransition(label = "skeleton")
    val pulse = transition.animateFloat(
        initialValue = 1f,
        targetValue = PulseLow,
        animationSpec = infiniteRepeatable(tween(PulseMillis, easing = LinearEasing), RepeatMode.Reverse),
        label = "pulse",
    )
    Box(modifier.semantics(mergeDescendants = true) { contentDescription = label }) {
        CompositionLocalProvider(LocalPulse provides pulse) { content() }
    }
}

/**
 * Un bloc : une ligne de texte, un champ, un bouton… Sans [width], toute la largeur.
 * Couleur par défaut : celle du contenu autour, très atténuée (visible sur `surface` comme sur `hero`).
 */
@Composable
fun PlanBBone(
    width: Dp? = null,
    height: Dp = TextLine,
    modifier: Modifier = Modifier,
    shape: Shape = BoneShape,
    color: Color = LocalContentColor.current.copy(alpha = BoneAlpha),
) {
    // Hors d'un [PlanBSkeleton] : bloc fixe.
    val pulse = LocalPulse.current?.value ?: 1f
    Box(
        modifier
            .then(if (width != null) Modifier.width(width) else Modifier.fillMaxWidth())
            .height(height)
            .alpha(pulse)
            .background(color, shape),
    )
}

/**
 * Squelette d'une carte d'option (accueil, « Mes trajets ») : la vraie carte ([HeroCard] ou [PlanBCard]),
 * avec des blocs à la place du titre, de l'heure et du détail.
 */
@Composable
fun PlanBCardBones(hero: Boolean = false) {
    val space = PlanBTheme.spacing
    if (hero) {
        HeroCard {
            CompositionLocalProvider(LocalContentColor provides PlanBTheme.colors.onHero) {
                PlanBBone(width = 200.dp, height = 32.dp)                    // « Partir à 17:52 »
                PlanBBone(width = 140.dp, height = 18.dp)                    // via
                PlanBBone(width = 220.dp)                                    // arrivée
                PlanBBone(width = 160.dp, height = space.touchTarget, shape = PlanBTheme.shapes.pill) // « Suivre ce trajet »
            }
        }
    } else {
        PlanBCard {
            Column(Modifier.padding(space.ml), verticalArrangement = Arrangement.spacedBy(space.m)) {
                PlanBBone(width = 90.dp, height = 18.dp)                     // titre
                Row(horizontalArrangement = Arrangement.spacedBy(space.ml)) {
                    PlanBBone(width = 64.dp, height = 26.dp)                 // heure
                    PlanBBone(width = 150.dp, height = 18.dp, modifier = Modifier.padding(top = space.xs))
                }
            }
        }
    }
}

/** Squelette d'une liste de puces (lignes de transport). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlanBChipBones(count: Int = 12) {
    val space = PlanBTheme.spacing
    FlowRow(horizontalArrangement = Arrangement.spacedBy(space.s), verticalArrangement = Arrangement.spacedBy(space.s)) {
        // Largeurs variées, comme des libellés de lignes (« H », « RER D », « M14 »…).
        val widths = listOf(48, 64, 56, 72, 48, 60)
        repeat(count) { i -> PlanBBone(width = widths[i % widths.size].dp, height = 32.dp, shape = PlanBTheme.shapes.pill) }
    }
}

/**
 * Squelette d'une liste de lieux (recherche de départ ou d'arrivée) : pour chaque ligne, une icône, le nom et le
 * sous-titre, avec le cadre et les marges de [PlanBChoiceList] et [PlanBPlaceRow].
 */
@Composable
fun PlanBPlaceBones(count: Int = 3) {
    val space = PlanBTheme.spacing
    val c = PlanBTheme.colors
    val shape = PlanBTheme.shapes.segment
    Column(
        Modifier
            .fillMaxWidth()
            .border(1.dp, c.outlineSoft, shape)
            .padding(vertical = space.xs),
    ) {
        val widths = listOf(200, 150, 180)
        repeat(count) { i ->
            Row(
                Modifier.padding(horizontal = space.ml, vertical = space.xs),
                horizontalArrangement = Arrangement.spacedBy(space.m),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlanBBone(width = 20.dp, height = 20.dp, shape = PlanBTheme.shapes.pill)   // icône
                Column(verticalArrangement = Arrangement.spacedBy(space.xxs)) {
                    PlanBBone(width = widths[i % widths.size].dp, height = 16.dp)        // nom
                    PlanBBone(width = 130.dp, height = 11.dp)                            // sous-titre
                }
            }
        }
    }
}

/** Squelette d'une liste de lignes de texte (gares d'une ligne, résultats). */
@Composable
fun PlanBListBones(count: Int = 5) {
    val space = PlanBTheme.spacing
    Column(Modifier.padding(vertical = space.xxs), verticalArrangement = Arrangement.spacedBy(space.l)) {
        val widths = listOf(180, 140, 210, 160, 120)
        repeat(count) { i -> PlanBBone(width = widths[i % widths.size].dp, height = 16.dp, modifier = Modifier.padding(horizontal = space.screen)) }
    }
}

@Preview(name = "Clair")
@Composable
private fun SkeletonPreviewLight() = SkeletonPreview(false)

@Preview(name = "Sombre")
@Composable
private fun SkeletonPreviewDark() = SkeletonPreview(true)

@Composable
private fun SkeletonPreview(dark: Boolean) = PlanBPreviewSurface(dark) {
    PlanBSkeleton {
        Column(verticalArrangement = Arrangement.spacedBy(PlanBTheme.spacing.ml)) {
            PlanBCardBones(hero = true)
            PlanBCardBones()
            PlanBChipBones(count = 6)
            PlanBListBones(count = 3)
            PlanBPlaceBones()
        }
    }
}
