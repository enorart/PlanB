package com.example.planb.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import com.example.core.model.RouteOption
import com.example.core.model.Segment
import com.example.planb.ui.count
import com.example.planb.ui.pretty
import java.time.Duration

// Résumé d'une option (propositions et « Mes trajets ») : où l'on monte, où l'on change, où l'on descend.
// Deux options aux mêmes lignes (H + H) se distinguent ainsi par leur gare de correspondance.

/**
 * Gares de l'option : montée, chaque correspondance, descente.
 * « Taverny → Gare du Nord → Châtelet - Les Halles → Saint-Denis - Pleyel ».
 * Une correspondance est nommée par la gare où l'on descend.
 */
internal fun RouteOption.stationChain(): String {
    val rides = segments.filterIsInstance<Segment.Ride>()
    if (rides.isEmpty()) return ""
    return (listOf(rides.first().boardLabel) + rides.map { it.alightLabel }).joinToString(" → ")
}

/** Nombre de changements : un de moins que de trajets en transport. */
internal val RouteOption.changeCount: Int
    get() = (segments.count { it is Segment.Ride } - 1).coerceAtLeast(0)

/** « marche 18 min · 1 correspondance » (« direct » sans changement). */
internal fun RouteOption.summary(): String {
    val walk = segments.filterIsInstance<Segment.Walk>().fold(Duration.ZERO) { a, w -> a + w.duration }
    val changes = when (changeCount) {
        0 -> "direct"
        1 -> "1 correspondance"
        else -> "$changeCount correspondances"
    }
    return listOfNotNull(if (walk.isZero) null else "marche ${walk.pretty()}", changes).joinToString(" · ")
}

/** « 5 gares à interroger » : coût en appels stop-monitoring à chaque rafraîchissement. */
internal fun RouteOption.stopCountText(): String {
    return "${count(stopRefs.size, "gare")} à interroger"
}

/** Détail d'une option : gares, puis marche et correspondances, puis le coût en appels (autre couleur : API). */
@Composable
internal fun OptionDetails(option: RouteOption) {
    val chain = option.stationChain()
    if (chain.isNotEmpty()) Text(chain, style = MaterialTheme.typography.bodyMedium)
    val apiColor = MaterialTheme.colorScheme.tertiary
    Text(
        buildAnnotatedString {
            append(option.summary())
            append(" · ")
            withStyle(SpanStyle(color = apiColor)) { append(option.stopCountText()) }
        },
        style = MaterialTheme.typography.bodySmall,
    )
}
