package fr.enorart.planb

import android.os.Build
import android.os.Process
import android.os.SystemClock
import androidx.lifecycle.lifecycleScope
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.runtime.setValue
import fr.enorart.planb.designsystem.R as DsR
import fr.enorart.planb.ui.ApplyThemeToWindow
import fr.enorart.planb.ui.isDark
import fr.enorart.planb.designsystem.component.PlanBNavigationBar
import fr.enorart.planb.designsystem.component.PlanBNavigationItem
import fr.enorart.planb.designsystem.component.PlanBConfirmDialog
import fr.enorart.planb.designsystem.component.PlanBTextButton
import fr.enorart.planb.ui.count
import fr.enorart.planb.ui.LocalLineVisuals
import androidx.compose.runtime.CompositionLocalProvider
import fr.enorart.planb.ui.rememberHaptics
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.Crossfade
import androidx.compose.animation.AnimatedContent
import fr.enorart.planb.preferences.UsageSheet
import androidx.compose.runtime.remember
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import kotlinx.coroutines.delay
import fr.enorart.planb.settings.FollowUpDialog
import fr.enorart.planb.onboarding.KeyStep
import fr.enorart.planb.onboarding.WelcomeStep
import fr.enorart.planb.onboarding.OnboardingScaffold
import fr.enorart.planb.onboarding.OnboardingTitle
import fr.enorart.planb.onboarding.OnboardingStep
import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import fr.enorart.planb.core.config.JourneyRole
import fr.enorart.planb.home.HomeScreen
import fr.enorart.planb.home.HomeViewModel
import fr.enorart.planb.preferences.ApiKeyViewModel
import fr.enorart.planb.preferences.PreferencesScreen
import fr.enorart.planb.settings.JourneyListScreen
import fr.enorart.planb.settings.NewJourneyScreen
import fr.enorart.planb.settings.NewJourneyViewModel
import fr.enorart.planb.settings.OptionEditorScreen
import fr.enorart.planb.settings.OptionEditorViewModel
import fr.enorart.planb.settings.JourneysViewModel
import fr.enorart.planb.settings.addOptionsRequest
import fr.enorart.planb.tracking.TrackingNotifications
import fr.enorart.planb.tracking.TrackingScreen
import fr.enorart.planb.tracking.TripTrackingService
import fr.enorart.planb.settings.createRequest
import fr.enorart.planb.ui.createLabel
import fr.enorart.planb.designsystem.component.PlanBLogotype
import fr.enorart.planb.designsystem.theme.PlanBTheme
import fr.enorart.planb.widget.WidgetHintCard
import fr.enorart.planb.widget.WidgetsSection

