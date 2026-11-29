package com.example.planb.ui

import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp

/**
 * Libellé court sur une seule ligne, réduit seulement s'il ne tient pas (onglets de la barre du bas en grande police :
 * « Paramètres » plutôt que « Paramètre / s »). Taille et couleur du contexte (ex. `NavigationBarItem`) : à taille de
 * police normale, identique à `Text`.
 */
@Composable
fun FittedLabel(text: String, modifier: Modifier = Modifier) {
    val style = LocalTextStyle.current
    BasicText(
        text,
        modifier = modifier,
        style = style.copy(color = LocalContentColor.current),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp),
    )
}
