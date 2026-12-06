package fr.enorart.planb.preferences

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import fr.enorart.planb.R
import fr.enorart.planb.designsystem.component.PlanBButton
import fr.enorart.planb.designsystem.component.PlanBOutlinedButton
import fr.enorart.planb.designsystem.component.PlanBStepNumber
import fr.enorart.planb.designsystem.component.PlanBTextButton
import fr.enorart.planb.designsystem.component.PlanBTextField
import fr.enorart.planb.designsystem.theme.PlanBTheme
import fr.enorart.planb.ui.rememberHaptics
import kotlinx.coroutines.launch

/** Site où l'on crée son compte et son jeton. */
const val PRIM_URL = "https://prim.iledefrance-mobilites.fr/fr"

/**
 * Obtenir sa clé PRIM puis la coller, en trois étapes numérotées, pour quelqu'un qui n'y connaît rien : ouvrir le
 * site, générer le jeton, « Coller ma clé » (presse-papiers lu et clé vérifiée d'un seul appui, 1 appel). La saisie
 * à la main reste possible, repliée. Partagé par l'onboarding et les Paramètres.
 */
@Composable
fun ApiKeyForm(state: ApiKeyState, vm: ApiKeyViewModel, modifier: Modifier = Modifier) {
    val uriHandler = LocalUriHandler.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var typing by rememberSaveable { mutableStateOf(false) }
    val haptics = rememberHaptics()
    LaunchedEffect(state.saved, state.message) {
        when {
            state.saved -> haptics.confirm()
            state.isError && state.message != null -> haptics.reject()
        }
    }

    val c = PlanBTheme.colors
    val t = PlanBTheme.typography
    Column(modifier, verticalArrangement = Arrangement.spacedBy(PlanBTheme.spacing.xl)) {
        Text(
            "Les horaires en temps réel viennent d'Île-de-France Mobilités. Pour les lire, il te faut une clé " +
                "personnelle, gratuite.",
            style = t.body,
        )

        KeyStep(1, "Crée ton compte sur le site PRIM", "En haut du site : « Connexion », puis « S'inscrire ». Confirme ton adresse e-mail si on te le demande.") {
            PlanBOutlinedButton("Ouvrir le site PRIM", onClick = { uriHandler.openUri(PRIM_URL) }, icon = painterResource(R.drawable.ic_open_in_new))
        }
        KeyStep(2, "Génère ta clé", "Une fois connecté : « Mes jetons d'authentification », puis « Générer un jeton ». Copie le jeton qui s'affiche (une longue suite de lettres et de chiffres).")
        KeyStep(3, "Reviens ici et colle-la", null) {
            PlanBButton(
                if (state.checking) "Vérification…" else "Coller ma clé",
                onClick = { scope.launch { vm.paste(clipboard.getClipEntry()?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()) } },
                busy = state.checking,
                icon = painterResource(R.drawable.ic_content_paste),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        state.message?.let {
            Text(it, color = if (state.isError) c.danger else c.onTime, style = t.bodyStrong)
        }

        if (!typing) {
            PlanBTextButton("Je préfère la taper", onClick = { typing = true })
        } else {
            PlanBTextField(
                value = state.input,
                onValueChange = vm::setInput,
                label = "Ta clé",
                enabled = !state.checking,
                visualTransformation = if (state.visible) VisualTransformation.None else PasswordVisualTransformation(),
                // Type mot de passe, sans correction : le clavier ne mémorise pas la clé.
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { vm.submit() }),
                trailingIcon = {
                    IconButton(onClick = vm::toggleVisible) {
                        Icon(
                            painterResource(if (state.visible) R.drawable.ic_visibility_off else R.drawable.ic_visibility),
                            contentDescription = if (state.visible) "Masquer la clé" else "Afficher la clé",
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            PlanBOutlinedButton("Valider ma clé", onClick = vm::submit, enabled = state.canSubmit)
        }

        Text(
            "Ta clé reste sur ce téléphone, chiffrée. Elle n'est envoyée qu'à Île-de-France Mobilités.",
            style = t.detail,
            color = c.onSurfaceMuted,
        )
    }
}

/** Une étape numérotée : pastille, titre, explication courte, puis son bouton éventuel. */
@Composable
private fun KeyStep(number: Int, title: String, text: String?, action: (@Composable () -> Unit)? = null) {
    val space = PlanBTheme.spacing
    Row(horizontalArrangement = Arrangement.spacedBy(space.ml)) {
        PlanBStepNumber(number)
        Column(Modifier.weight(1f).padding(top = space.xxs), verticalArrangement = Arrangement.spacedBy(space.xs)) {
            Text(title, style = PlanBTheme.typography.bodyStrong)
            text?.let { Text(it, style = PlanBTheme.typography.body, color = PlanBTheme.colors.onSurfaceMuted) }
            action?.invoke()
        }
    }
}
