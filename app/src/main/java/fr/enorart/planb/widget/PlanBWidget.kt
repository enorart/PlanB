package fr.enorart.planb.widget

import android.content.Context
import android.os.SystemClock
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.annotation.ColorRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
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
import androidx.glance.unit.ColorProvider
import fr.enorart.planb.MainActivity
import fr.enorart.planb.PlanBApplication
import fr.enorart.planb.R
import fr.enorart.planb.core.model.LineVisuals
import fr.enorart.planb.designsystem.widget.PlanBWidgetTokens
import fr.enorart.planb.ui.LARGE_FONT_SCALE
import fr.enorart.planb.ui.hhmm
import java.time.Duration
import java.time.Instant
import fr.enorart.planb.designsystem.R as DsR

/**
 * Widget d'écran d'accueil : quand partir, et par quelle option. La disposition suit la taille en cellules
 * (hauteur × largeur, voir [WidgetLayout]) :
 * - 1×2 : l'heure de départ et les lignes de l'option conseillée ;
 * - 1×3 : en plus le compte à rebours et l'arrivée ;
 * - 2×3 : en plus la durée, son détail, les correspondances, le Plan B et l'info trafic ;
 * - 3×3 : en plus les autres options.
 * Le contenu ([WidgetContent]) est calculé par [WidgetRefresher] et enregistré avec le widget. Couleurs et tailles :
 * design system (`@color/planb_*`, [PlanBWidgetTokens]), police système.
 */
class PlanBWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Responsive(WidgetLayout.entries.map { it.minSize }.toSet())

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        // Logos des lignes (images dessinées depuis le cache, voir LineBitmaps).
        val visuals = (context.applicationContext as PlanBApplication).container.lineVisualsNow()
        provideContent {
            val prefs = currentState<Preferences>()
            val content = prefs[CONTENT]?.let(WidgetContentCodec::decode) ?: emptyContent()
            WidgetBody(context, content, loading = prefs[LOADING] == true, now = Instant.now(), visuals = visuals)
        }
    }

    companion object {
        /** Contenu ([WidgetContentCodec]) et « mise à jour en cours », enregistrés avec chaque widget. */
        val CONTENT = stringPreferencesKey("content")
        val LOADING = booleanPreferencesKey("loading")
    }
}

/** Plus petite taille (dp) de chaque disposition, aux seuils de [widgetCells] : Glance prend la plus grande qui tient. */
private val WidgetLayout.minSize: DpSize
    get() = DpSize(
        if (columns >= 3) THREE_COLUMNS_DP.dp else MIN_WIDTH_DP.dp,
        when (rows) {
            1 -> MIN_HEIGHT_DP.dp
            2 -> TWO_ROWS_DP.dp
            else -> THREE_ROWS_DP.dp
        },
    )

/** ↻ : rafraîchit tous les widgets (une gare n'est interrogée qu'une fois, anti-rebond : LatestData.MANUAL_REFRESH_MIN_INTERVAL). */
class RefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        (context.applicationContext as PlanBApplication).container.widgets.refresh(manual = true)
    }
}

