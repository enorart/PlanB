package fr.enorart.planb.preferences

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import fr.enorart.planb.R
import fr.enorart.planb.designsystem.R as DesignR
import fr.enorart.planb.designsystem.component.PlanBBottomSheet
import fr.enorart.planb.designsystem.component.PlanBCard
import fr.enorart.planb.designsystem.component.PlanBMark
import fr.enorart.planb.designsystem.component.PlanBOutlinedButton
import fr.enorart.planb.designsystem.theme.PlanBTheme

/**
 * Adresse publique de la politique de confidentialité. Null tant qu'elle n'est pas hébergée : le tiroir n'affiche
 * alors que le résumé, sans bouton.
 */
private val PRIVACY_POLICY_URL: String? = null

/** Carte « À propos » en bas des Paramètres : version de l'app ; un appui ouvre [AboutSheet]. */
@Composable
fun AboutCard(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = PlanBTheme.colors
    val t = PlanBTheme.typography
    val space = PlanBTheme.spacing
    val version = rememberVersionName()
    PlanBCard(modifier, onClick = onClick) {
        Row(Modifier.padding(space.ml), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(space.xxxs)) {
                Text("À propos", style = t.screenTitle)
                version?.let { Text("Version $it", style = t.detail, color = c.onSurfaceMuted) }
            }
            Icon(painterResource(DesignR.drawable.ic_chevron_right), contentDescription = null, tint = c.onSurfaceMuted)
        }
    }
}

/**
 * « À propos » : version, avertissement « application non officielle », sources des données et confidentialité.
 * Aucun appel réseau.
 */
@Composable
fun AboutSheet(onDismiss: () -> Unit) {
    val c = PlanBTheme.colors
    val t = PlanBTheme.typography
    val space = PlanBTheme.spacing
    val uriHandler = LocalUriHandler.current
    val version = rememberVersionName()
    PlanBBottomSheet(onDismiss = onDismiss, title = "À propos", spacing = space.s) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(space.ml)) {
            PlanBMark(height = space.touchTarget)
            Column(verticalArrangement = Arrangement.spacedBy(space.xxxs)) {
                Text("Plan B", style = t.bodyStrong)
                version?.let { Text("Version $it", style = t.detail, color = c.onSurfaceMuted) }
            }
        }
        Text(
            "Plan B compare tes options de trajet en temps réel et te dit quand partir.",
            style = t.body,
        )

        AboutSection("Application non officielle")
        Text(
            "Plan B est une application indépendante, sans lien avec Île-de-France Mobilités, la SNCF ou la RATP.",
            style = t.body,
        )

        AboutSection("Sources des données")
        Text(
            "Données : Île-de-France Mobilités, via la plateforme PRIM : prochains passages, calcul d'itinéraires " +
                "et info trafic (Navitia), logos des lignes (Signalétique). Elles restent la propriété de leurs " +
                "producteurs.",
            style = t.body,
        )
        Text(
            "Les horaires peuvent différer de la réalité : en cas de doute, fie-toi aux annonces en gare.",
            style = t.detail,
            color = c.onSurfaceMuted,
        )
        PlanBOutlinedButton(
            "Ouvrir le site PRIM",
            onClick = { uriHandler.openUri(PRIM_URL) },
            icon = painterResource(R.drawable.ic_open_in_new),
        )

        AboutSection("Confidentialité")
        Text(
            "Ta clé reste chiffrée sur ce téléphone. Tes trajets aussi, et dans la sauvegarde Google du téléphone si " +
                "elle est activée. Plan B n'envoie rien au développeur : ni statistiques, ni publicité. Les seuls " +
                "échanges se font avec PRIM, avec ta clé.",
            style = t.body,
        )
        PRIVACY_POLICY_URL?.let { url ->
            PlanBOutlinedButton(
                "Politique de confidentialité",
                onClick = { uriHandler.openUri(url) },
                icon = painterResource(R.drawable.ic_open_in_new),
            )
        }
    }
}

/** Titre d'une partie du tiroir, lu comme titre par TalkBack. */
@Composable
private fun AboutSection(text: String) {
    Text(
        text,
        style = PlanBTheme.typography.bodyStrong,
        modifier = Modifier
            .padding(top = PlanBTheme.spacing.s)
            .semantics { heading() },
    )
}

/** `versionName` de l'app installée (null s'il est illisible). */
@Composable
private fun rememberVersionName(): String? {
    val context = LocalContext.current
    return remember(context) { versionName(context) }
}

private fun versionName(context: Context): String? =
    runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()
