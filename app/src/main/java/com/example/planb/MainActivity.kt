package com.example.planb

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.config.JourneyRole
import com.example.planb.home.HomeScreen
import com.example.planb.home.HomeViewModel
import com.example.planb.onboarding.OnboardingScreen
import com.example.planb.preferences.ApiKeyViewModel
import com.example.planb.preferences.PreferencesScreen
import com.example.planb.settings.JourneyListScreen
import com.example.planb.settings.NewJourneyScreen
import com.example.planb.settings.NewJourneyViewModel
import com.example.planb.settings.OptionEditorScreen
import com.example.planb.settings.OptionEditorViewModel
import com.example.planb.settings.JourneysViewModel
import com.example.planb.settings.addOptionsRequest
import com.example.planb.tracking.TrackingNotifications
import com.example.planb.tracking.TrackingScreen
import com.example.planb.tracking.TripTrackingService
import com.example.planb.settings.createRequest
import com.example.planb.ui.createLabel
import com.example.planb.ui.theme.PlanBTheme
import com.example.planb.widget.WidgetHintCard
import com.example.planb.widget.WidgetsScreen
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as PlanBApplication).container
        handleOpenIntent(intent)
        setContent {
            PlanBTheme {
                // Sans clé PRIM, aucun appel ne peut fonctionner : onboarding à la place de l'application.
                val apiKey by container.apiKeyStore.apiKey.collectAsState()
                if (apiKey == null) OnboardingRoute(container) else PlanBApp(container)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleOpenIntent(intent)
    }

    /** Ouverture depuis un widget : afficher son déplacement. */
    private fun handleOpenIntent(intent: Intent?) {
        val journeyId = intent?.getStringExtra(EXTRA_JOURNEY_ID) ?: return
        (application as PlanBApplication).container.requestedJourneyId.value = journeyId
        intent.removeExtra(EXTRA_JOURNEY_ID)
    }

    companion object {
        private const val EXTRA_JOURNEY_ID = "journey_id"

        /** Ouvre l'application (sur le déplacement [journeyId] s'il est donné), en réutilisant l'écran déjà ouvert. */
        fun openIntent(context: Context, journeyId: String?): Intent =
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .apply { journeyId?.let { putExtra(EXTRA_JOURNEY_ID, it) } }
    }
}

@Composable
private fun apiKeyViewModel(container: AppContainer, key: String): ApiKeyViewModel = viewModel(
    key = key,
    factory = viewModelFactory { initializer { ApiKeyViewModel(container.apiKeyStore, container.primClient::checkKey) } },
)