@Composable
private fun WidgetBody(context: Context, content: WidgetContent, loading: Boolean, now: Instant, visuals: LineVisuals) {
    val size = LocalSize.current
    val fontScale = LocalContext.current.resources.configuration.fontScale
    val cells = widgetCells(size.width.value, size.height.value)
    val layout = widgetLayout(cells, fontScale)
    // Grande police : « dans 6:59 · Arrivée 08:41 » ne tient plus sur une ligne. Sur la rangée gagnée (police agrandie,
    // disposition d'une rangée de moins), les deux passent l'un sous l'autre ; sinon le compte à rebours disparaît.
    val split = when {
        fontScale <= LARGE_FONT_SCALE -> CountdownLine.SHARED
        cells.rows > layout.rows -> CountdownLine.STACKED
        else -> CountdownLine.ARRIVAL_ONLY
    }
    val journeyId = (content as? WidgetContent.Departure)?.journeyId
    Box(
        GlanceModifier.fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(PlanBWidgetTokens.radius)
            .background(color(DsR.color.planb_surface))
            .padding(horizontal = PlanBWidgetTokens.paddingHorizontal, vertical = PlanBWidgetTokens.paddingVertical)
            .clickable(actionStartActivity(MainActivity.openIntent(context, journeyId))),
    ) {
        when (content) {
            is WidgetContent.Message -> MessageBody(content, loading, layout)
            is WidgetContent.Tracking -> TrackingBody(context, content, layout, split, visuals)
            is WidgetContent.Departure -> DepartureBody(context, content, loading, now, layout, split, visuals)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Départ conseillé
// ---------------------------------------------------------------------------------------------

@Composable
private fun DepartureBody(context: Context, content: WidgetContent.Departure, loading: Boolean, now: Instant, layout: WidgetLayout, split: CountdownLine, visuals: LineVisuals) {
    val stale = content.isStale(now)
    val best = content.best
    Column(GlanceModifier.fillMaxSize()) {
        if (best == null) {
            Header(content.journeyLabel, dataLine(content, now, stale).takeIf { layout.wide }, loading)
            Text(content.problem ?: content.error ?: "Aucun départ trouvé.", style = captionStyle(), maxLines = if (layout.rows == 1) 2 else 4)
            return@Column
        }
        val time = timeStyle(layout, muted = stale)
        if (!layout.wide) {
            // 2 colonnes : « Aller », l'heure en gros, puis les lignes (et, sur 2 rangées, compte à rebours et arrivée).
            Header(content.journeyLabel, null, loading)
            Text(best.leaveAt.hhmm(), style = time, maxLines = 1)
            if (layout.rows >= 2) {
                CountdownRow(context, best.leaveAt, now)
                Text("Arrivée ${best.arrival.hhmm()}", style = bodyStyle(), maxLines = 1)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OptionLines(context, visuals, best.lines, best.name, bodyStyle(), PlanBWidgetTokens.logo)
            }
            return@Column
        }
        // 3 colonnes : « Aller · [lignes] · 08:01 ↻ » ; « Partir à 08:12 » ; « dans 6:59 · Arrivée 08:41 ».
        Header(content.journeyLabel, dataLine(content, now, stale), loading) {
            OptionLines(context, visuals, best.lines, best.name, captionStyle(), PlanBWidgetTokens.logoSmall)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Partir à ", style = bodyStyle(), maxLines = 1)
            Text(best.leaveAt.hhmm(), style = time, maxLines = 1)
        }
        CountdownAndArrival(context, best.leaveAt, best.arrival, now, split)
        // Glance : 10 éléments au plus par colonne, d'où les sous-colonnes.
        if (layout.rows >= 2) Details(best)
        val others = content.others.take(if (layout.rows >= 3) 3 else 1)
        if (layout.rows >= 2 && others.isNotEmpty()) Others(context, others, visuals)
    }
}

/** 2 rangées : durée et correspondances, détail, Plan B, info trafic. */
@Composable
private fun Details(best: BestOption) {
    Column(GlanceModifier.padding(top = PlanBWidgetTokens.gapBlock)) {
        Text("${best.duration} · ${best.changes}", style = captionStyle(), maxLines = 1)
        Text(best.breakdown, style = captionStyle(), maxLines = 1)
        best.planB?.let { Text(it, style = captionStyle(), maxLines = 1) }
        if (best.alert) Text("⚠ Info trafic sur cette option", style = captionStyle(DsR.color.planb_warning, bold = true), maxLines = 1)
    }
}

/** Autres options possibles (une sur 2 rangées, trois sur 3 rangées). */
@Composable
private fun Others(context: Context, others: List<OtherOption>, visuals: LineVisuals) {
    Column(GlanceModifier.padding(top = PlanBWidgetTokens.gapBlock)) {
        Text("Autres options", style = titleStyle(), maxLines = 1)
        others.forEach { other ->
            Row(GlanceModifier.fillMaxWidth().padding(top = PlanBWidgetTokens.gapLine), verticalAlignment = Alignment.CenterVertically) {
                Row(GlanceModifier.defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                    OptionLines(context, visuals, other.lines, other.name, captionStyle(), PlanBWidgetTokens.logoSmall)
                }
                Text("${other.leaveAt.hhmm()} → ${other.arrival.hhmm()}", style = captionStyle(), maxLines = 1)
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Trajet suivi
// ---------------------------------------------------------------------------------------------

@Composable
private fun TrackingBody(context: Context, content: WidgetContent.Tracking, layout: WidgetLayout, split: CountdownLine, visuals: LineVisuals) {
    val arrival = content.arrival ?: return LegacyTrackingBody(context, content, layout, visuals)
    val leaveAt = content.leaveAt
    val time = timeStyle(layout)
    val now = Instant.now()
    Column(GlanceModifier.fillMaxSize()) {
        // 1. Le trajet suivi (logos) et le retard, en couleur : vert à l'heure ou en avance, orange en retard.
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(GlanceModifier.defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                OptionLines(context, visuals, content.lines, content.optionName, captionStyle(), PlanBWidgetTokens.logoSmall)
            }
            Text(
                content.delay,
                style = titleStyle(if (content.late) DsR.color.planb_late else DsR.color.planb_on_time, bold = true),
                maxLines = 1,
            )
        }
        // 2. Tant qu'on n'est pas parti : quand partir, le compte à rebours et l'arrivée ; ensuite, l'arrivée en gros.
        when {
            leaveAt == null -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Arrivée ", style = bodyStyle(), maxLines = 1)
                Text(arrival.hhmm(), style = time, maxLines = 1)
            }
            layout.wide -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Partir à ", style = bodyStyle(), maxLines = 1)
                    Text(leaveAt.hhmm(), style = time, maxLines = 1)
                }
                CountdownAndArrival(context, leaveAt, arrival, now, split)
            }
            else -> {
                Text(leaveAt.hhmm(), style = time, maxLines = 1)
                if (layout.rows >= 2) CountdownRow(context, leaveAt, now)
                Text("Arrivée ${arrival.hhmm()}", style = bodyStyle(), maxLines = 1)
            }
        }
        // 3. Sur 2 rangées : le problème du suivi d'abord ; puis l'action, chaque train avec son heure et son Plan B
        // juste dessous (jamais à côté de « Ensuite », pour ne pas les confondre).
        if (layout.rows >= 2) {
            if (layout.wide) TrackingDetails(context, content, visuals)
            else (content.problem ?: content.action.takeIf { it.isNotEmpty() })?.let {
                Text(it, style = strongStyle(if (content.problem != null) DsR.color.planb_danger else DsR.color.planb_on_surface), maxLines = 2)
            }
        }
    }
}

/** Suivi sur 3 colonnes et 2 rangées ou plus : problème, action, train, Plan B, descente, « Ensuite ». */
@Composable
private fun TrackingDetails(context: Context, content: WidgetContent.Tracking, visuals: LineVisuals) {
    val strong = strongStyle()
    Column(GlanceModifier.padding(top = PlanBWidgetTokens.gapBlock)) {
        content.problem?.let { Text(it, style = strongStyle(DsR.color.planb_danger), maxLines = 2) }
        val train = content.train
        if (train == null || content.trainIsNext) {
            // À bord (ou rien à prendre) : l'action, ex. « Descends à Gare du Nord · à 18:31 ».
            Text(listOfNotNull(content.action, content.actionDetail?.takeIf { content.trainIsNext }?.substringBefore(" · puis")).joinToString(" · "), style = strong, maxLines = 1)
        }
        if (train != null) {
            TrainRow(context, visuals, train, if (content.trainIsNext) "Ensuite" else null, strong)
            content.planB?.let { Text(it, style = captionStyle(), maxLines = 1, modifier = GlanceModifier.padding(start = PlanBWidgetTokens.gapBlock)) }
        }
        if (!content.trainIsNext) {
            content.alight?.let { Text(it, style = captionStyle(), maxLines = 1) }
            content.then?.let { Text(it, style = captionStyle(), maxLines = 1) }
        }
    }
}

/** « [H] 18:02 · Taverny · voie 2 » (« Ensuite · [E] 18:36 · voie 44 » pour la correspondance). */
@Composable
private fun TrainRow(context: Context, visuals: LineVisuals, train: WidgetTrain, prefix: String?, style: TextStyle) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        prefix?.let { Text("$it · ", style = style, maxLines = 1) }
        LineLogo(context, visuals, train.line, PlanBWidgetTokens.logoSmall)
        Text(" ${if (train.estimated) "≤ " else ""}${train.departure.hhmm()}", style = style, maxLines = 1)
        train.where?.let { Text(" · $it", style = captionStyle(), maxLines = 1) }
    }
}

/** Contenu enregistré avant cette version (sans heures) : ancien affichage, jusqu'au prochain calcul. */
@Composable
private fun LegacyTrackingBody(context: Context, content: WidgetContent.Tracking, layout: WidgetLayout, visuals: LineVisuals) {
    Column(GlanceModifier.fillMaxSize()) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Trajet en cours · ", style = titleStyle(), maxLines = 1)
            Row(GlanceModifier.defaultWeight()) {
                OptionLines(context, visuals, content.lines, content.optionName, captionStyle(), PlanBWidgetTokens.logoSmall)
            }
        }
        Text(content.title, style = strongStyle(), maxLines = 1)
        Text(content.phase, style = bodyStyle(), maxLines = if (layout.rows == 1) 1 else 2)
    }
}

