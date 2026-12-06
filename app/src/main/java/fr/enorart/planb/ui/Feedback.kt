package fr.enorart.planb.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.Card
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

/**
 * Vibrations de retour (Compose, sans permission ; le réglage « vibration au toucher » du téléphone est respecté).
 * [confirm] : action réussie (suivi lancé, enregistré, clé vérifiée) ; [reject] : échec (clé refusée, trajet
 * impossible) ; [tick] : bascule (Aller / Retour, onglets). Jamais pour ce qui se fait tout seul (rafraîchissements).
 */
class Haptics(private val feedback: HapticFeedback) {
    fun confirm() = feedback.performHapticFeedback(HapticFeedbackType.Confirm)
    fun reject() = feedback.performHapticFeedback(HapticFeedbackType.Reject)
    fun tick() = feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
}

@Composable
fun rememberHaptics(): Haptics {
    val feedback = LocalHapticFeedback.current
    return remember(feedback) { Haptics(feedback) }
}

/**
 * Carte cliquable Material 3 (état pressé, ondulation, rôle bouton pour TalkBack) ; sans [onClick], carte simple
 * (une carte désactivée prendrait les couleurs grisées de M3).
 */
@Composable
fun ClickableCard(
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    colors: CardColors = CardDefaults.cardColors(),
    shape: Shape = CardDefaults.shape,
    border: BorderStroke? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (onClick != null) Card(onClick = onClick, modifier = modifier, shape = shape, colors = colors, border = border, content = content)
    else Card(modifier = modifier, shape = shape, colors = colors, border = border, content = content)
}
