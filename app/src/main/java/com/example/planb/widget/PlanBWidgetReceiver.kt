package com.example.planb.widget

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import com.example.planb.AppContainer
import com.example.planb.PlanBApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Point d'entrée Android du widget : pose (premier affichage, 1 rafraîchissement si les données manquent),
 * suppression (réglages oubliés, réveils reprogrammés), restauration d'une sauvegarde (nouveaux identifiants).
 */
class PlanBWidgetReceiver : GlanceAppWidgetReceiver() {

    override val glanceAppWidget: GlanceAppWidget = PlanBWidget()

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        runAsync(context) { it.widgets.refresh(manual = false) }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        runAsync(context) { it.widgets.forget(appWidgetIds.toSet()) }
    }

    override fun onRestored(context: Context, oldWidgetIds: IntArray, newWidgetIds: IntArray) {
        super.onRestored(context, oldWidgetIds, newWidgetIds)
        runAsync(context) { it.widgetConfigs.remap(oldWidgetIds, newWidgetIds) }
    }
}

/**
 * Travail asynchrone depuis un récepteur : `goAsync()` garde le processus en vie le temps du travail (au plus
 * [timeoutMs], sous la limite d'Android pour un récepteur). Null si le récepteur l'a déjà demandé (Glance le fait
 * dans `onUpdate`) : le travail continue, sous la garde de celui de Glance.
 */
internal fun BroadcastReceiver.runAsync(context: Context, timeoutMs: Long = 25_000, work: suspend (AppContainer) -> Unit) {
    val pending: BroadcastReceiver.PendingResult? = goAsync()
    val container = (context.applicationContext as PlanBApplication).container
    CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
        try {
            withTimeoutOrNull(timeoutMs) { work(container) }
        } finally {
            pending?.finish()
        }
    }
}
