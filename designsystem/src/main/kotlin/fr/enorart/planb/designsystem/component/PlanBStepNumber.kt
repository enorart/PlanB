package fr.enorart.planb.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import fr.enorart.planb.designsystem.theme.PlanBTheme

/** Diamètre de la pastille d'étape. */
private val StepSize = 32.dp

/** Pastille ronde d'une étape numérotée (« 1 », « 2 », « 3 » de la clé PRIM) : fond `tonal`, chiffre `onTonal`. */
@Composable
fun PlanBStepNumber(number: Int, modifier: Modifier = Modifier) {
    val c = PlanBTheme.colors
    Box(modifier.size(StepSize).background(c.tonal, CircleShape), contentAlignment = Alignment.Center) {
        Text("$number", color = c.onTonal, style = PlanBTheme.typography.bodyStrong)
    }
}

@Preview(name = "Clair")
@Composable
private fun StepPreviewLight() = PlanBPreviewSurface(false) { Row { PlanBStepNumber(1); PlanBStepNumber(2) } }

@Preview(name = "Sombre")
@Composable
private fun StepPreviewDark() = PlanBPreviewSurface(true) { Row { PlanBStepNumber(1); PlanBStepNumber(2) } }
