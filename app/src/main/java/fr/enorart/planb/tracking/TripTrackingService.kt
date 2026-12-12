package fr.enorart.planb.tracking

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import fr.enorart.planb.core.model.ChangeReason
import fr.enorart.planb.PlanBApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Instant

/**
 * Service au premier plan pendant un suivi : garde l'application en vie pour que [TripTrackingController] continue
 * ses rafraîchissements écran éteint, et affiche la notification « Trajet en cours ». Le calcul lui-même reste dans le
 * contrôleur (partagé avec l'écran) ; le service s'arrête quand le suivi se termine.
 *
 * Démarré seulement depuis l'application au premier plan (clic, ouverture de l'app) : Android interdit de démarrer
 * un service au premier plan depuis l'arrière-plan. Non redémarré par le système s'il est tué (START_NOT_STICKY) :
 * le suivi enregistré reprend à la prochaine ouverture.
 */
class TripTrackingService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val controller = (application as PlanBApplication).container.tracking
        if (intent?.action == ACTION_STOP) {
            controller.stop()
            stopSelf()
            return START_NOT_STICKY
        }
        TrackingNotifications.createChannels(this)
        // Toujours passer au premier plan (obligatoire après startForegroundService), même si le suivi vient de finir.
        val state = controller.state.value
        val notification = state?.let { TrackingNotifications.ongoing(this, it, Instant.now()) }
            ?: TrackingNotifications.placeholder(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(TrackingNotifications.ONGOING_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(TrackingNotifications.ONGOING_ID, notification)
        }
        if (state == null) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        if (job == null) {
            job = scope.launch {
                launch {
                    controller.state.collect { s ->
                        if (s == null) {
                            ServiceCompat.stopForeground(this@TripTrackingService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                            stopSelf()
                        } else {
                            TrackingNotifications.notifyOngoing(this@TripTrackingService, s, Instant.now())
                        }
                    }
                }
                launch {
                    // Un changement demandé par l'utilisatrice (« J'ai raté ce train ») n'a pas besoin d'alerte.
                    controller.changes.collect { if (it.reason !in USER_REASONS) TrackingNotifications.notifyChange(this@TripTrackingService, it) }
                }
                launch {
                    // « dans 4 min » : le texte suit l'horloge entre deux rafraîchissements.
                    while (isActive) {
                        delay(30_000)
                        controller.state.value?.let { TrackingNotifications.notifyOngoing(this@TripTrackingService, it, Instant.now()) }
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "fr.enorart.planb.tracking.STOP"

        /** Changements indiqués par l'utilisatrice elle-même : pas d'alerte sonore. */
        private val USER_REASONS = setOf(ChangeReason.MISSED_BY_USER, ChangeReason.TAKEN_EARLIER)

        /** Démarre le service si un suivi est en cours ; sans effet (et sans erreur) si Android le refuse. */
        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, TripTrackingService::class.java))
            } catch (e: IllegalStateException) {
                // Application en arrière-plan (ForegroundServiceStartNotAllowedException) : repris à la prochaine ouverture.
            }
        }
    }
}
