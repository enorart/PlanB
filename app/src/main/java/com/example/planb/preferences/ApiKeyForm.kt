package com.example.planb.preferences

import androidx.compose.runtime.LaunchedEffect
import com.example.planb.ui.rememberHaptics
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.planb.R
import kotlinx.coroutines.launch

/** Site où l'on crée son compte et son jeton. */
const val PRIM_URL = "https://prim.iledefrance-mobilites.fr/fr"

private val OK_GREEN = Color(0xFF2E7D32)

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

    Column(modifier, verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Text(
            "Les horaires en temps réel viennent d'Île-de-France Mobilités. Pour les lire, il te faut une clé " +
                "personnelle, gratuite.",
            style = MaterialTheme.typography.bodyLarge,
        )

        KeyStep(1, "Crée ton compte sur le site PRIM", "En haut du site : « Connexion », puis « S'inscrire ». Confirme ton adresse e-mail si on te le demande.") {
            OutlinedButton(onClick = { uriHandler.openUri(PRIM_URL) }) {
                Icon(painterResource(R.drawable.ic_open_in_new), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text("Ouvrir le site PRIM")
            }
        }
        KeyStep(2, "Génère ta clé", "Une fois connecté : « Mes jetons d'authentification », puis « Générer un jeton ». Copie le jeton qui s'affiche (une longue suite de lettres et de chiffres).")
        KeyStep(3, "Reviens ici et colle-la", null) {
            Button(
                onClick = { scope.launch { vm.paste(clipboard.getClipEntry()?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()) } },
                enabled = !state.checking,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) {
                if (state.checking) {
                    CircularProgressIndicator(Modifier.size(ButtonDefaults.IconSize), color = LocalContentColor.current, strokeWidth = 2.dp)
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text("Vérification…")
                } else {
                    Icon(painterResource(R.drawable.ic_content_paste), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text("Coller ma clé")
                }
            }
        }

        state.message?.let {
            Text(
                it,
                color = if (state.isError) MaterialTheme.colorScheme.error else OK_GREEN,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }

        if (!typing) {
            TextButton(onClick = { typing = true }) { Text("Je préfère la taper") }
        } else {
            OutlinedTextField(
                value = state.input,
                onValueChange = vm::setInput,
                label = { Text("Ta clé") },
                singleLine = true,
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
            OutlinedButton(onClick = vm::submit, enabled = state.canSubmit) { Text("Valider ma clé") }
        }

        Text(
            "Ta clé reste sur ce téléphone, chiffrée. Elle n'est envoyée qu'à Île-de-France Mobilités.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Une étape numérotée : pastille, titre, explication courte, puis son bouton éventuel. */
@Composable
private fun KeyStep(number: Int, title: String, text: String?, action: (@Composable () -> Unit)? = null) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier.size(32.dp).background(MaterialTheme.colorScheme.primary, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("$number", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.titleMedium)
        }
        Column(Modifier.weight(1f).padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            text?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            action?.invoke()
        }
    }
}
