package com.example.planb.tracking

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.core.model.TripChange
import com.example.planb.MainActivity
import com.example.planb.R
import java.time.Instant

/**
 * Notifications du suivi :
 * - « Trajet en cours » : permanente et silencieuse, mise à jour à chaque calcul (celle du service au premier plan) ;
 * - « Imprévus du trajet » : sonore, uniquement quand un train est remplacé (supprimé, correspondance ratée).
 */
internal object TrackingNotifications {
    const val ONGOING_ID = 1
    private const val ALERT_ID = 2
    private const val CHANNEL_ONGOING = "tracking"
    private const val CHANNEL_ALERTS = "tracking_alerts"

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ONGOING, "Trajet en cours", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Arrivée prévue et prochaine étape du trajet suivi."
                setShowBadge(false)
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ALERTS, "Imprévus du trajet", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Train supprimé ou correspondance ratée pendant le trajet suivi."
            },
        )
    }

    fun ongoing(context: Context, state: TrackingState, now: Instant): android.app.Notification {
        val status = state.status
        val text = status.notificationText(now)
        return NotificationCompat.Builder(context, CHANNEL_ONGOING)
            .setSmallIcon(R.drawable.ic_notification_train)
            .setContentTitle(status.notificationTitle())
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText("${status.trip.option.name}\n$text"))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openApp(context))
            .addAction(0, "Arrêter le suivi", stopIntent(context))
            .build()
    }

    /** Notification minimale, pour un service démarré alors que le suivi vient de se terminer. */
    fun placeholder(context: Context): android.app.Notification = NotificationCompat.Builder(context, CHANNEL_ONGOING)
        .setSmallIcon(R.drawable.ic_notification_train)
        .setContentTitle("Trajet terminé")
        .setSilent(true)
        .build()

    fun notifyOngoing(context: Context, state: TrackingState, now: Instant) =
        post(context, ONGOING_ID, ongoing(context, state, now))

    fun notifyChange(context: Context, change: TripChange) = post(
        context,
        ALERT_ID,
        NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_notification_train)
            .setContentTitle("Changement de train")
            .setContentText(change.alertText())
            .setStyle(NotificationCompat.BigTextStyle().bigText(change.alertText()))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openApp(context))
            .build(),
    )

    fun cancelAlert(context: Context) = NotificationManagerCompat.from(context).cancel(ALERT_ID)

    /** Notifications autorisées (Android 13+ : permission demandée au premier suivi). */
    fun allowed(context: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun post(context: Context, id: Int, notification: android.app.Notification) {
        if (!allowed(context)) return
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (e: SecurityException) {
            // Permission retirée entre-temps : le suivi continue dans l'application.
        }
    }

    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun stopIntent(context: Context): PendingIntent = PendingIntent.getService(
        context, 1,
        Intent(context, TripTrackingService::class.java).setAction(TripTrackingService.ACTION_STOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
