package fr.enorart.planb.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
