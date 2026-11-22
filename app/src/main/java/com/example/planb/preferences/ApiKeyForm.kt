package com.example.planb.preferences

import androidx.compose.material3.IconButton
import com.example.planb.R
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

/** Site où l'on crée son compte et son jeton. */
const val PRIM_URL = "https://prim.iledefrance-mobilites.fr/fr"

private val OK_GREEN = Color(0xFF2E7D32)

/**
 * Obtenir sa clé PRIM puis la coller : étapes, lien vers le site, champ masqué, vérification (1 appel).
 * Partagé par l'onboarding et les Paramètres.
 */
@Composable
fun ApiKeyForm(state: ApiKeyState, vm: ApiKeyViewModel, modifier: Modifier = Modifier) {
    val uriHandler = LocalUriHandler.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "Plan B utilise les données temps réel d'Île-de-France Mobilités (PRIM). L'accès est gratuit, " +
                "avec une clé personnelle :",
            style = MaterialTheme.typography.bodyMedium,
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(
                "1. Ouvre le site PRIM (bouton ci-dessous).",
                "2. « Connexion », puis « S'inscrire » pour créer ton compte.",
                "3. Une fois connecté : « Mes jetons d'authentification », puis « Générer un jeton ».",
                "4. Copie le jeton et colle-le ici.",
            ).forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
        OutlinedButton(onClick = { uriHandler.openUri(PRIM_URL) }) { Text("Ouvrir le site PRIM") }

        OutlinedTextField(
            value = state.input,
            onValueChange = vm::setInput,
            label = { Text("Clé API (jeton PRIM)") },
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
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = vm::submit, enabled = state.canSubmit) { Text("Vérifier et enregistrer (1 appel)") }
            if (state.checking) CircularProgressIndicator(Modifier.size(24.dp))
        }
        state.message?.let {
            Text(it, color = if (state.isError) MaterialTheme.colorScheme.error else OK_GREEN, style = MaterialTheme.typography.bodyMedium)
        }
        Text(
            "Ta clé reste sur ce téléphone, chiffrée, et n'est jamais sauvegardée en ligne. " +
                "Elle n'est envoyée qu'au serveur PRIM, à chaque appel.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
