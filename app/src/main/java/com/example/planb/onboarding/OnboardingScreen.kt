package com.example.planb.onboarding

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import com.example.planb.R
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.planb.preferences.ApiKeyForm
import com.example.planb.preferences.ApiKeyState
import com.example.planb.preferences.ApiKeyViewModel

/**
 * Premier lancement (ou clé supprimée) : bienvenue, puis la clé PRIM. Affiché à la place de l'application tant
 * qu'aucune clé n'est enregistrée : sans clé, aucun appel ne peut fonctionner. Une fois la clé enregistrée,
 * l'accueil s'affiche (« Créer l'aller » s'il n'y a pas encore de trajet).
 */
@Composable
fun OnboardingScreen(state: ApiKeyState, vm: ApiKeyViewModel, modifier: Modifier = Modifier) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (page == 0) {
            Text("Bienvenue dans Plan B", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(
                "Pour ton trajet de tous les jours, tu enregistres tes différentes façons de le faire ",
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                "Plan B compare ces options avec les prochains passages en temps réel et te dit laquelle prendre, " +
                    "et à quelle heure partir.",
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                "Pour commencer, il te faut une clé gratuite d'Île-de-France Mobilités",
                style = MaterialTheme.typography.bodyLarge,
            )
            Button(onClick = { page = 1 }) { Text("Commencer") }
        } else {
            Text("Ta clé API PRIM", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            ApiKeyForm(state, vm)
            TextButton(onClick = { page = 0 }) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text("Retour")
            }
        }
    }
}
