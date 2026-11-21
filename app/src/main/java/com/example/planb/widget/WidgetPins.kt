package com.example.planb.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build

/**
 * Ajout d'un widget depuis l'application (« Ajouter à l'écran d'accueil ») : le lanceur demande confirmation, puis
 * les réglages du nouveau widget s'ouvrent (facultatifs). Tous les lanceurs ne le permettent pas.
 */
internal object WidgetPins {
    private fun provider(context: Context) = ComponentName(context, PlanBWidgetReceiver::class.java)

    fun supported(context: Context): Boolean = AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported

    /** Demande au lanceur de poser un widget ; false si le lanceur ne le permet pas. */
    fun request(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        if (!manager.isRequestPinAppWidgetSupported) return false
        // Le système ajoute l'identifiant du nouveau widget à l'intention : elle doit être modifiable (Android 12+).
        val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val configure = PendingIntent.getActivity(
            context, 0,
            Intent(context, WidgetConfigActivity::class.java),
            mutable or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return manager.requestPinAppWidget(provider(context), null, configure)
    }
}