class MainActivity : ComponentActivity() {
    /** Même instance que celle de l'interface (`viewModel()` : même propriétaire, même clé). */
    private val navigator: AppNavigator by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        // Écran de démarrage (Theme.PlanB.Starting) : avant super.onCreate, qui applique ensuite Theme.PlanB.
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as PlanBApplication).container
        // Gardé tant que les trajets ne sont pas lus sur le disque (accueil sans squelette vide), 2 s au plus.
        // Sans clé, l'onboarding s'affiche : rien à attendre. Les prochains passages, eux, n'y sont pas attendus.
        if (container.apiKeyStore.apiKey.value != null) lifecycleScope.launch { container.journeyStore.load() }
        val splashUntil = SystemClock.elapsedRealtime() + SPLASH_MAX_MS
        val animationEnd = splashAnimationEnd()
        splash.setKeepOnScreenCondition {
            val now = SystemClock.elapsedRealtime()
            val loading = container.apiKeyStore.apiKey.value != null && container.journeyStore.journeys.value == null
            now < animationEnd || (loading && now < splashUntil)
        }
        handleOpenIntent(intent)
        setContent {
            // Logos des lignes : fournis à tous les écrans, mis à jour dès qu'ils arrivent.
            val lineVisuals by container.lineVisuals.collectAsState()
            // Thème choisi dans Paramètres (celui du téléphone par défaut).
            val themeMode by container.themeMode.collectAsState()
            val dark = themeMode.isDark()
            CompositionLocalProvider(LocalLineVisuals provides lineVisuals) {
            PlanBTheme(darkTheme = dark) {
                ApplyThemeToWindow(dark)
                // Sans clé PRIM, aucun appel ne peut fonctionner : onboarding à la place de l'application. Il continue
                // après l'enregistrement de la clé (premier trajet), jusqu'à ce qu'il soit terminé ou passé.
                val apiKey by container.apiKeyStore.apiKey.collectAsState()
                var onboarding by rememberSaveable { mutableStateOf(apiKey == null) }
                LaunchedEffect(apiKey) { if (apiKey == null) onboarding = true }
                if (onboarding) OnboardingRoute(container, onFinished = { onboarding = false }) else PlanBApp(container)
            }
            }
        }
    }

    /**
     * Fin de l'animation de l'écran de démarrage (Android 12+, `avd_planb_splash`) : l'écran reste jusque-là, même si
     * l'app est prête avant, pour que l'animation soit vue en entier. Le système la lance au démarrage du processus
     * (démarrage à froid) ; sinon (processus déjà lancé), à peu près à l'ouverture de l'activité.
     * Avant Android 12 : icône fixe, rien à attendre.
     */
    private fun splashAnimationEnd(): Long {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return 0L
        val now = SystemClock.elapsedRealtime()
        val processStart = Process.getStartElapsedRealtime()
        val start = if (now - processStart < SPLASH_ANIMATION_MS) processStart else now
        return start + SPLASH_ANIMATION_MS
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleOpenIntent(intent)
    }

    /**
     * Ouverture depuis un widget : retour à l'accueil (ou au trajet suivi, qui le remplace), sur le déplacement du
     * widget. La navigation est faite ici, directement : l'accueil consomme la demande de déplacement aussitôt.
     */
    private fun handleOpenIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_FROM_WIDGET, false) != true) return
        navigator.openRoot(Screen.Home)
        intent.getStringExtra(EXTRA_JOURNEY_ID)?.let { (application as PlanBApplication).container.requestedJourneyId.value = it }
        intent.removeExtra(EXTRA_FROM_WIDGET)
        intent.removeExtra(EXTRA_JOURNEY_ID)
    }

    companion object {
        private const val EXTRA_FROM_WIDGET = "from_widget"
        private const val SPLASH_MAX_MS = 2_000L

        /** Durée de `avd_planb_splash` (= `windowSplashScreenAnimationDuration` de values-v31/splash.xml). */
        private const val SPLASH_ANIMATION_MS = 1_000L
        private const val EXTRA_JOURNEY_ID = "journey_id"

        /**
         * Ouvre l'application (sur le déplacement [journeyId] s'il est donné). MainActivity est en `singleTask` :
         * l'intention est transmise à l'écran déjà ouvert (onNewIntent) ; sans cela, Android ramène seulement la tâche
         * au premier plan, sans l'intention (déplacement ignoré, ancien écran affiché).
         */
        fun openIntent(context: Context, journeyId: String?): Intent =
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(EXTRA_FROM_WIDGET, true)
                .apply { journeyId?.let { putExtra(EXTRA_JOURNEY_ID, it) } }
    }
}

@Composable
private fun apiKeyViewModel(container: AppContainer, key: String): ApiKeyViewModel = viewModel(
    key = key,
    factory = viewModelFactory { initializer { ApiKeyViewModel(container.apiKeyStore, container.primClient::checkKey) } },
)

@Composable
private fun OnboardingRoute(container: AppContainer, onFinished: () -> Unit) {
    val vm = apiKeyViewModel(container, "onboarding")
    val state by vm.state.collectAsState()
    var step by rememberSaveable { mutableStateOf(OnboardingStep.WELCOME) }
    LaunchedEffect(state.saved) {
        if (!state.saved) return@LaunchedEffect
        delay(800)   // le temps de lire « Clé vérifiée, c'est bon ! »
        // Trajets déjà présents (clé remplacée, version debug) : rien à créer.
        if (container.journeyStore.load().isEmpty()) step = OnboardingStep.FIRST_JOURNEY else onFinished()
    }
    // Glissement entre les étapes : vers la gauche en avançant, vers la droite en revenant.
    AnimatedContent(
        targetState = step,
        transitionSpec = {
            val forward = targetState.ordinal > initialState.ordinal
            (slideInHorizontally { if (forward) it else -it } + fadeIn()) togetherWith
                (slideOutHorizontally { if (forward) -it else it } + fadeOut())
        },
        label = "onboarding",
    ) { current ->
        when (current) {
            OnboardingStep.WELCOME -> WelcomeStep(onStart = { step = OnboardingStep.KEY })
            OnboardingStep.KEY -> {
                BackHandler { step = OnboardingStep.WELCOME }
                KeyStep(state, vm, onBack = { step = OnboardingStep.WELCOME })
            }
            OnboardingStep.FIRST_JOURNEY -> FirstJourneyStep(container, onFinished)
        }
    }
}

