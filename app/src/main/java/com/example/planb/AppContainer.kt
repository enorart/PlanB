package com.example.planb

import android.app.Application
import android.content.Context
import com.example.core.config.FileJourneyRepository
import com.example.core.config.FileRecentDeparturesRepository
import com.example.core.config.FileTrackedTripRepository
import com.example.core.config.FileWidgetConfigRepository
import com.example.core.config.JourneyStore
import com.example.core.engine.AlertFilter
import com.example.core.engine.DepartureAdvisor
import com.example.core.engine.OptionSelector
import com.example.core.engine.RecentDepartures
import com.example.core.engine.RoutePlanner
import com.example.core.engine.SelectionCriterion
import com.example.core.engine.TripTracker
import com.example.core.engine.WidgetSchedule
import com.example.core.source.CachingTripSearch
import com.example.core.source.DisruptionsSource
import com.example.core.source.JourneyRepository
import com.example.core.source.LatestData
import com.example.core.source.PassagesSource
import com.example.core.source.TripSearchSource
import com.example.planb.preferences.ApiKeyStore
import com.example.planb.preferences.KeystoreApiKeyStore
import com.example.planb.tracking.TripTrackingController
import com.example.planb.widget.WidgetLogic
import com.example.planb.widget.WidgetRefresher
import com.example.planb.widget.WidgetScheduler
import com.example.prim.ApiKeyProvider
import com.example.prim.NavitiaClient
import com.example.prim.PrimClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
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

    /** Demande d'ouverture d'un déplacement (appui sur un widget) : l'accueil l'affiche, puis la remet à null. */
    val requestedJourneyId = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)

    init {
        // Pendant un suivi, les widgets affichent le trajet suivi (début, chaque calcul, fin), sans appel.
        appScope.launch {
            tracking.state.map { it?.status }.distinctUntilChanged().collect { widgets.renderAll() }
        }
    }

    private companion object {
        const val KEY_WIDGET_HINT_DISMISSED = "widget_hint_dismissed"
    }
}

class PlanBApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}
