package app.abfahrt

import android.content.Context
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.compose
import androidx.glance.appwidget.provideContent
import androidx.test.core.app.ApplicationProvider
import app.abfahrt.data.Line
import app.abfahrt.data.Mode
import app.abfahrt.ui.theme.DarkPalette
import app.abfahrt.ui.theme.LightPalette
import app.abfahrt.widget.DeparturesContent
import app.abfahrt.widget.LanePainter
import app.abfahrt.widget.ShortcutContent
import app.abfahrt.widget.WidgetRow
import app.abfahrt.widget.WidgetState
import app.abfahrt.widget.WidgetStation
import app.abfahrt.widget.WidgetTime
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.core.graphics.createBitmap
import java.time.ZonedDateTime

/** The lanes of the departures widget with every state: live, timetable, cancelled, next hour, beyond the axis, stale. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, qualifiers = "w411dp-h914dp-420dpi")
class WidgetTest(private val theme: String) {
    private val now = ZonedDateTime.parse("2026-12-15T21:42:10+01:00").toEpochSecond()
    private fun t(min: Int, live: Boolean = true, cancelled: Boolean = false) = WidgetTime(now + min * 60, live, cancelled)
    private fun line(name: String, mode: Mode, color: Long, text: Long = 0xFFFFFFFF, replacement: Boolean = false) = Line(1, name, mode, color.toInt(), text.toInt(), 0, replacement)
    private fun row(line: Line, to: String, vararg times: WidgetTime) = WidgetRow(1, "Eberswalder Str.", line, to, times.toList(), times.first { !it.cancelled }.time)

    @Test
    fun lanes() {
        val rows = listOf(
            row(line("U2", Mode.SUBWAY, 0xFFDA421E), "Ruhleben", t(0), t(6), t(11)),
            row(line("M10", Mode.TRAM, 0xFF007B3D), "Turmstr.", t(5, cancelled = true), t(15), t(25, live = false)),
            row(line("S41", Mode.SUBURBAN, 0xFFAD5937), "Ringbahn ↻", t(7, live = false), t(17, live = false), t(27, live = false)),
            row(line("M1", Mode.BUS, 0xFF63B9E9, 0xFF000000, true), "Schönhauser Allee/Bornholmer Str.", t(42, live = false)),
        )
        val p = if (theme == "dark") DarkPalette else LightPalette
        val painter = LanePainter(ApplicationProvider.getApplicationContext(), 368f)
        val parts = listOf(painter.scale(now, p)) + rows.map { painter.lane(it, now, false, p) } + painter.scale(now, p) + rows.map { painter.lane(it, now, true, p) }
        val all = createBitmap(parts[0].width, parts.sumOf { it.height })
        Canvas(all).run {
            drawColor(android.graphics.Color.rgb((p.ground.red * 255).toInt(), (p.ground.green * 255).toInt(), (p.ground.blue * 255).toInt()))
            var y = 0f
            for (b in parts) { drawBitmap(b, 0f, y, null); y += b.height }
        }
        all.captureRoboImage("src/test/screenshots/widget-lanes-$theme.png")
    }

    /** The finished widgets, built by Glance and inflated as a launcher does it. */
    private fun shoot(name: String, width: Int, height: Int, content: @Composable () -> Unit) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        RuntimeEnvironment.setQualifiers(if (theme == "dark") "+night" else "+notnight")
        val widget = object : GlanceAppWidget() {
            override val sizeMode = SizeMode.Exact

            override suspend fun provideGlance(context: Context, id: GlanceId) = provideContent(content)
        }
        val views = runBlocking { widget.compose(context, size = DpSize(width.dp, height.dp)) }
        val px = context.resources.displayMetrics.density
        val (w, h) = (width * px).toInt() to (height * px).toInt()
        val frame = FrameLayout(context)
        frame.addView(views.apply(context, frame), FrameLayout.LayoutParams(w, h))
        frame.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        frame.layout(0, 0, w, h)
        createBitmap(w, h).also { frame.draw(Canvas(it)) }.captureRoboImage("src/test/screenshots/$name-$theme.png")
    }

    private val u2 = line("U2", Mode.SUBWAY, 0xFFDA421E)
    private val s8 = line("S8", Mode.SUBURBAN, 0xFF66AA22)
    private val state = WidgetState(
        listOf(row(u2, "Ruhleben", t(0), t(6), t(11)), row(line("S41", Mode.SUBURBAN, 0xFFAD5937), "Ringbahn ↻", t(7, live = false), t(17, live = false)), row(s8, "Grünau", t(3), t(23))),
        listOf(WidgetStation(1, "Eberswalder Str.", listOf(u2, line("M1", Mode.TRAM, 0xFF63B9E9, 0xFF000000), line("M10", Mode.TRAM, 0xFF007B3D))), WidgetStation(2, "Schönhauser Allee", listOf(s8, u2))),
        now - 20, false, now,
    )

    @Test fun departures() = shoot("widget-departures", 368, 270) { DeparturesContent(state) }

    @Test fun departuresOld() = shoot("widget-departures-old", 368, 270) { DeparturesContent(state.copy(old = true, updatedAt = now - 1300)) }

    @Test fun departuresRefreshing() = shoot("widget-departures-refreshing", 368, 270) { DeparturesContent(state.copy(refreshing = true)) }

    @Test fun departuresFailed() = shoot("widget-departures-failed", 368, 270) { DeparturesContent(state.copy(failed = true)) }

    @Test fun departuresEmpty() = shoot("widget-departures-empty", 368, 270) { DeparturesContent(state.copy(rows = emptyList(), updatedAt = null)) }

    @Test fun shortcut() = shoot("widget-shortcut", 176, 180) { ShortcutContent(state) }

    @Test fun shortcutWide() = shoot("widget-shortcut-wide", 368, 90) { ShortcutContent(state) }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun themes() = listOf("light", "dark")
    }
}