/**
 * Étape 3 : création de l'Aller (écran de propositions habituel), puis le Retour s'il est accepté. Passable : les
 * trajets se créent aussi plus tard, depuis l'onglet Trajets. Le retour arrière passe l'étape.
 */
@Composable
private fun FirstJourneyStep(container: AppContainer, onFinished: () -> Unit) {
    var role by rememberSaveable { mutableStateOf(JourneyRole.OUTBOUND) }
    val journeys by container.journeyStore.journeys.collectAsState()
    val vm: NewJourneyViewModel = viewModel(
        key = "onboarding-journey-${role.id}",
        factory = viewModelFactory {
            initializer {
                NewJourneyViewModel(container.tripSearch, container.journeyStore, container.clock, createRequest(role, journeys.orEmpty()))
            }
        },
    )
    val state by vm.state.collectAsState()
    val followUp = state.followUp
    BackHandler(onBack = onFinished)
    val haptics = rememberHaptics()
    LaunchedEffect(state.saved) {
        if (!state.saved) return@LaunchedEffect
        haptics.confirm()
        if (followUp == null) onFinished()
    }
    OnboardingScaffold(
        OnboardingStep.FIRST_JOURNEY,
        onBack = null,
        contentToBottom = true,
    ) { modifier ->
        Column(modifier) {
            Column(
                Modifier.padding(horizontal = PlanBTheme.spacing.screen).padding(top = PlanBTheme.spacing.xl, bottom = PlanBTheme.spacing.s),
                verticalArrangement = Arrangement.spacedBy(PlanBTheme.spacing.s),
            ) {
                OnboardingTitle(if (role == JourneyRole.OUTBOUND) "Ton trajet aller" else "Ton trajet retour")
                Text(
                    if (role == JourneyRole.OUTBOUND) {
                        "D'où pars-tu le matin, et où vas-tu ? Plan B te propose des façons d'y aller : coche celles que tu utilises."
                    } else {
                        "Départ et arrivée sont déjà inversés : lance la recherche et coche tes options."
                    },
                    style = PlanBTheme.typography.body,
                    color = PlanBTheme.colors.onSurface,
                )
            }
            NewJourneyScreen(
                state, vm, Modifier.weight(1f),
                secondaryAction = { PlanBTextButton("Passer", onClick = onFinished) },
            )
        }
    }
    if (state.saved && followUp != null) {
        FollowUpDialog(followUp, onAccept = { role = followUp.role }, onLater = onFinished)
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
    val screen = stack.last()
    // Messages de confirmation (sans action) : lancés dans la portée de l'application, ils survivent au retour arrière.
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val notify: (String) -> Unit = { message ->
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(message)
        }
    }
    // Fin du suivi : arrêté par l'utilisatrice, ou automatiquement à l'heure d'arrivée (sinon, rien ne le dirait).
    var stoppedByUser by remember { mutableStateOf(false) }
    var wasTracking by remember { mutableStateOf(trackingActive) }
    LaunchedEffect(trackingActive) {
        if (wasTracking && !trackingActive) notify(if (stoppedByUser) "Suivi arrêté" else "Arrivé : suivi terminé")
        stoppedByUser = false
        wasTracking = trackingActive
    }
    val haptics = rememberHaptics()
    // Suivi en cours : l'onglet Départs affiche « Trajet en cours », sauf quand on consulte les autres options.
    var showOptions by rememberSaveable { mutableStateOf(false) }
    val showingTrip = screen == Screen.Home && trackingActive && !showOptions

    BackHandler(enabled = stack.size > 1) { navigator.back() }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    // Même fond que l'écran : pas de bandeau séparé en haut.
                    containerColor = PlanBTheme.colors.background,
                    scrolledContainerColor = PlanBTheme.colors.background,
                ),
                title = {
                    // Accueil : logotype du design system (seul écran où il apparaît) ; ailleurs, titre en texte.
                    if (screen == Screen.Home && !showingTrip) PlanBLogotype()
                    else Text(if (showingTrip) "Trajet en cours" else screen.title(), style = PlanBTheme.typography.screenTitle)
                },
                navigationIcon = {
                    // Les onglets n'ont pas de flèche : on y revient par la barre du bas.
                    if (!screen.isRoot) {
                        IconButton(onClick = { navigator.back() }) {
                            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Retour")
                        }
                    }
                },
                actions = {
                    if (showingTrip) {
                        PlanBTextButton("Autres options", onClick = { showOptions = true })
                        TripMenu(onStop = { stoppedByUser = true; haptics.confirm(); container.tracking.stop() })
                    }
                },
            )
        },
        // Barre du bas sur les trois onglets ; masquée dans les écrans de création et de modification.
        bottomBar = {
            if (screen.isRoot) BottomBar(screen, onSelect = { haptics.tick(); navigator.openRoot(it) })
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { innerPadding ->
        // Sous-écran ouvert : glisse depuis la droite ; retour : repart vers la droite ; entre onglets : fondu.
        AnimatedContent(
            targetState = screen,
            transitionSpec = {
                val from = if (initialState.isRoot) 0 else 1
                val to = if (targetState.isRoot) 0 else 1
                when {
                    to > from -> (slideInHorizontally { it } + fadeIn()) togetherWith (slideOutHorizontally { -it / 4 } + fadeOut())
                    to < from -> (slideInHorizontally { -it / 4 } + fadeIn()) togetherWith (slideOutHorizontally { it } + fadeOut())
                    else -> fadeIn() togetherWith fadeOut()
                }
            },
            label = "screen",
        ) { target ->
            val modifier = if (target.isRoot) {
                Modifier.padding(innerPadding).consumeWindowInsets(innerPadding)
            } else {
                // Sous-écrans : barre d'action fixe en bas, qui va jusqu'au bord de l'écran.
                val top = PaddingValues(top = innerPadding.calculateTopPadding())
                Modifier.padding(top).consumeWindowInsets(top)
            }
            when (target) {
                Screen.Home -> HomeRoute(container, navigator, showOptions, { showOptions = it }, notify, modifier)
                Screen.Journeys -> JourneysRoute(container, navigator, notify, modifier)
                Screen.Preferences -> PreferencesRoute(container, navigator, modifier)
                is Screen.NewJourney -> NewJourneyRoute(container, navigator, target, notify, modifier)
                is Screen.EditOption -> EditOptionRoute(container, navigator, target, notify, modifier)
            }
        }
    }
}

