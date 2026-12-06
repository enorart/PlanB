package fr.enorart.planb.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import fr.enorart.planb.core.config.WidgetConfig
import fr.enorart.planb.core.engine.WidgetSchedule
import java.time.Clock
import java.time.Instant

/**
 * Réveils des widgets, sans permission particulière (alarmes inexactes, pas de `SCHEDULE_EXACT_ALARM`) :
 * - rafraîchissement automatique : prochain créneau des plages des widgets posés ([WidgetSchedule.nextRefresh]),
 *   autorisé en veille (`setAndAllowWhileIdle`) ; aucun widget en mode automatique = aucun réveil ;
 * - redessin à l'heure du départ affiché (sans réveiller le téléphone ni appeler l'API) : le compte à rebours ne
 *   devient jamais négatif, le widget passe au départ suivant.
 * Une seule alarme de chaque sorte pour tous les widgets.
 */
class WidgetScheduler(private val context: Context, private val schedule: WidgetSchedule, private val clock: Clock) {

    private val alarms get() = context.getSystemService(AlarmManager::class.java)

    /** Reprogramme les deux réveils pour les widgets [configs] (posés) et le prochain départ affiché. */
    fun reschedule(configs: List<WidgetConfig>, nextDeparture: Instant?) {
        val now = clock.instant()
        val refresh = schedule.nextRefresh(configs, now)
        if (refresh != null) {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, refresh.toEpochMilli(), intent(ACTION_REFRESH))
        } else {
            alarms.cancel(intent(ACTION_REFRESH))
        }
        if (nextDeparture != null && nextDeparture > now) {
            alarms.set(AlarmManager.RTC, nextDeparture.toEpochMilli(), intent(ACTION_RENDER))
        } else {
            alarms.cancel(intent(ACTION_RENDER))
        }
    }

    /** Plus aucun widget : plus aucun réveil. */
    fun cancelAll() {
        alarms.cancel(intent(ACTION_REFRESH))
        alarms.cancel(intent(ACTION_RENDER))
    }

    private fun intent(action: String): PendingIntent = PendingIntent.getBroadcast(
        context, action.hashCode(),
        Intent(context, WidgetAlarmReceiver::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    internal companion object {
        const val ACTION_REFRESH = "fr.enorart.planb.widget.REFRESH"
        const val ACTION_RENDER = "fr.enorart.planb.widget.RENDER"
    }
}

/** Réveil d'un widget : rafraîchissement d'une plage automatique, ou redessin à l'heure du départ. */
class WidgetAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            WidgetScheduler.ACTION_REFRESH -> runAsync(context) { it.widgets.refresh(manual = false, onlyActive = true) }
            WidgetScheduler.ACTION_RENDER -> runAsync(context) { it.widgets.render() }
        }
    }
}

/** Les alarmes sont effacées au redémarrage du téléphone (et par prudence à la mise à jour de l'app) : reprogrammées. */
class WidgetBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            runAsync(context) { it.widgets.render() }
        }
    }
}
