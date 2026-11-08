package com.example.planb

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.planb.debug.DebugScreen
import com.example.core.config.JourneyRole
import com.example.planb.debug.DebugViewModel
import com.example.planb.settings.JourneyListScreen
import com.example.planb.settings.NewJourneyScreen
import com.example.planb.settings.NewJourneyViewModel
import com.example.planb.settings.OptionEditorScreen
import com.example.planb.settings.OptionEditorViewModel
import com.example.planb.settings.SettingsViewModel
import com.example.planb.settings.addOptionsRequest
import com.example.planb.settings.createRequest
import com.example.planb.ui.theme.PlanBTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as PlanBApplication).container
        setContent {
            PlanBTheme { PlanBApp(container) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlanBApp(container: AppContainer) {
    val navigator: AppNavigator = viewModel()
    val stack by navigator.stack.collectAsState()
    val screen = stack.last()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    BackHandler(enabled = stack.size > 1 || drawerState.isOpen) {
        if (drawerState.isOpen) scope.launch { drawerState.close() } else navigator.back()
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = screen.isRoot,
        drawerContent = {
            ModalDrawerSheet {
                Text("Plan B", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(16.dp))
                NavigationDrawerItem(
                    label = { Text("Prochains départs") },
                    selected = screen == Screen.Home,
                    onClick = { navigator.openRoot(Screen.Home); scope.launch { drawerState.close() } },
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
                NavigationDrawerItem(
                    label = { Text("Mes trajets") },
                    selected = screen != Screen.Home,
                    onClick = { navigator.openRoot(Screen.Journeys); scope.launch { drawerState.close() } },
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        },
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                TopAppBar(
                    title = { Text(screen.title()) },
                    navigationIcon = {
                        // ☰ sur les écrans du menu, ← sur les sous-écrans (caractères : pas de bibliothèque d'icônes).
                        if (screen.isRoot) {
                            TextButton(onClick = { scope.launch { drawerState.open() } }) { Text("☰", fontSize = 24.sp) }
                        } else {
                            TextButton(onClick = { navigator.back() }) { Text("←", fontSize = 24.sp) }
                        }
                    },
                )
            },
        ) { innerPadding ->
            val modifier = Modifier.padding(innerPadding)
            when (screen) {
                Screen.Home -> HomeRoute(container, navigator, modifier)
                Screen.Journeys -> JourneysRoute(container, navigator, modifier)
                is Screen.NewJourney -> NewJourneyRoute(container, navigator, screen, modifier)
                is Screen.EditOption -> EditOptionRoute(container, navigator, screen, modifier)
            }
        }
    }
}

private fun Screen.title(): String = when (this) {
    Screen.Home -> "Plan B"
    Screen.Journeys -> "Mes trajets"
    is Screen.NewJourney -> when {
        request.addToExisting -> "Ajouter une option (${request.role.label})"
        request.role == JourneyRole.OUTBOUND -> "Créer l'aller"
        else -> "Créer le retour"
    }
    is Screen.EditOption -> if (optionId == null) "Nouvelle option" else "Modifier l'option"
}

@Composable
private fun HomeRoute(container: AppContainer, navigator: AppNavigator, modifier: Modifier) {
    val vm: DebugViewModel = viewModel(factory = viewModelFactory { initializer { DebugViewModel(container) } })
    val state by vm.state.collectAsState()
    DebugScreen(
        state,
        onRefresh = vm::refresh,
        onSelectJourney = vm::selectJourney,
        onConfigure = { navigator.navigate(Screen.NewJourney(createRequest(JourneyRole.OUTBOUND, state.journeys))) },
        modifier = modifier,
    )
}

@Composable
private fun settingsViewModel(container: AppContainer): SettingsViewModel =
    viewModel(factory = viewModelFactory { initializer { SettingsViewModel(container.journeyStore) } })

@Composable
private fun JourneysRoute(container: AppContainer, navigator: AppNavigator, modifier: Modifier) {
    val vm = settingsViewModel(container)
    val journeys by vm.journeys.collectAsState()
    JourneyListScreen(
        journeys = journeys,
        onCreate = { role -> navigator.navigate(Screen.NewJourney(createRequest(role, journeys.orEmpty()))) },
        onAddOptions = { role, j -> navigator.navigate(Screen.NewJourney(addOptionsRequest(role, j))) },
        onCreateOption = { j -> navigator.navigate(Screen.EditOption(j.id, null)) },
        onEditOption = { j, o -> navigator.navigate(Screen.EditOption(j.id, o.id)) },
        onDeleteOption = { j, o -> vm.deleteOption(j.id, o.id) },
        onDeleteJourney = { vm.deleteJourney(it.id) },
        modifier = modifier,
    )
}

@Composable
private fun NewJourneyRoute(container: AppContainer, navigator: AppNavigator, screen: Screen.NewJourney, modifier: Modifier) {
    // Une instance par ouverture de l'écran (clé = jeton unique) : chaque visite repart d'un formulaire neuf.
    val vm: NewJourneyViewModel = viewModel(
        key = "new-journey-${screen.token}",
        factory = viewModelFactory {
            initializer { NewJourneyViewModel(container.tripSearch, container.journeyStore, container.clock, screen.request) }
        },
    )
    val state by vm.state.collectAsState()
    LaunchedEffect(state.saved) {
        // Enregistré : retour à « Mes trajets » pour régler les temps.
        if (state.saved) navigator.openRoot(Screen.Journeys)
    }
    NewJourneyScreen(state, vm, modifier)
}

@Composable
private fun EditOptionRoute(container: AppContainer, navigator: AppNavigator, screen: Screen.EditOption, modifier: Modifier) {
    val vm: OptionEditorViewModel = viewModel(
        key = "edit-option-${screen.token}",
        factory = viewModelFactory {
            initializer {
                OptionEditorViewModel(container.tripSearch, container.journeyStore, container.clock, screen.journeyId, screen.optionId)
            }
        },
    )
    val state by vm.state.collectAsState()
    LaunchedEffect(state.saved) {
        if (state.saved) navigator.back()
    }
    OptionEditorScreen(state, vm, onCancel = { navigator.back() }, modifier = modifier)
}