/**
 * Menu ⋮ du trajet en cours (à côté de « Autres options ») : « Arrêter le suivi », action définitive, en rouge et
 * confirmée.
 */
@Composable
private fun TripMenu(onStop: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(painterResource(R.drawable.ic_more_vert), contentDescription = "Plus d'actions sur le trajet en cours")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = PlanBTheme.colors.surface) {
            val red = PlanBTheme.colors.danger
            DropdownMenuItem(
                text = { Text("Arrêter le suivi", color = red, style = PlanBTheme.typography.body) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_close), contentDescription = null, tint = red) },
                onClick = { open = false; confirm = true },
            )
        }
    }
    if (confirm) {
        PlanBConfirmDialog(
            title = "Arrêter le suivi ?",
            text = "Plan B ne suivra plus ce trajet : plus de mises à jour ni de notification.",
            confirmLabel = "Arrêter",
            onConfirm = { confirm = false; onStop() },
            onDismiss = { confirm = false },
            dismissLabel = "Continuer le suivi",
            destructive = true,
        )
    }
}

/** Onglets de premier niveau, dans l'ordre de la barre du bas (icônes du design system). */
private enum class Tab(val screen: Screen, val item: PlanBNavigationItem) {
    DEPARTURES(Screen.Home, PlanBNavigationItem("Départs", DsR.drawable.ic_nav_departs)),
    JOURNEYS(Screen.Journeys, PlanBNavigationItem("Trajets", DsR.drawable.ic_nav_trajets)),
    SETTINGS(Screen.Preferences, PlanBNavigationItem("Paramètres", DsR.drawable.ic_nav_parametres)),
}

