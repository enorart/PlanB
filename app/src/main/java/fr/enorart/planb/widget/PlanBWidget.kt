package fr.enorart.planb.widget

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
import androidx.glance.color.ColorProvider
import androidx.compose.ui.graphics.Color
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.layout.height
import fr.enorart.planb.core.model.LineVisuals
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
import fr.enorart.planb.MainActivity
import fr.enorart.planb.PlanBApplication
import fr.enorart.planb.R
import fr.enorart.planb.ui.hhmm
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

    override val sizeMode = SizeMode.Responsive(setOf(COMPACT, COMPACT_TALL, MEDIUM, LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        // Logos des lignes (images dessinées depuis le cache, voir LineBitmaps).
        val visuals = (context.applicationContext as PlanBApplication).container.lineVisualsNow()
        provideContent {
            val prefs = currentState<Preferences>()
            val content = prefs[CONTENT]?.let(WidgetContentCodec::decode) ?: emptyContent()
            GlanceTheme {
                WidgetBody(context, content, loading = prefs[LOADING] == true, now = Instant.now(), visuals = visuals)
            }
        }
    }

    companion object {
        val COMPACT = DpSize(160.dp, 56.dp)
        /** Étroit mais plus haut (2 × 1 sur certains écrans) : une ligne de plus pour le suivi. */
        val COMPACT_TALL = DpSize(160.dp, 96.dp)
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
private fun WidgetBody(context: Context, content: WidgetContent, loading: Boolean, now: Instant, visuals: LineVisuals) {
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
            is WidgetContent.Tracking -> TrackingBody(context, content, size, visuals)
            is WidgetContent.Departure -> DepartureBody(context, content, loading, now, size, visuals)
        }
    }
}

