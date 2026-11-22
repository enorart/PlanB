package com.example.planb.onboarding

import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.planb.R
import com.example.planb.preferences.ApiKeyForm
import com.example.planb.preferences.ApiKeyState
import com.example.planb.preferences.ApiKeyViewModel

/** Premier lancement : bienvenue → clé PRIM → premier trajet (passable). */
enum class OnboardingStep(val number: Int) { WELCOME(1), KEY(2), FIRST_JOURNEY(3) }

const val ONBOARDING_STEPS = 3

/**
 * Cadre commun des étapes : « Étape n sur 3 » et barre de progression en haut (flèche de retour si [onBack]),
 * action principale en bas, à portée du pouce ([bottomBar]).
 */
@Composable
fun OnboardingScaffold(
    step: OnboardingStep,
    onBack: (() -> Unit)?,
    bottomBar: @Composable () -> Unit = {},
    /** Le contenu a sa propre barre d'action en bas : il descend jusqu'au bord de l'écran. */
    contentToBottom: Boolean = false,
    content: @Composable (Modifier) -> Unit,
) {
    Scaffold(
        Modifier.fillMaxSize(),
        topBar = {
            Column(Modifier.statusBarsPadding().padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 4.dp)) {
                Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (onBack != null) {
                        IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Retour") }
                    }
                    Text("Étape ${step.number} sur $ONBOARDING_STEPS", style = MaterialTheme.typography.labelLarge)
                }
                LinearProgressIndicator(progress = { step.number / ONBOARDING_STEPS.toFloat() }, modifier = Modifier.fillMaxWidth())
            }
        },
        bottomBar = bottomBar,
    ) { padding ->
        val used = if (contentToBottom) PaddingValues(top = padding.calculateTopPadding()) else padding
        content(Modifier.padding(used).consumeWindowInsets(used))
    }
}

/** Barre du bas d'une étape : son action, pleine largeur, au-dessus de la barre de navigation du système. */
@Composable
fun OnboardingBottomBar(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content,
    )
}

/** Étape 1 : une phrase et un exemple de ce que l'application affiche. */
@Composable
fun WelcomeStep(onStart: () -> Unit) {
    OnboardingScaffold(
        OnboardingStep.WELCOME,
        onBack = null,
        bottomBar = {
            OnboardingBottomBar {
                Button(onClick = onStart, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Commencer") }
            }
        },
    ) { modifier ->
        Column(
            modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text("Bienvenue dans Plan B", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(
                "Enregistres tes façons d'aller au travail. Chaque jour, Plan B regarde les options en temps réel " +
                    "et te dit laquelle prendre, et à quelle heure partir.",
                style = MaterialTheme.typography.bodyLarge,
            )
            ExampleCard()
        }
    }
}

/** Aperçu de la carte de l'accueil (données d'exemple, aucun appel). */
@Composable
private fun ExampleCard() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Par exemple :", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Partir à 08:12", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("via RER D", style = MaterialTheme.typography.titleMedium)
                Text("Arrivée 08:47 · 35 min", style = MaterialTheme.typography.bodyMedium)
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Box(Modifier.padding(16.dp)) {
                Text("Plan B : RER C + métro 14 · arrivée 08:52", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** Étape 2 : la clé PRIM, en trois gestes (ouvrir le site, générer, coller). */
@Composable
fun KeyStep(state: ApiKeyState, vm: ApiKeyViewModel, onBack: () -> Unit) {
    OnboardingScaffold(OnboardingStep.KEY, onBack = onBack) { modifier ->
        Column(
            modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text("Ta clé gratuite", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            ApiKeyForm(state, vm)
        }
    }
}