@Composable
private fun BottomBar(current: Screen, onSelect: (Screen) -> Unit) {
    val tabs = Tab.entries
    PlanBNavigationBar(
        items = tabs.map { it.item },
        selectedIndex = tabs.indexOfFirst { it.screen == current },
        onSelect = { index -> tabs[index].screen.let { if (it != current) onSelect(it) } },
    )
}

private fun Screen.title(): String = when (this) {
    Screen.Home -> "Plan B"
    Screen.Journeys -> "Mes trajets"
    Screen.Preferences -> "Paramètres"
    is Screen.NewJourney -> when {
        request.addToExisting -> "Ajouter une option (${request.role.label})"
        else -> request.role.createLabel
    }
    is Screen.EditOption -> if (optionId == null) "Nouvelle option" else "Modifier l'option"
}

/** Rafraîchir trop tôt après le précédent (LatestData.MANUAL_REFRESH_MIN_INTERVAL) : rien à demander, les données sont déjà les dernières (L3). */
private const val UP_TO_DATE = "Déjà à jour"

/**
 * Accueil : « Trajet en cours » tant qu'un suivi est actif (avec « Voir les autres options »), sinon « Prochains
 * départs ». « Suivre ce trajet » demande la permission des notifications la première fois (Android 13+) ; refusée,
 * le suivi fonctionne quand même dans l'application.
 */
@Composable
private fun HomeRoute(
    container: AppContainer,
    navigator: AppNavigator,
    /** Pendant un suivi : les options affichées à la place du trajet en cours (« Autres options », barre du haut). */
    showOptions: Boolean,
    setShowOptions: (Boolean) -> Unit,
    notify: (String) -> Unit,
    modifier: Modifier,
) {
    val vm: HomeViewModel = viewModel(factory = viewModelFactory { initializer { HomeViewModel(container) } })
    val state by vm.state.collectAsState()
    val tracking by container.tracking.state.collectAsState()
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

    val haptics = rememberHaptics()
    val current = tracking
    // Fondu entre l'accueil et « Trajet en cours » (pas à chaque mise à jour du suivi : seulement quand on bascule).
    Crossfade(targetState = current != null && !showOptions, label = "home") { showTrip ->
    if (showTrip) {
        // Suivi arrêté pendant le fondu : plus rien à afficher pour l'écran qui disparaît.
        val trip = tracking ?: return@Crossfade
        TrackingScreen(
            trip,
            onRefresh = { if (!container.tracking.refresh()) notify(UP_TO_DATE) },
            onMissed = container.tracking::markMissed,
            onTakenEarlier = container.tracking::markTakenEarlier,
            modifier = modifier,
        )
        return@Crossfade
    }
    HomeScreen(
        state,
        onRefresh = { if (!vm.refresh()) notify(UP_TO_DATE) },
        onSelectJourney = vm::selectJourney,
        onConfigure = { navigator.navigate(Screen.NewJourney(createRequest(JourneyRole.OUTBOUND, state.journeys))) },
        onTrack = { plan, itinerary ->
            val journey = state.journey ?: return@HomeScreen
            askNotifications()
            // Données de l'accueil de moins de 60 s : le suivi démarre sans nouvel appel.
            val fresh = vm.freshData()
            haptics.confirm()
            container.tracking.start(journey.id, plan.option, itinerary, fresh?.first, fresh?.second)
            setShowOptions(false)
        },
        onCatchUp = { trip ->
            haptics.confirm()
            askNotifications()
            val fresh = vm.freshData()
            container.tracking.resume(trip, fresh?.first, fresh?.second)
            setShowOptions(false)
        },
        tracking = current,
        onOpenTracking = { setShowOptions(false) },
        modifier = modifier,
        footer = if (showWidgetHint) {
            { WidgetHintCard(onDismiss = container::dismissWidgetHint) }
        } else null,
    )
    }
}

