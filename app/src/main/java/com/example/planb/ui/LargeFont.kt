package com.example.planb.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalDensity

/** Au-delà de cette taille de police (réglage d'accessibilité du téléphone), certaines rangées s'empilent. */
private const val LARGE_FONT_SCALE = 1.3f

/**
 * Police agrandie dans les réglages d'accessibilité (au-delà de 130 %) : les rangées « champ + bouton » ou à plusieurs
 * colonnes passent l'une sous l'autre. À taille normale, rien ne change.
 */
@Composable
@ReadOnlyComposable
fun isLargeFont(): Boolean = LocalDensity.current.fontScale > LARGE_FONT_SCALE