@Composable
private fun DepartureBody(context: Context, content: WidgetContent.Departure, loading: Boolean, now: Instant, size: DpSize, visuals: LineVisuals) {
    val stale = content.isStale(now)
    val best = content.best
    Column(GlanceModifier.fillMaxSize()) {
        Header(content.journeyLabel, dataLine(content, now, stale), loading)
        if (best == null) {
            Text(content.problem ?: content.error ?: "Aucun départ trouvé.", style = secondary(), maxLines = 3)
            return@Column
        }
        // « Partir à 08:12 · dans 4:12 » ; widget étroit : le compte à rebours passe dessous (s'il y a la hauteur).
        val narrow = size.width < MEDIUM.width
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Partir à ", style = primaryLine(), maxLines = 1)
            Text(
                best.leaveAt.hhmm(),
                style = TextStyle(
                    color = if (stale) GlanceTheme.colors.onSurfaceVariant else GlanceTheme.colors.onSurface,
                    fontSize = if (size.height < MEDIUM_HEIGHT) 26.sp else 32.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
            if (!narrow) {
                Spacer(GlanceModifier.width(8.dp))
                Countdown(context, best.leaveAt, now)
            }
        }
        if (narrow && size.height >= COMPACT_TALL.height) Countdown(context, best.leaveAt, now)
        // « Arrivée 08:41 · [13] › [14] » : logos des lignes, ou le nom de l'option si elle a été renommée.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Arrivée ${best.arrival.hhmm()} · ", style = primaryLine(), maxLines = 1)
            OptionLines(context, visuals, best.lines, best.name, primaryLine(), LOGO_DP)
        }
        // Glance : 10 éléments au plus par colonne, d'où les sous-colonnes.
        if (size.height >= MEDIUM_HEIGHT) Details(best)
        if (size.height >= LARGE_HEIGHT && content.others.isNotEmpty()) Others(context, content.others, visuals)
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
private fun Others(context: Context, others: List<OtherOption>, visuals: LineVisuals) {
    Column(GlanceModifier.padding(top = 6.dp)) {
        Text("Autres options", style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 12.sp, fontWeight = FontWeight.Medium))
        others.forEach { other ->
            Row(GlanceModifier.fillMaxWidth()) {
                Row(GlanceModifier.defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                    OptionLines(context, visuals, other.lines, other.name, secondary(), SMALL_LOGO_DP)
                }
                Text("${other.leaveAt.hhmm()} → ${other.arrival.hhmm()}", style = secondary(), maxLines = 1)
            }
        }
    }
}

@Composable
private fun TrackingBody(context: Context, content: WidgetContent.Tracking, size: DpSize, visuals: LineVisuals) {
    val arrival = content.arrival ?: return LegacyTrackingBody(context, content, size, visuals)
    val big = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = if (size.height < MEDIUM_HEIGHT) 24.sp else 30.sp, fontWeight = FontWeight.Bold)
    Column(GlanceModifier.fillMaxSize()) {
        // 1. Le trajet suivi (logos) et le retard, en couleur : vert à l'heure ou en avance, orange en retard.
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(GlanceModifier.defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                OptionLines(context, visuals, content.lines, content.optionName, secondary(), SMALL_LOGO_DP)
            }
            Text(
                content.delay,
                style = TextStyle(color = if (content.late) LATE else ON_TIME, fontSize = 13.sp, fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
        }
        // 2. Quand partir (compte à rebours) et quand on arrive ; une fois parti, l'arrivée en gros. Widget étroit :
        // l'arrivée passe avant le compte à rebours (sur sa propre ligne s'il y a la hauteur).
        val leaveAt = content.leaveAt
        val narrow = size.width < MEDIUM.width
        val tall = size.height >= COMPACT_TALL.height
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            when {
                leaveAt == null -> {
                    Text("Arrivée ", style = primaryLine(), maxLines = 1)
                    Text(arrival.hhmm(), style = big, maxLines = 1)
                }
                !narrow -> {
                    Text("Partir à ", style = primaryLine(), maxLines = 1)
                    Text(leaveAt.hhmm(), style = big, maxLines = 1)
                    Spacer(GlanceModifier.width(6.dp))
                    Countdown(context, leaveAt, Instant.now())
                    Spacer(GlanceModifier.defaultWeight())
                    Text("→ ${arrival.hhmm()}", style = primaryLine(), maxLines = 1)
                }
                tall -> {
                    Text("Partir à ", style = primaryLine(), maxLines = 1)
                    Text(leaveAt.hhmm(), style = big, maxLines = 1)
                }
                else -> {
                    // Étroit et court : tout sur une ligne, en plus petit.
                    Text("Partir à ", style = secondary(), maxLines = 1)
                    Text(leaveAt.hhmm(), style = big.copy(fontSize = 20.sp), maxLines = 1)
                    Spacer(GlanceModifier.defaultWeight())
                    Text("→${arrival.hhmm()}", style = secondary(), maxLines = 1)
                }
            }
        }
        // Étroit et haut : compte à rebours et arrivée sur la ligne suivante.
        if (leaveAt != null && narrow && tall) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Countdown(context, leaveAt, Instant.now())
                Text(" · Arrivée ${arrival.hhmm()}", style = primaryLine(), maxLines = 1)
            }
        }
        // 3. Plus grand : le problème du suivi d'abord ; puis chaque train avec son heure et son Plan B juste dessous
        // (jamais à côté de « Ensuite », pour ne pas les confondre).
        if (size.height >= MEDIUM_HEIGHT) {
            val large = size.height >= LARGE_HEIGHT
            val strong = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Column(GlanceModifier.padding(top = 2.dp)) {
                content.problem?.let { Text(it, style = TextStyle(color = GlanceTheme.colors.error, fontSize = 13.sp, fontWeight = FontWeight.Medium), maxLines = 2) }
                val train = content.train
                if (train == null || content.trainIsNext) {
                    // À bord (ou rien à prendre) : l'action, ex. « Descends à Gare du Nord · à 18:31 ».
                    Text(listOfNotNull(content.action, content.actionDetail?.takeIf { content.trainIsNext }?.substringBefore(" · puis")).joinToString(" · "), style = strong, maxLines = 1)
                }
                if (train != null) {
                    TrainRow(context, visuals, train, if (content.trainIsNext) "Ensuite" else null, strong)
                    content.planB?.let { Text(it, style = secondary(), maxLines = 1, modifier = GlanceModifier.padding(start = 4.dp)) }
                }
                if (!content.trainIsNext) {
                    content.alight?.let { Text(it, style = secondary(), maxLines = 1) }
                    if (large) content.then?.let { Text(it, style = secondary(), maxLines = 1) }
                }
            }
        }
    }
}