@Composable
private fun PreferencesRoute(container: AppContainer, navigator: AppNavigator, modifier: Modifier) {
    val apiKey by container.apiKeyStore.apiKey.collectAsState()
    val vm = apiKeyViewModel(container, "preferences")
    val state by vm.state.collectAsState()
    val placedWidgets by container.widgets.placed.collectAsState()
    val themeMode by container.themeMode.collectAsState()
    val journeys by container.journeyStore.journeys.collectAsState()
    LaunchedEffect(Unit) { container.widgets.render() }   // liste à jour (widget posé ou retiré entre-temps)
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
        themeMode = themeMode,
        onThemeChange = container::setThemeMode,
        usageSheet = { onDismiss -> UsageSheet(journeys.orEmpty(), placedWidgets.orEmpty(), container.widgetSchedule, onDismiss) },
    ) {
        WidgetsSection(placedWidgets)
    }
}

@Composable
private fun journeysViewModel(container: AppContainer): JourneysViewModel =
    viewModel(factory = viewModelFactory { initializer { JourneysViewModel(container.journeyStore) } })

@Composable
private fun JourneysRoute(container: AppContainer, navigator: AppNavigator, notify: (String) -> Unit, modifier: Modifier) {
    val vm = journeysViewModel(container)
    val haptics = rememberHaptics()
    val journeys by vm.journeys.collectAsState()
    JourneyListScreen(
        journeys = journeys,
        onCreate = { role -> navigator.navigate(Screen.NewJourney(createRequest(role, journeys.orEmpty()))) },
        onAddOptions = { role, j -> navigator.navigate(Screen.NewJourney(addOptionsRequest(role, j))) },
        onCreateOption = { j -> navigator.navigate(Screen.EditOption(j.id, null)) },
        onEditOption = { j, o -> navigator.navigate(Screen.EditOption(j.id, o.id)) },
        onDeleteOption = { j, o -> vm.deleteOption(j.id, o.id); haptics.confirm(); notify("Option « ${o.name} » supprimée") },
        onDeleteJourney = { vm.deleteJourney(it.id); haptics.confirm(); notify("${it.name} supprimé") },
        modifier = modifier,
    )
}

@Composable
private fun NewJourneyRoute(
    container: AppContainer,
    navigator: AppNavigator,
    screen: Screen.NewJourney,
    notify: (String) -> Unit,
    modifier: Modifier,
) {
    // Une instance par ouverture de l'écran (clé = jeton unique) : chaque visite repart d'un formulaire neuf.
    val vm: NewJourneyViewModel = viewModel(
        key = "new-journey-${screen.token}",
        factory = viewModelFactory {
            initializer { NewJourneyViewModel(container.tripSearch, container.journeyStore, container.clock, screen.request) }
        },
    )
    val state by vm.state.collectAsState()
    val followUp = state.followUp
    val haptics = rememberHaptics()
    LaunchedEffect(state.saved) {
        if (!state.saved) return@LaunchedEffect
        haptics.confirm()
        // Retour à l'écran d'où l'on venait (accueil ou « Mes trajets »), sauf si l'autre trajet est proposé (la fenêtre
        // « … enregistré · Créer le retour ? » confirme alors déjà).
        if (followUp == null) {
            val options = count(state.selectedIds.size, "option")
            notify(if (screen.request.addToExisting) "$options ${if (state.selectedIds.size > 1) "ajoutées" else "ajoutée"}" else "${screen.request.role.label} enregistré · $options")
            navigator.back()
        }
    }
    NewJourneyScreen(state, vm, modifier)
    if (state.saved && followUp != null) {
        FollowUpDialog(followUp, onAccept = { navigator.replace(Screen.NewJourney(followUp)) }, onLater = { navigator.back() })
    }
}

@Composable
private fun EditOptionRoute(
    container: AppContainer,
    navigator: AppNavigator,
    screen: Screen.EditOption,
    notify: (String) -> Unit,
    modifier: Modifier,
) {
    val vm: OptionEditorViewModel = viewModel(
        key = "edit-option-${screen.token}",
        factory = viewModelFactory {
            initializer {
                OptionEditorViewModel(container.tripSearch, container.journeyStore, container.clock, screen.journeyId, screen.optionId)
            }
        },
    )
    val state by vm.state.collectAsState()
    val haptics = rememberHaptics()
    LaunchedEffect(state.saved) {
        if (!state.saved) return@LaunchedEffect
        haptics.confirm()
        notify("Option enregistrée")
        navigator.back()
    }
    OptionEditorScreen(state, vm, modifier = modifier)
}
