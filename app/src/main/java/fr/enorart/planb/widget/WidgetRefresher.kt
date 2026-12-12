package fr.enorart.planb.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import fr.enorart.planb.core.config.FileWidgetConfigRepository
import fr.enorart.planb.core.config.JourneyStore
import fr.enorart.planb.core.config.WidgetConfig
import fr.enorart.planb.core.engine.RecentDepartures
import fr.enorart.planb.core.source.DisruptionsSource
import fr.enorart.planb.core.source.LatestData
import fr.enorart.planb.core.source.PassagesSource
import fr.enorart.planb.core.source.RecentDeparturesRepository
import fr.enorart.planb.core.source.fetchDisruptions
import fr.enorart.planb.core.source.fetchSnapshot
import fr.enorart.planb.tracking.TripTrackingController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.Duration

/**
 * Rafraîchit et redessine les widgets posés. Les appels ne partent que si les dernières données ([LatestData]) ne
 * suffisent pas, jamais sans clé ni pendant un suivi (le suivi rafraîchit déjà, ses données suffisent au widget).
 * Chaque conseil affiché est gardé pour le rattrapage (« Déjà en route ? »), comme ceux de l'accueil.
 */
class WidgetRefresher internal constructor(
    private val context: Context,
    private val journeyStore: JourneyStore,
    private val hasKey: () -> Boolean,
    private val passages: PassagesSource,
    private val disruptions: DisruptionsSource,
    private val latest: LatestData,
    private val configs: FileWidgetConfigRepository,
    private val tracking: TripTrackingController,
    private val recentDepartures: RecentDepartures,
    private val recentDeparturesRepository: RecentDeparturesRepository,
    private val clock: Clock,
    private val scope: CoroutineScope,
    private val logic: WidgetLogic,
    private val scheduler: WidgetScheduler,
) {
    private val mutex = Mutex()

    private val _placed = MutableStateFlow<List<WidgetConfig>?>(null)

    /**
     * Widgets posés et leurs réglages, à jour à chaque affichage (null : pas encore connu). L'accueil propose d'en
     * ajouter un s'il n'y en a pas ; la section « Widgets » des Paramètres les liste.
     */
    val placed: StateFlow<List<WidgetConfig>?> = _placed.asStateFlow()

    /**
     * Rafraîchit les widgets. [manual] (↻) : données de moins de 30 s réutilisées (anti-rebond), sinon 60 s.
     * [onlyActive] : seulement les widgets dans une plage de rafraîchissement automatique (réveil programmé).
     */
    suspend fun refresh(manual: Boolean, onlyActive: Boolean = false) = mutex.withLock {
        val widgets = placedWidgets()
        if (widgets.isEmpty()) return@withLock
        val now = clock.instant()
        val journeys = journeyStore.journeys.value ?: journeyStore.load()
        val targets = if (onlyActive) widgets.values.filter { logic.isActive(it, now) } else widgets.values.toList()
        if (hasKey() && tracking.state.value == null) {
            val maxAge = if (manual) MANUAL_MIN_INTERVAL else MAX_AGE
            logic.fetchNeeded(targets, journeys, latest, now, maxAge)?.let { request ->
                setLoading(widgets.keys, true)
                coroutineScope {
                    val traffic = async { disruptions.fetchDisruptions(request.lineRefs, clock) }
                    val fresh = passages.fetchSnapshot(request.stopRefs, clock)
                    latest.update(fresh, traffic.await())
                }
            }
        }
        render(widgets)
    }

    /** Redessine les widgets avec les dernières données, sans appel (accueil recalculé, suivi mis à jour). */
    fun renderAll() {
        scope.launch { render() }
    }

    /** Comme [renderAll], en attendant la fin (réveil, démarrage du téléphone, réglages modifiés). */
    suspend fun render() = mutex.withLock { render(placedWidgets()) }

    /** Réglages des widgets posés (par défaut pour ceux qui n'en ont pas). */
    suspend fun placedConfigs(): List<WidgetConfig> = placedWidgets().values.toList()

    /** Enregistre les réglages d'un widget, puis le met à jour (1 rafraîchissement si son déplacement change). */
    fun save(config: WidgetConfig) {
        scope.launch {
            configs.save(config)
            refresh(manual = false)
        }
    }

    /** Widgets supprimés : leurs réglages sont oubliés, les réveils reprogrammés (aucun s'il n'en reste pas). */
    suspend fun forget(deleted: Set<Int>) = mutex.withLock {
        val widgets = placedWidgets().filterValues { it.widgetId !in deleted }
        configs.retain(widgets.values.map { it.widgetId }.toSet())
        render(widgets)
    }

    /** Widgets posés et leurs réglages (par défaut s'ils n'en ont pas). */
    private suspend fun placedWidgets(): Map<GlanceId, WidgetConfig> {
        val manager = GlanceAppWidgetManager(context)
        return manager.getGlanceIds(PlanBWidget::class.java).associateWith { configs.get(manager.getAppWidgetId(it)) }
    }

    private suspend fun render(widgets: Map<GlanceId, WidgetConfig>) {
        _placed.value = widgets.values.toList()
        if (widgets.isEmpty()) {
            scheduler.cancelAll()
            return
        }
        val now = clock.instant()
        val journeys = journeyStore.journeys.value ?: journeyStore.load()
        val rendered = logic.render(widgets.values.toList(), journeys, hasKey(), tracking.state.value?.status, latest, now)
        for ((id, config) in widgets) {
            val content = rendered.contents[config.widgetId]
            updateAppWidgetState(context, id) { prefs ->
                if (content != null) prefs[PlanBWidget.CONTENT] = WidgetContentCodec.encode(content)
                prefs[PlanBWidget.LOADING] = false
            }
            PlanBWidget().update(context, id)
        }
        // Rattrapage : chaque conseil affiché est gardé (fichier partagé avec l'accueil).
        if (rendered.advices.isNotEmpty()) {
            var history = recentDeparturesRepository.load()
            for ((journey, advice) in rendered.advices) history = recentDepartures.record(history, journey.id, advice.plans, now)
            recentDeparturesRepository.save(history)
        }
        // Prochain créneau automatique, et redessin à l'heure du premier départ affiché.
        val nextDeparture = rendered.contents.values.filterIsInstance<WidgetContent.Departure>()
            .mapNotNull { it.best?.leaveAt }.filter { it > now }.minOrNull()
        scheduler.reschedule(widgets.values.toList(), nextDeparture)
    }

    private suspend fun setLoading(ids: Set<GlanceId>, loading: Boolean) {
        for (id in ids) {
            updateAppWidgetState(context, id) { it[PlanBWidget.LOADING] = loading }
            PlanBWidget().update(context, id)
        }
    }

    private companion object {
        val MAX_AGE: Duration = Duration.ofSeconds(60)
        val MANUAL_MIN_INTERVAL: Duration = Duration.ofSeconds(30)
    }
}
