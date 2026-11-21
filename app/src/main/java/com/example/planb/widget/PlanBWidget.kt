package com.example.planb.widget

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.example.planb.MainActivity
import com.example.planb.PlanBApplication
import com.example.planb.R
import com.example.planb.ui.hhmm
import java.time.Duration
import java.time.Instant

/**
 * Widget d'écran d'accueil : quand partir, et par quelle option. Trois tailles ([SizeMode.Responsive]) :
 * - compacte : « Partir à 08:12 », compte à rebours, arrivée et option ;
 * - moyenne : en plus la durée, son détail, les correspondances, le Plan B et l'info trafic ;
 * - grande : en plus les autres options.
 * Le contenu ([WidgetContent]) est calculé par [WidgetRefresher] et enregistré avec le widget.
 */
class PlanBWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Responsive(setOf(COMPACT, MEDIUM, LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val prefs = currentState<Preferences>()
            val content = prefs[CONTENT]?.let(WidgetContentCodec::decode) ?: emptyContent()
            GlanceTheme {
                WidgetBody(context, content, loading = prefs[LOADING] == true, now = Instant.now())
            }
        }
    }

    companion object {
        val COMPACT = DpSize(160.dp, 56.dp)
        val MEDIUM = DpSize(240.dp, 120.dp)
        val LARGE = DpSize(240.dp, 200.dp)

        /** Contenu ([WidgetContentCodec]) et « mise à jour en cours », enregistrés avec chaque widget. */
        val CONTENT = stringPreferencesKey("content")
        val LOADING = booleanPreferencesKey("loading")
    }
}

/** ↻ : rafraîchit tous les widgets (une gare n'est interrogée qu'une fois, anti-rebond de 30 s). */
class RefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        (context.applicationContext as PlanBApplication).container.widgets.refresh(manual = true)
    }
}

@Composable
private fun WidgetBody(context: Context, content: WidgetContent, loading: Boolean, now: Instant) {
    val size = LocalSize.current
    val journeyId = (content as? WidgetContent.Departure)?.journeyId
    Box(
        GlanceModifier.fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(20.dp)
            .background(GlanceTheme.colors.widgetBackground)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .clickable(actionStartActivity(MainActivity.openIntent(context, journeyId))),
    ) {
        when (content) {
            is WidgetContent.Message -> MessageBody(content, loading)
            is WidgetContent.Tracking -> TrackingBody(content, size)
            is WidgetContent.Departure -> DepartureBody(context, content, loading, now, size)
        }
    }
}

@Composable
private fun DepartureBody(context: Context, content: WidgetContent.Departure, loading: Boolean, now: Instant, size: DpSize) {
    val stale = content.isStale(now)
    val best = content.best
    Column(GlanceModifier.fillMaxSize()) {
        Header(content.journeyLabel, dataLine(content, now, stale), loading)
        if (best == null) {
            Text(content.problem ?: content.error ?: "Aucun départ trouvé.", style = secondary(), maxLines = 3)
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                best.leaveAt.hhmm(),
                style = TextStyle(
                    color = if (stale) GlanceTheme.colors.onSurfaceVariant else GlanceTheme.colors.onSurface,
                    fontSize = if (size.height < MEDIUM_HEIGHT) 26.sp else 32.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            Spacer(GlanceModifier.width(8.dp))
            Countdown(context, best.leaveAt, now)
        }
        Text("Arrivée ${best.arrival.hhmm()} · ${best.name}", style = primaryLine(), maxLines = 1)
        // Glance : 10 éléments au plus par colonne, d'où les sous-colonnes.
        if (size.height >= MEDIUM_HEIGHT) Details(best)
        if (size.height >= LARGE_HEIGHT && content.others.isNotEmpty()) Others(content.others)
    }
}

/** Taille moyenne : durée, détail, correspondances, Plan B, info trafic. */
@Composable
private fun Details(best: BestOption) {
    Column(GlanceModifier.padding(top = 4.dp)) {
        Text("${best.duration} · ${best.changes}", style = secondary(), maxLines = 1)
        Text(best.breakdown, style = secondary(), maxLines = 1)
        best.planB?.let { Text(it, style = secondary(), maxLines = 1) }
        if (best.alert) Text("⚠ Info trafic sur cette option", style = TextStyle(color = GlanceTheme.colors.error, fontSize = 12.sp), maxLines = 1)
    }
}

/** Grande taille : autres options possibles. */
@Composable
private fun Others(others: List<OtherOption>) {
    Column(GlanceModifier.padding(top = 6.dp)) {
        Text("Autres options", style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 12.sp, fontWeight = FontWeight.Medium))
        others.forEach { other ->
            Row(GlanceModifier.fillMaxWidth()) {
                Text(other.name, style = secondary(), maxLines = 1, modifier = GlanceModifier.defaultWeight())
                Text("${other.leaveAt.hhmm()} → ${other.arrival.hhmm()}", style = secondary(), maxLines = 1)
            }
        }
    }
}