// ---------------------------------------------------------------------------------------------
// Message, en-tête, éléments communs
// ---------------------------------------------------------------------------------------------

@Composable
private fun MessageBody(content: WidgetContent.Message, loading: Boolean, layout: WidgetLayout) {
    Column(GlanceModifier.fillMaxSize()) {
        Header(content.title, null, loading)
        Text(content.text, style = bodyStyle(), maxLines = if (layout.rows == 1) 2 else 4)
    }
}

/**
 * Ligne du haut : déplacement, [middle] (lignes de l'option conseillée), heure des données ([detail]), ↻ (ou « … »
 * pendant la mise à jour).
 */
@Composable
private fun Header(title: String, detail: String?, loading: Boolean, middle: (@Composable () -> Unit)? = null) {
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = titleStyle(), maxLines = 1)
        // Le milieu prend la place restante (coupé s'il est trop long) : l'heure des données et ↻ restent visibles.
        Row(GlanceModifier.defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
            middle?.let {
                Text(" · ", style = captionStyle(), maxLines = 1)
                it()
            }
        }
        detail?.let { Text(" $it", style = captionStyle(), maxLines = 1) }
        Spacer(GlanceModifier.width(PlanBWidgetTokens.gapBlock))
        if (loading) {
            Text("…", style = bodyStyle(DsR.color.planb_on_surface_muted))
        } else {
            Image(
                ImageProvider(R.drawable.ic_widget_refresh),
                contentDescription = "Rafraîchir",
                colorFilter = ColorFilter.tint(color(DsR.color.planb_on_surface_muted)),
                modifier = GlanceModifier.size(PlanBWidgetTokens.refreshIcon).clickable(actionRunCallback<RefreshAction>()),
            )
        }
    }
}

