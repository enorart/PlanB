package com.example.planb

import android.app.Application
import android.content.Context
import com.example.core.config.FileJourneyRepository
import com.example.core.config.FileRecentDeparturesRepository
import com.example.core.config.FileTrackedTripRepository
import com.example.core.config.JourneyStore
import com.example.core.engine.AlertFilter
import com.example.core.engine.OptionSelector
import com.example.core.engine.RecentDepartures
import com.example.core.engine.RoutePlanner
import com.example.core.engine.SelectionCriterion
import com.example.core.engine.TripTracker
import com.example.core.source.CachingTripSearch
import com.example.core.source.DisruptionsSource
import com.example.core.source.JourneyRepository
import com.example.core.source.PassagesSource
import com.example.core.source.TripSearchSource
import com.example.planb.preferences.ApiKeyStore
import com.example.planb.preferences.KeystoreApiKeyStore
import com.example.planb.tracking.TripTrackingController
import com.example.prim.ApiKeyProvider
import com.example.prim.NavitiaClient
import com.example.prim.PrimClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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
}

class PlanBApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}
