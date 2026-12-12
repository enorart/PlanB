package fr.enorart.planb

import android.app.Application
import android.content.Context
import fr.enorart.planb.ui.ThemeMode
import fr.enorart.planb.core.config.FileJourneyRepository
import fr.enorart.planb.core.config.FileLineVisualsRepository
import fr.enorart.planb.core.config.FileRecentDeparturesRepository
import fr.enorart.planb.core.config.FileTrackedTripRepository
import fr.enorart.planb.core.config.FileWidgetConfigRepository
import fr.enorart.planb.core.config.JourneyStore
import fr.enorart.planb.core.engine.AlertFilter
import fr.enorart.planb.core.engine.DepartureAdvisor
import fr.enorart.planb.core.engine.OptionSelector
import fr.enorart.planb.core.engine.RecentDepartures
import fr.enorart.planb.core.engine.RoutePlanner
import fr.enorart.planb.core.engine.SelectionCriterion
import fr.enorart.planb.core.engine.TripTracker
import fr.enorart.planb.core.engine.WidgetSchedule
import fr.enorart.planb.core.source.CachingTripSearch
import fr.enorart.planb.core.source.DisruptionsSource
import fr.enorart.planb.core.source.JourneyRepository
import fr.enorart.planb.core.source.LatestData
import fr.enorart.planb.core.source.LineVisualsUpdater
import fr.enorart.planb.core.model.LineVisuals
import fr.enorart.planb.core.source.PassagesSource
import fr.enorart.planb.core.source.TripSearchSource
import fr.enorart.planb.preferences.ApiKeyStore
import fr.enorart.planb.preferences.KeystoreApiKeyStore
import fr.enorart.planb.tracking.TripTrackingController
import fr.enorart.planb.widget.WidgetLogic
import fr.enorart.planb.widget.WidgetRefresher
import fr.enorart.planb.widget.WidgetScheduler
import fr.enorart.planb.prim.ApiKeyProvider
import fr.enorart.planb.prim.IlicoClient
import fr.enorart.planb.prim.NavitiaClient
import fr.enorart.planb.prim.PrimClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File
import java.time.Clock

/** Injection de dépendances manuelle. */
class AppContainer(context: Context) {
    val clock: Clock = Clock.systemUTC()

    /** Clé PRIM de l'utilisateur, chiffrée sur le téléphone (saisie dans l'onboarding ou les Paramètres). */
    val apiKeyStore: ApiKeyStore = KeystoreApiKeyStore(context)

    /** Relue à chaque appel : sans clé, aucune requête n'est envoyée. */
    private val apiKey = ApiKeyProvider { apiKeyStore.apiKey.value }

    /**
     * Déplacements de l'utilisateur, stockés dans un fichier JSON privé de l'app.
     * Au premier lancement : trajets de l'asset debug s'il existe, sinon aucun (version release).
     */
    val journeyRepository: JourneyRepository =
        FileJourneyRepository(File(context.filesDir, "journeys.json"), clock) { DefaultJourneys.load(context) }

    /** État partagé des trajets : l'écran principal se met à jour dès qu'un trajet est modifié dans les Paramètres. */
    val journeyStore = JourneyStore(journeyRepository)

    val primClient = PrimClient(apiKey)
    val passagesSource: PassagesSource = primClient

    /**
     * Calculateur d'itinéraires Navitia, pour proposer des options à la configuration (écrans de l'étape 3).
     * Créé à la demande : aucun appel tant que l'utilisateur ne lance pas de recherche. Les lignes et leurs gares
     * sont gardées en mémoire tant que l'application est ouverte (quota Navitia).
     */
    val tripSearch: TripSearchSource by lazy { CachingTripSearch(navitia) }

    /** Info trafic des lignes empruntées : 1 appel Navitia par ligne, à chaque rafraîchissement (jamais en cache). */
    val disruptionsSource: DisruptionsSource by lazy { navitia }

    private val navitia by lazy { NavitiaClient(apiKey) }

    val planner = RoutePlanner()

    /** Ne garde que l'info trafic qui touche le trajet affiché (ascenseurs masqués, travaux à 7 jours). */
    val alertFilter = AlertFilter()

    /**
     * Critère de choix : durée la plus courte (choix de l'utilisateur : mieux vaut attendre chez soi
     * qu'en correspondance). Alternative : SelectionCriterion.EARLIEST_ARRIVAL.
     */
    val selector = OptionSelector(SelectionCriterion.SHORTEST_DURATION)

    /** « Quand partir, par quelle option » : calcul partagé par l'accueil et le widget. */
    val advisor = DepartureAdvisor(planner, selector, alertFilter)

    /** Dernières données temps réel reçues, réutilisées par l'accueil, le widget et le suivi (moins de 60 s). */
    val latestData = LatestData()

    /** Portée de l'application : vit autant que le processus (le service de suivi le garde en vie). */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * Trajet suivi (« Suivre ce trajet »), partagé par l'écran et la notification. Enregistré dans
     * `files/tracked_trip.json` : un suivi en cours reprend après l'arrêt de l'application.
     */
    private val tracker = TripTracker(planner)

