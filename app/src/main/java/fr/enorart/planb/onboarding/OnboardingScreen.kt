package fr.enorart.planb.onboarding

import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import fr.enorart.planb.R
import fr.enorart.planb.designsystem.component.HeroCard
import fr.enorart.planb.designsystem.component.LinePill
import fr.enorart.planb.designsystem.component.LineStyle
import fr.enorart.planb.designsystem.component.PlanBBottomBar
import fr.enorart.planb.designsystem.component.PlanBButton
import fr.enorart.planb.designsystem.component.PlanBCard
import fr.enorart.planb.designsystem.component.PlanBFallback
import fr.enorart.planb.designsystem.component.PlanBSectionLabel
import fr.enorart.planb.designsystem.theme.PlanBTheme
import fr.enorart.planb.preferences.ApiKeyForm
import fr.enorart.planb.preferences.ApiKeyState
import fr.enorart.planb.preferences.ApiKeyViewModel

/** Premier lancement : bienvenue → clé PRIM → premier trajet (passable). */
enum class OnboardingStep(val number: Int) { WELCOME(1), KEY(2), FIRST_JOURNEY(3) }

const val ONBOARDING_STEPS = 3

/**
 * Cadre commun des étapes : « Étape n sur 3 » et barre de progression en haut (flèche de retour si [onBack]),
 * action principale en bas, à portée du pouce ([bottomBar]). Fond `background`, comme les autres écrans.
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
    val c = PlanBTheme.colors
    val space = PlanBTheme.spacing
    Scaffold(
        Modifier.fillMaxSize(),
        containerColor = c.background,
        contentColor = c.onSurface,
        topBar = {
            Column(
                Modifier.statusBarsPadding().padding(horizontal = space.screen).padding(top = space.s, bottom = space.xxs),
                verticalArrangement = Arrangement.spacedBy(space.xxs),
            ) {
                Row(Modifier.heightIn(min = space.touchTarget), verticalAlignment = Alignment.CenterVertically) {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Retour", tint = c.onSurface)
                        }
                    }
                    Text("Étape ${step.number} sur $ONBOARDING_STEPS", style = PlanBTheme.typography.bodyStrong, color = c.onSurfaceMuted)
                }
                LinearProgressIndicator(
                    progress = { step.number / ONBOARDING_STEPS.toFloat() },
                    modifier = Modifier.fillMaxWidth(),
                    color = c.onTonal,
                    trackColor = c.surfaceMuted,
                    strokeCap = StrokeCap.Round,
                    gapSize = space.xxs,
                    drawStopIndicator = {},
                )
            }
        },
        bottomBar = bottomBar,
    ) { padding ->
        val used = if (contentToBottom) PaddingValues(top = padding.calculateTopPadding()) else padding
        content(Modifier.padding(used).consumeWindowInsets(used))
    }
}

/** Titre d'une étape (`screenTitle`), annoncé comme titre par TalkBack. */
@Composable
fun OnboardingTitle(text: String) {
    Text(text, style = PlanBTheme.typography.screenTitle, color = PlanBTheme.colors.onSurface, modifier = Modifier.semantics { heading() })
}

/** Étape 1 : une phrase et un exemple de ce que l'application affiche. */
@Composable
fun WelcomeStep(onStart: () -> Unit) {
    val space = PlanBTheme.spacing
    OnboardingScaffold(
        OnboardingStep.WELCOME,
        onBack = null,
        bottomBar = {
            PlanBBottomBar { PlanBButton("Commencer", onClick = onStart, modifier = Modifier.weight(1f)) }
        },
    ) { modifier ->
        Column(
            modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = space.screen, vertical = space.xl),
            verticalArrangement = Arrangement.spacedBy(space.l),
        ) {
            OnboardingTitle("Bienvenue dans Plan B")
            Text(
                "Enregistres tes façons d'aller au travail. Chaque jour, Plan B regarde les options en temps réel " +
                    "et te dit laquelle prendre, et à quelle heure partir.",
                style = PlanBTheme.typography.body,
                color = PlanBTheme.colors.onSurface,
            )
            ExampleCard()
        }
    }
}

/** Aperçu de la carte de l'accueil, aux couleurs de l'accueil (données d'exemple, aucun appel). */
@Composable
private fun ExampleCard() {
    val c = PlanBTheme.colors
    val t = PlanBTheme.typography
    val space = PlanBTheme.spacing
    Column(verticalArrangement = Arrangement.spacedBy(space.s)) {
        PlanBSectionLabel("Par exemple")
        HeroCard {
            Text("Partir à 08:12", style = t.heroTime, color = c.onHero)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(space.xs)) {
                Text("via", style = t.bodyStrong, color = c.onHero)
                // Couleurs de repli des maquettes (exemple, pas une vraie ligne).
                LinePill("D", LineStyle.Known.getValue("D"), Modifier.semantics { contentDescription = "Ligne RER D" })
            }
            Text("Arrivée 08:47 · 35 min", style = t.body, color = c.onHeroMuted)
        }
        PlanBCard {
            PlanBFallback("RER C + métro 14 · arrivée 08:52", Modifier.padding(space.ml))
        }
    }
}

/** Étape 2 : la clé PRIM, en trois gestes (ouvrir le site, générer, coller). */
@Composable
fun KeyStep(state: ApiKeyState, vm: ApiKeyViewModel, onBack: () -> Unit) {
    val space = PlanBTheme.spacing
    OnboardingScaffold(OnboardingStep.KEY, onBack = onBack) { modifier ->
        Column(
            modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = space.screen, vertical = space.xl),
            verticalArrangement = Arrangement.spacedBy(space.l),
        ) {
            OnboardingTitle("Ta clé gratuite")
            ApiKeyForm(state, vm)
        }
    }
}