/**
 * Logos des lignes d'une option, séparés par « › » (images : voir [LineBitmaps]) ; sans lignes (option renommée),
 * son nom. Glance : 10 éléments au plus par rangée, soit 5 lignes au plus.
 */
@Composable
private fun OptionLines(context: Context, visuals: LineVisuals, lines: List<WidgetLine>, name: String, style: TextStyle, height: Dp) {
    if (lines.isEmpty()) {
        Text(name, style = style, maxLines = 1)
        return
    }
    lines.take(5).forEachIndexed { index, line ->
        if (index > 0) Text(" › ", style = style, maxLines = 1)
        LineLogo(context, visuals, line, height)
    }
}

/**
 * Logo d'une ligne. Tram : barres en couleur et texte en deux images superposées, le texte teint en `planb_on_surface`
 * (comme dans l'application) : noir en clair, clair en sombre, sans redessiner le widget.
 */
@Composable
private fun LineLogo(context: Context, visuals: LineVisuals, line: WidgetLine, height: Dp) {
    val heightDp = height.value.toInt()
    if (!LineBitmaps.hasInk(visuals, line.ref)) {
        Image(
            ImageProvider(LineBitmaps.of(context, visuals, line.ref, line.label, heightDp)),
            contentDescription = "Ligne ${line.label}",
            modifier = GlanceModifier.height(height),
        )
        return
    }
    Box {
        Image(
            ImageProvider(LineBitmaps.of(context, visuals, line.ref, line.label, heightDp, LineBitmaps.Part.COLOR)),
            contentDescription = "Ligne ${line.label}",
            modifier = GlanceModifier.height(height),
        )
        Image(
            ImageProvider(LineBitmaps.of(context, visuals, line.ref, line.label, heightDp, LineBitmaps.Part.INK)),
            contentDescription = null,
            colorFilter = ColorFilter.tint(color(DsR.color.planb_on_surface)),
            modifier = GlanceModifier.height(height),
        )
    }
}

/** Place du compte à rebours et de l'arrivée sur 3 colonnes (voir [CountdownAndArrival]). */
private enum class CountdownLine { SHARED, STACKED, ARRIVAL_ONLY }