@Composable
private fun OnboardingRoute(container: AppContainer) {
    val vm = apiKeyViewModel(container, "onboarding")
    val state by vm.state.collectAsState()
    Scaffold(Modifier.fillMaxSize()) { innerPadding ->
        OnboardingScreen(state, vm, Modifier.padding(innerPadding))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlanBApp(container: AppContainer) {
    val navigator: AppNavigator = viewModel()
    val stack by navigator.stack.collectAsState()
    // Suivi en cours (nouveau, ou repris à l'ouverture de l'app) : service au premier plan et notification.
    val trackingActive = container.tracking.state.collectAsState().value != null
    val context = LocalContext.current
    LaunchedEffect(trackingActive) {
        if (trackingActive) TripTrackingService.start(context)
    }
    // Ouverture depuis un widget : retour à l'accueil, qui affiche le déplacement du widget.
    val requestedJourney by container.requestedJourneyId.collectAsState()
    LaunchedEffect(requestedJourney) {
        if (requestedJourney != null) navigator.openRoot(Screen.Home)
    }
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
                    selected = screen != Screen.Home && screen != Screen.Preferences && screen != Screen.Widgets,
                    onClick = { navigator.openRoot(Screen.Journeys); scope.launch { drawerState.close() } },
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
                NavigationDrawerItem(
                    label = { Text("Widgets") },
                    selected = screen == Screen.Widgets,
                    onClick = { navigator.openRoot(Screen.Widgets); scope.launch { drawerState.close() } },
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
                NavigationDrawerItem(
                    label = { Text("Paramètres") },
                    selected = screen == Screen.Preferences,
                    onClick = { navigator.openRoot(Screen.Preferences); scope.launch { drawerState.close() } },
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
                Screen.Preferences -> PreferencesRoute(container, navigator, modifier)
                Screen.Widgets -> WidgetsRoute(container, modifier)
                is Screen.NewJourney -> NewJourneyRoute(container, navigator, screen, modifier)
                is Screen.EditOption -> EditOptionRoute(container, navigator, screen, modifier)
            }
        }
    }
}

private fun Screen.title(): String = when (this) {
    Screen.Home -> "Plan B"
    Screen.Journeys -> "Mes trajets"
    Screen.Preferences -> "Paramètres"
    Screen.Widgets -> "Widgets"
    is Screen.NewJourney -> when {
        request.addToExisting -> "Ajouter une option (${request.role.label})"
        else -> request.role.createLabel
    }
    is Screen.EditOption -> if (optionId == null) "Nouvelle option" else "Modifier l'option"
}

/**
 * Accueil : « Trajet en cours » tant qu'un suivi est actif (avec « Voir les autres options »), sinon « Prochains
 * départs ». « Suivre ce trajet » demande la permission des notifications la première fois (Android 13+) ; refusée,
 * le suivi fonctionne quand même dans l'application.
 */
@Composable
private fun HomeRoute(container: AppContainer, navigator: AppNavigator, modifier: Modifier) {
    val vm: HomeViewModel = viewModel(factory = viewModelFactory { initializer { HomeViewModel(container) } })
    val state by vm.state.collectAsState()
    val tracking by container.tracking.state.collectAsState()
    var showOptions by rememberSaveable { mutableStateOf(false) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val context = LocalContext.current
    // allowed() est toujours vrai avant Android 13 : la demande n'a lieu qu'à partir d'Android 13.
    val askNotifications = {
        if (!TrackingNotifications.allowed(context)) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    // Carte « Ajoute Plan B à ton écran d'accueil » : tant qu'aucun widget n'est posé, sauf si elle a été refermée.
    val placedWidgets by container.widgets.placed.collectAsState()
    val hintDismissed by container.widgetHintDismissed.collectAsState()
    val showWidgetHint = placedWidgets?.isEmpty() == true && !hintDismissed

    val current = tracking
    if (current != null && !showOptions) {
        TrackingScreen(
            current,
            onRefresh = container.tracking::refresh,
            onMissed = container.tracking::markMissed,
            onTakenEarlier = container.tracking::markTakenEarlier,
            onStop = container.tracking::stop,
            onShowOptions = { showOptions = true },
            modifier = modifier,
        )
        return
    }
    HomeScreen(
        state,
        onRefresh = vm::refresh,
        onSelectJourney = vm::selectJourney,
        onConfigure = { navigator.navigate(Screen.NewJourney(createRequest(JourneyRole.OUTBOUND, state.journeys))) },
        onTrack = { plan, itinerary ->
            val journey = state.journey ?: return@HomeScreen
            askNotifications()
            // Données de l'accueil de moins de 60 s : le suivi démarre sans nouvel appel.
            val fresh = vm.freshData()
            container.tracking.start(journey.id, plan.option, itinerary, fresh?.first, fresh?.second)
            showOptions = false
        },
        onCatchUp = { trip ->
            askNotifications()
            val fresh = vm.freshData()
            container.tracking.resume(trip, fresh?.first, fresh?.second)
            showOptions = false
        },
        tracking = current,
        onOpenTracking = { showOptions = false },
        modifier = modifier,
        footer = if (showWidgetHint) {
            { WidgetHintCard(onDismiss = container::dismissWidgetHint) }
        } else null,
    )
}

@Composable
private fun WidgetsRoute(container: AppContainer, modifier: Modifier) {
    val placed by container.widgets.placed.collectAsState()
    val journeys by container.journeyStore.journeys.collectAsState()
    LaunchedEffect(Unit) { container.widgets.render() }   // liste à jour (widget posé ou retiré entre-temps)
    WidgetsScreen(placed, journeys.orEmpty(), container.widgetSchedule, modifier)
}

@Composable
private fun PreferencesRoute(container: AppContainer, navigator: AppNavigator, modifier: Modifier) {
    val apiKey by container.apiKeyStore.apiKey.collectAsState()
    val vm = apiKeyViewModel(container, "preferences")
    val state by vm.state.collectAsState()
    PreferencesScreen(
        apiKey = apiKey,
        state = state,
        vm = vm,
        onDeleteKey = {
            vm.deleteKey()
            // Une fois une nouvelle clé saisie dans l'onboarding, on repart de l'accueil.
            navigator.openRoot(Screen.Home)
        },
        modifier = modifier,
    )
}

@Composable
private fun journeysViewModel(container: AppContainer): JourneysViewModel =
    viewModel(factory = viewModelFactory { initializer { JourneysViewModel(container.journeyStore) } })

@Composable
private fun JourneysRoute(container: AppContainer, navigator: AppNavigator, modifier: Modifier) {
    val vm = journeysViewModel(container)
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