@Composable
private fun TrackingBody(content: WidgetContent.Tracking, size: DpSize) {
    Column(GlanceModifier.fillMaxSize()) {
        Header("Trajet en cours", content.optionName, loading = false, showRefresh = false)
        Text(
            content.title,
            style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = if (size.height < MEDIUM_HEIGHT) 18.sp else 22.sp, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
        Text(content.phase, style = primaryLine(), maxLines = if (size.height < MEDIUM_HEIGHT) 1 else 2)
        if (size.height >= MEDIUM_HEIGHT) content.next?.let { Text("Prochain train : $it", style = secondary(), maxLines = 1) }
    }
}

@Composable
private fun MessageBody(content: WidgetContent.Message, loading: Boolean) {
    Column(GlanceModifier.fillMaxSize()) {
        Header(content.title, null, loading)
        Text(content.text, style = primaryLine(), maxLines = 3)
    }
}

/** Ligne du haut : déplacement, heure des données, ↻ (ou « … » pendant la mise à jour). */
@Composable
private fun Header(title: String, detail: String?, loading: Boolean, showRefresh: Boolean = true) {
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 13.sp, fontWeight = FontWeight.Medium), maxLines = 1)
        detail?.let {
            Text(" · $it", style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp), maxLines = 1, modifier = GlanceModifier.defaultWeight())
        } ?: Spacer(GlanceModifier.defaultWeight())
        if (showRefresh) {
            if (loading) {
                Text("…", style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 16.sp))
            } else {
                Image(
                    ImageProvider(R.drawable.ic_widget_refresh),
                    contentDescription = "Rafraîchir",
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
                    modifier = GlanceModifier.size(22.dp).clickable(actionRunCallback<RefreshAction>()),
                )
            }
        }
    }
}

/**
 * « dans 06:59 » qui défile sans réseau (Chronometer natif). Heure passée : « maintenant » la première minute, puis
 * « départ passé » (le widget est redessiné à l'heure du départ, cf. WidgetScheduler).
 */
@Composable
private fun Countdown(context: Context, leaveAt: Instant, now: Instant) {
    val left = Duration.between(now, leaveAt)
    if (left.isNegative || left.isZero) {
        Text(if (left > Duration.ofMinutes(-1)) "maintenant" else "départ passé · ↻", style = secondary())
        return
    }
    val views = RemoteViews(context.packageName, R.layout.widget_countdown).apply {
        setChronometer(R.id.countdown, SystemClock.elapsedRealtime() + left.toMillis(), "dans %s", true)
        setChronometerCountDown(R.id.countdown, true)
    }
    AndroidRemoteViews(views)
}

private fun dataLine(content: WidgetContent.Departure, now: Instant, stale: Boolean): String = when {
    content.error != null && content.best == null -> content.error
    stale -> "données de ${content.fetchedAt.hhmm()}"
    else -> content.fetchedAt.hhmm()
}

@Composable
private fun primaryLine() = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp)

@Composable
private fun secondary() = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp)

private val MEDIUM_HEIGHT = PlanBWidget.MEDIUM.height
private val LARGE_HEIGHT = PlanBWidget.LARGE.height