/** « [H] 18:02 · Taverny · voie 2 » (« Ensuite · [E] 18:36 · voie 44 » pour la correspondance). */
@Composable
private fun TrainRow(context: Context, visuals: LineVisuals, train: WidgetTrain, prefix: String?, style: TextStyle) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        prefix?.let { Text("$it · ", style = style, maxLines = 1) }
        Image(
            ImageProvider(LineBitmaps.of(context, visuals, train.line.ref, train.line.label, SMALL_LOGO_DP)),
            contentDescription = "Ligne ${train.line.label}",
            modifier = GlanceModifier.height(SMALL_LOGO_DP.dp),
        )
        Text(" ${if (train.estimated) "≤ " else ""}${train.departure.hhmm()}", style = style, maxLines = 1)
        train.where?.let { Text(" · $it", style = secondary(), maxLines = 1) }
    }
}

/** Contenu enregistré avant cette version (sans heures) : ancien affichage, jusqu'au prochain calcul. */
@Composable
private fun LegacyTrackingBody(context: Context, content: WidgetContent.Tracking, size: DpSize, visuals: LineVisuals) {
    Column(GlanceModifier.fillMaxSize()) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Trajet en cours · ", style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 13.sp, fontWeight = FontWeight.Medium), maxLines = 1)
            Row(GlanceModifier.defaultWeight()) { OptionLines(context, visuals, content.lines, content.optionName, secondary(), SMALL_LOGO_DP) }
        }
        Text(content.title, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 18.sp, fontWeight = FontWeight.Bold), maxLines = 1)
        Text(content.phase, style = primaryLine(), maxLines = if (size.height < MEDIUM_HEIGHT) 1 else 2)
    }
}

/** Couleurs du retard (mêmes valeurs que les couleurs de statut de l'application, clair / sombre). */
private val ON_TIME = ColorProvider(day = Color(0xFF1B6E2A), night = Color(0xFF8BD69A))
private val LATE = ColorProvider(day = Color(0xFF9A4A00), night = Color(0xFFFFB870))

@Composable
private fun MessageBody(content: WidgetContent.Message, loading: Boolean) {
    Column(GlanceModifier.fillMaxSize()) {
        Header(content.title, null, loading)
        Text(content.text, style = primaryLine(), maxLines = 3)
    }
}

/**
 * Logos des lignes d'une option, séparés par « › » (images : voir [LineBitmaps]) ; sans lignes (option renommée),
 * son nom. Glance : 10 éléments au plus par rangée, soit 5 lignes au plus.
 */
@Composable
private fun OptionLines(context: Context, visuals: LineVisuals, lines: List<WidgetLine>, name: String, style: TextStyle, heightDp: Int) {
    if (lines.isEmpty()) {
        Text(name, style = style, maxLines = 1)
        return
    }
    lines.take(5).forEachIndexed { index, line ->
        if (index > 0) Text(" › ", style = style, maxLines = 1)
        Image(
            ImageProvider(LineBitmaps.of(context, visuals, line.ref, line.label, heightDp)),
            contentDescription = "Ligne ${line.label}",
            modifier = GlanceModifier.height(heightDp.dp),
        )
    }
}

/** Hauteur des logos : ligne d'arrivée, et lignes plus petites (autres options, suivi). */
private const val LOGO_DP = 18
private const val SMALL_LOGO_DP = 15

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
private val MEDIUM = PlanBWidget.MEDIUM
private val COMPACT_TALL = PlanBWidget.COMPACT_TALL
