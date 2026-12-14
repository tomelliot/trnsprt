package app.abfahrt.widget

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionSendBroadcast
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.abfahrt.App
import app.abfahrt.MainActivity
import app.abfahrt.R
import app.abfahrt.data.Line
import app.abfahrt.data.Mode
import app.abfahrt.ui.clockText
import app.abfahrt.ui.ink
import app.abfahrt.ui.theme.DarkPalette
import app.abfahrt.ui.theme.LightPalette
import app.abfahrt.ui.theme.Palette

private fun color(pick: (Palette) -> Color): ColorProvider = ColorProvider(day = pick(LightPalette), night = pick(DarkPalette))

private val Ground = color { it.ground }
private val Surface = color { it.surface }
private val Ink = color { it.ink }
private val Muted = color { it.inkMuted }
private val Warn = color { it.warn }
private val Error = color { it.error }

private suspend fun Context.ready() = (applicationContext as App).graph.widgets.also { if (it.state.value == null) it.state.value = it.load() }

/** The next departures of the favourite directions on a clock axis. */
class DeparturesWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val updater = context.ready()
        provideContent {
            val state by updater.state.collectAsState()
            state?.let { DeparturesContent(it) }
        }
    }
}

@Composable
fun DeparturesContent(s: WidgetState) {
    val size = LocalSize.current
    val context = LocalContext.current
    val rows = s.rows.take(((size.height - 70.dp).value / LanePainter.ROW).toInt().coerceIn(1, 8))
    val lanes = LanePainter(context, size.width.value)
    Column(GlanceModifier.fillMaxSize().background(Ground).cornerRadius(28.dp).padding(top = 8.dp)) {
        if (rows.isEmpty()) {
            Box(GlanceModifier.fillMaxWidth().defaultWeight(), Alignment.Center) { Icon(R.drawable.ic_star_outline, 24, Muted) }
        } else {
            Picture(LanePainter.SCALE, "") { lanes.scale(s.drawnAt, it) }
            for (r in rows) {
                Picture(LanePainter.ROW, lanes.describe(r), GlanceModifier.clickable(actionStartActivity(MainActivity.stationIntent(context, r.stationId)))) { lanes.lane(r, s.drawnAt, s.old, it) }
            }
            Spacer(GlanceModifier.defaultWeight())
        }
        Row(GlanceModifier.fillMaxWidth().height(40.dp).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            val tint = if (s.old) Warn else Muted
            if (s.failed || s.old) {
                if (s.failed) Icon(R.drawable.ic_cloud_off, 16, Error) else Icon(R.drawable.ic_history, 16, tint)
                Spacer(GlanceModifier.width(6.dp))
            }
            Text(s.updatedAt?.let(::clockText) ?: "–", style = style(14, tint, FontWeight.Medium))
            Spacer(GlanceModifier.defaultWeight())
            Box(GlanceModifier.width(56.dp).fillMaxHeight().clickable(actionSendBroadcast(RedrawReceiver.refresh(context)), R.drawable.widget_press).semantics { contentDescription = "refresh" }, Alignment.Center) {
                if (s.refreshing) Spin(if (s.old) { p -> p.warn } else { p -> p.inkMuted }) else Icon(R.drawable.ic_refresh, 20, tint)
            }
        }
    }
}

/** The refresh arrow while it turns. */
@Composable
private fun Spin(tint: (Palette) -> Color) {
    val views = RemoteViews(LocalContext.current.packageName, R.layout.widget_spin)
    views.setColorStateList(R.id.spin, "setIndeterminateTintList", ColorStateList.valueOf(tint(LightPalette).toArgb()), ColorStateList.valueOf(tint(DarkPalette).toArgb()))
    AndroidRemoteViews(views, GlanceModifier.size(20.dp))
}