/** « dans 6:59 · Arrivée 08:41 » sur une ligne ; en grande police, l'un sous l'autre, ou l'arrivée seule. */
@Composable
private fun CountdownAndArrival(context: Context, leaveAt: Instant, arrival: Instant, now: Instant, split: CountdownLine) {
    when (split) {
        CountdownLine.SHARED -> Row(verticalAlignment = Alignment.CenterVertically) {
            Countdown(context, leaveAt, now)
            Text(" · Arrivée ${arrival.hhmm()}", style = bodyStyle(), maxLines = 1)
        }
        CountdownLine.STACKED -> {
            CountdownRow(context, leaveAt, now)
            Text("Arrivée ${arrival.hhmm()}", style = bodyStyle(), maxLines = 1)
        }
        CountdownLine.ARRIVAL_ONLY -> Text("Arrivée ${arrival.hhmm()}", style = bodyStyle(), maxLines = 1)
    }
}

/** Compte à rebours seul sur sa ligne : dans une rangée, sinon la vue native prend toute la hauteur restante. */
@Composable
private fun CountdownRow(context: Context, leaveAt: Instant, now: Instant) {
    Row(verticalAlignment = Alignment.CenterVertically) { Countdown(context, leaveAt, now) }
}

/**
 * « dans 06:59 » qui défile sans réseau (Chronometer natif). Heure passée : « maintenant » la première minute, puis
 * « départ passé » (le widget est redessiné à l'heure du départ, cf. WidgetScheduler).
 */
@Composable
private fun Countdown(context: Context, leaveAt: Instant, now: Instant) {
    val left = Duration.between(now, leaveAt)
    if (left.isNegative || left.isZero) {
        Text(if (left > Duration.ofMinutes(-1)) "maintenant" else "départ passé · ↻", style = bodyStyle(DsR.color.planb_on_surface_muted), maxLines = 1)
        return
    }
    val views = RemoteViews(context.packageName, R.layout.widget_countdown).apply {
        setChronometer(R.id.countdown, SystemClock.elapsedRealtime() + left.toMillis(), "dans %s", true)
        setChronometerCountDown(R.id.countdown, true)
        setTextViewTextSize(R.id.countdown, TypedValue.COMPLEX_UNIT_SP, PlanBWidgetTokens.Text.body.value)
    }
    AndroidRemoteViews(views)
}

private fun dataLine(content: WidgetContent.Departure, now: Instant, stale: Boolean): String = when {
    content.error != null && content.best == null -> content.error
    stale -> "données de ${content.fetchedAt.hhmm()}"
    else -> content.fetchedAt.hhmm()
}

// Styles du widget : jetons du design system, police système (gras pour l'heure seulement).

private fun color(@ColorRes id: Int) = ColorProvider(id)

/** Heure de départ (ou d'arrivée pendant le suivi) : plus petite sur une rangée ; grisée si les données sont anciennes. */
private fun timeStyle(layout: WidgetLayout, muted: Boolean = false) = TextStyle(
    color = color(if (muted) DsR.color.planb_on_surface_muted else DsR.color.planb_on_surface),
    fontSize = if (layout.rows == 1) PlanBWidgetTokens.Text.timeCompact else PlanBWidgetTokens.Text.time,
    fontWeight = FontWeight.Bold,
)

/** « Aller », « Autres options » (en `link`, jamais orange) ; retard en couleur. */
private fun titleStyle(@ColorRes id: Int = DsR.color.planb_link, bold: Boolean = false) =
    TextStyle(color = color(id), fontSize = PlanBWidgetTokens.Text.title, fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium)

private fun bodyStyle(@ColorRes id: Int = DsR.color.planb_on_surface) = TextStyle(color = color(id), fontSize = PlanBWidgetTokens.Text.body)

/** Action du suivi, train à prendre. */
private fun strongStyle(@ColorRes id: Int = DsR.color.planb_on_surface) =
    TextStyle(color = color(id), fontSize = PlanBWidgetTokens.Text.body, fontWeight = FontWeight.Medium)

private fun captionStyle(@ColorRes id: Int = DsR.color.planb_on_surface_muted, bold: Boolean = false) =
    TextStyle(color = color(id), fontSize = PlanBWidgetTokens.Text.caption, fontWeight = if (bold) FontWeight.Medium else FontWeight.Normal)
