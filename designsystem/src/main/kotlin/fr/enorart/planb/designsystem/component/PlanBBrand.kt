package fr.enorart.planb.designsystem.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fr.enorart.planb.designsystem.R
import fr.enorart.planb.designsystem.theme.PlanBTheme

/**
 * Logotype « Plan B » (en-tête de l'écran d'accueil uniquement).
 * L'encre suit le mode clair / sombre de PlanBTheme via @color/planb_logo_ink (même si le téléphone est dans l'autre).
 */
@Composable
fun PlanBLogotype(modifier: Modifier = Modifier, height: Dp = 32.dp) {
    Image(
        painter = painterResource(R.drawable.planb_logotype),
        contentDescription = "Plan B",
        modifier = modifier.height(height),
    )
}

/** Le B seul, sans fond (écran « À propos », états vides…). */
@Composable
fun PlanBMark(modifier: Modifier = Modifier, height: Dp = 24.dp) {
    Image(
        painter = painterResource(R.drawable.planb_mark),
        contentDescription = null,
        modifier = modifier.height(height),
    )
}

/**
 * Badge « Plan B » devant l'horaire de secours d'un segment.
 * Texte simple (pas le logotype) : discret dans les écrans de suivi et les widgets.
 */
@Composable
fun PlanBBadge(modifier: Modifier = Modifier) {
    Text(
        text = "Plan B",
        style = PlanBTheme.typography.badge,
        color = PlanBTheme.colors.onPlanBBadge,
        modifier = modifier
            .background(PlanBTheme.colors.planBBadge, PlanBTheme.shapes.pill)
            .padding(horizontal = 7.dp, vertical = 3.dp),
    )
}

/** Ligne complète : badge + horaire de secours, ex. « Plan B · Suivant à 22:45 (+6 min) ». */
@Composable
fun PlanBFallback(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.semantics(mergeDescendants = true) { contentDescription = "Plan B : $text" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        PlanBBadge()
        Text(text, style = PlanBTheme.typography.detail, color = PlanBTheme.colors.onSurface)
    }
}

@Preview(name = "Clair")
@Composable
private fun BrandPreviewLight() = BrandPreview(dark = false)

@Preview(name = "Sombre")
@Composable
private fun BrandPreviewDark() = BrandPreview(dark = true)

@Composable
private fun BrandPreview(dark: Boolean) = PlanBTheme(darkTheme = dark) {
    Column(
        Modifier.background(PlanBTheme.colors.background).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PlanBLogotype()
        PlanBFallback("Suivant à 22:45 (+6 min)")
        PlanBMark()
    }
}