    /**
     * Rattrapage (« Déjà en route ? ») : itinéraires conseillés par l'accueil ces 2 dernières heures, enregistrés dans
     * `files/recent_departures.json` (aucun appel en plus).
     */
    val recentDepartures = RecentDepartures(tracker)
    val recentDeparturesRepository = FileRecentDeparturesRepository(File(context.filesDir, "recent_departures.json"))

    val tracking = TripTrackingController(
        tracker = tracker,
        repository = FileTrackedTripRepository(File(context.filesDir, "tracked_trip.json")),
        passages = passagesSource,
        disruptions = disruptionsSource,
        alertFilter = alertFilter,
        clock = clock,
        scope = appScope,
    ).also { it.restore() }

    /** Réglages des widgets posés (`files/widgets.json`, exclu des sauvegardes). */
    val widgetConfigs = FileWidgetConfigRepository(File(context.filesDir, "widgets.json"))

    /** Déplacement affiché et plages de rafraîchissement automatique des widgets. */
    val widgetSchedule = WidgetSchedule()

    /** Widgets d'écran d'accueil : rafraîchis seulement s'il y en a de posés. */
    val widgets = WidgetRefresher(
        context = context.applicationContext,
        journeyStore = journeyStore,
        hasKey = { apiKeyStore.apiKey.value != null },
        passages = passagesSource,
        disruptions = disruptionsSource,
        latest = latestData,
        configs = widgetConfigs,
        tracking = tracking,
        recentDepartures = recentDepartures,
        recentDeparturesRepository = recentDeparturesRepository,
        clock = clock,
        scope = appScope,
        logic = WidgetLogic(advisor, widgetSchedule),
        scheduler = WidgetScheduler(context.applicationContext, widgetSchedule, clock),
    )

    private val uiPrefs = context.getSharedPreferences("ui", Context.MODE_PRIVATE)

    /** La carte « Ajoute Plan B à ton écran d'accueil » a été refermée : elle ne revient pas. */
    val widgetHintDismissed = kotlinx.coroutines.flow.MutableStateFlow(uiPrefs.getBoolean(KEY_WIDGET_HINT_DISMISSED, false))

    fun dismissWidgetHint() {
        uiPrefs.edit().putBoolean(KEY_WIDGET_HINT_DISMISSED, true).apply()
        widgetHintDismissed.value = true
    }

    /** Thème choisi dans Paramètres (Clair, Sombre, Système ; Système par défaut), suivi par les écrans de l'app. */
    val themeMode: StateFlow<ThemeMode> get() = _themeMode.asStateFlow()
    private val _themeMode = MutableStateFlow(ThemeMode.fromStored(uiPrefs.getString(KEY_THEME_MODE, null)))

    fun setThemeMode(mode: ThemeMode) {
        uiPrefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
        _themeMode.value = mode
    }

    /**
     * Logos et couleurs des lignes (`files/line_visuals.json`, exclu des sauvegardes) : lus au démarrage, puis tenus à
     * jour en arrière-plan dès qu'une clé existe. Logos : tous au premier appel, puis au plus 1 appel par semaine pour
     * ceux modifiés (API « Signalétique », 50 appels/jour) ; couleurs et familles : Navitia `lines`, 1 appel par mois.
     */
    val lineVisuals: StateFlow<LineVisuals> get() = _lineVisuals.asStateFlow()
    private val _lineVisuals = MutableStateFlow(LineVisuals())
    private val lineVisualsRepository = FileLineVisualsRepository(File(context.filesDir, "line_visuals.json"))
    /**
     * Visuels des lignes pour le widget, lus sur le disque s'ils ne sont pas encore en mémoire (le widget peut être
     * redessiné juste après le démarrage du processus, avant la lecture lancée au démarrage).
     */
    suspend fun lineVisualsNow(): LineVisuals =
        _lineVisuals.value.takeIf { it.icons.isNotEmpty() || it.lines.isNotEmpty() } ?: lineVisualsRepository.load()

    private val lineVisualsUpdater by lazy { LineVisualsUpdater(IlicoClient(apiKey), { tripSearch.listLines() }, clock) }

    /** Demande d'ouverture d'un déplacement (appui sur un widget) : l'accueil l'affiche, puis la remet à null. */
    val requestedJourneyId = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)

    init {
        appScope.launch {
            _lineVisuals.value = lineVisualsRepository.load()
            apiKeyStore.apiKey.filterNotNull().first()
            val updated = lineVisualsUpdater.refresh(_lineVisuals.value)
            if (updated != _lineVisuals.value) {
                _lineVisuals.value = updated
                lineVisualsRepository.save(updated)
            }
        }
        // Pendant un suivi, les widgets affichent le trajet suivi (début, chaque calcul, fin), sans appel.
        appScope.launch {
            tracking.state.map { it?.status }.distinctUntilChanged().collect { widgets.renderAll() }
        }
    }

    private companion object {
        const val KEY_WIDGET_HINT_DISMISSED = "widget_hint_dismissed"
        const val KEY_THEME_MODE = "theme_mode"
    }
}

class PlanBApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}