/** A drawing in both palettes. The launcher picks the one for the current theme, so a theme change needs no redraw. */
@Composable
private fun Picture(height: Int, description: String, modifier: GlanceModifier = GlanceModifier, draw: (Palette) -> Bitmap) {
    val views = RemoteViews(LocalContext.current.packageName, R.layout.widget_picture)
    views.setIcon(R.id.picture, "setImageIcon", android.graphics.drawable.Icon.createWithBitmap(draw(LightPalette)), android.graphics.drawable.Icon.createWithBitmap(draw(DarkPalette)))
    views.setContentDescription(R.id.picture, description)
    AndroidRemoteViews(views, modifier.fillMaxWidth().height(height.dp))
}

/** Favourite stations as buttons. */
class ShortcutWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val updater = context.ready()
        provideContent {
            val state by updater.state.collectAsState()
            state?.let { ShortcutContent(it) }
        }
    }
}

@Composable
fun ShortcutContent(s: WidgetState) {
    val size: DpSize = LocalSize.current
    val columns = if (size.width >= 260.dp) 2 else 1
    val rows = ((size.height - 8.dp).value / 64).toInt().coerceAtLeast(1)
    val stations = s.stations.take(columns * rows)
    val badges = (((size.width.value - 8) / columns - 32) / 37).toInt().coerceAtLeast(1)
    Column(GlanceModifier.fillMaxSize().background(Ground).cornerRadius(28.dp).padding(4.dp)) {
        if (stations.isEmpty()) Box(GlanceModifier.fillMaxSize(), Alignment.Center) { Icon(R.drawable.ic_star_outline, 24, Muted) }
        for (pair in stations.chunked(columns)) {
            Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                for (st in pair) StationButton(st, badges, GlanceModifier.defaultWeight())
                if (pair.size < columns) Spacer(GlanceModifier.defaultWeight())
            }
        }
    }
}

@Composable
private fun StationButton(s: WidgetStation, badges: Int, modifier: GlanceModifier) {
    Box(modifier.fillMaxHeight().padding(4.dp)) {
        Column(
            GlanceModifier.fillMaxSize().background(Surface).cornerRadius(20.dp).padding(horizontal = 12.dp).clickable(actionStartActivity(MainActivity.stationIntent(LocalContext.current, s.id))),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(s.name, style = style(14, Ink, FontWeight.Medium), maxLines = 1)
            Spacer(GlanceModifier.height(4.dp))
            Row {
                for (line in s.lines.take(badges)) {
                    WidgetBadge(line, 33, 22, 13)
                    Spacer(GlanceModifier.width(4.dp))
                }
            }
        }
    }
}

@Composable
private fun WidgetBadge(line: Line, width: Int, height: Int, text: Int) {
    Box(GlanceModifier.width(width.dp).height(height.dp).background(Color(line.color)).cornerRadius(if (line.mode == Mode.SUBURBAN) (height / 2).dp else 5.dp), Alignment.Center) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (line.replacement) Icon(R.drawable.ic_directions_bus, 12, ColorProvider(line.ink))
            Text(line.name, style = style(text, ColorProvider(line.ink), FontWeight.Bold), maxLines = 1)
        }
    }
}

@Composable
private fun Icon(id: Int, size: Int, tint: ColorProvider) = Image(ImageProvider(id), null, GlanceModifier.size(size.dp), colorFilter = ColorFilter.tint(tint))

private fun style(size: Int, color: ColorProvider, weight: FontWeight = FontWeight.Normal) = TextStyle(color, size.sp, weight)

/** Both receivers draw at once and then fetch real-time data. */
abstract class WidgetReceiver(widget: GlanceAppWidget) : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = widget

    override fun onUpdate(context: Context, manager: android.appwidget.AppWidgetManager, ids: IntArray) {
        super.onUpdate(context, manager, ids)
        context.sendBroadcast(android.content.Intent(context, RedrawReceiver::class.java))
    }
}

class DeparturesWidgetReceiver : WidgetReceiver(DeparturesWidget())

class ShortcutWidgetReceiver : WidgetReceiver(ShortcutWidget())
