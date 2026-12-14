package app.abfahrt.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import app.abfahrt.map.MapStyle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.abfahrt.Freshness
import app.abfahrt.Lane
import app.abfahrt.R
import app.abfahrt.data.Line
import app.abfahrt.data.LineDirection
import app.abfahrt.data.Mode
import app.abfahrt.realtime.Departure
import app.abfahrt.ui.theme.LocalPalette
import app.abfahrt.ui.theme.Sizes
import app.abfahrt.ui.theme.Space
import app.abfahrt.ui.theme.Type
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

/** Tuesday, 15 December 2026, 17:32:10 in Berlin. The samples stand still at this time. */
private const val NOW = 1_797_352_330L

private val U7 = LineDirection(1, 0, Line(1, "U7", Mode.SUBWAY, 0xFF009BD5.toInt(), 0xFFFFFFFF.toInt(), 0, false), "Rudow", "rudow", emptySet())
private val M10 = Line(2, "M10", Mode.BUS, 0xFF007B3D.toInt(), 0xFFFFFFFF.toInt(), 0, true)

private fun lane(vararg departures: Departure) = Lane(U7, departures.toList().toImmutableList())

private fun departure(minutes: Int, late: Int = 0, live: Boolean = true, cancelled: Boolean = false, terminus: String? = null, seconds: Int = 20): Departure {
    val time = NOW + minutes * 60 + seconds
    return Departure(time, U7.id, time - late * 60, if (live && !cancelled) time else null, cancelled, terminus, null, false)
}

private val Example = persistentListOf(lane(departure(4), departure(12, late = 3), departure(20), departure(28, live = false)))

/**
 * What every mark means: first one lane as it looks on Home, then each mark alone, grouped by where it appears. The
 * samples use the drawing code of the other screens, so they cannot get out of step.
 */
@Composable
fun LegendScreen(onBack: () -> Unit) {
    val p = LocalPalette.current
    val tools = rememberTimelineTools()
    val clock = remember { mutableLongStateOf(NOW) }

    @Composable
    fun Bubble(name: String, detail: String, vararg departures: Departure) = Entry(name, detail) {
        Timeline(remember { lane(*departures) }, clock, tools, Modifier.offset(y = AxisFromBottom - Sizes.lane / 2), alone = true)
    }
    Column(Modifier.fillMaxSize().background(p.ground).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = Space.xs, end = Space.l), verticalAlignment = Alignment.CenterVertically) {
            IconButton(R.drawable.ic_arrow_back, "back", onClick = onBack)
            Label("Symbols", Type.title, p.ink, Modifier.padding(start = Space.s))
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = Space.l).padding(bottom = Space.xl)) {
            Scale(tools, Modifier.padding(start = Sizes.badgeWidth + Sizes.laneGap, top = Space.s))
            LineLanes(U7.line, Example, false, clock, tools)
            Label("The line on the left is now. The further right a bubble is, the later it leaves. The next one is large.", Type.body, p.ink, Modifier.padding(top = Space.m), maxLines = 5)

            Group("Bubbles")
            Bubble("Live", "Minutes until it leaves", departure(8))
            Bubble("Timetable only", "No live time, or it is too old", departure(8, live = false))
            Bubble("Leaves now", "In less than a minute", departure(0))
            Bubble("Just left", "Less than a minute ago", departure(-1, seconds = 34))
            Bubble("Cancelled", "Stays at its planned time", departure(8, cancelled = true))
            Entry("Later", "No bubble in the next 30 minutes. From one hour, a clock time") { Label("42", Type.title.copy(fontWeight = FontWeight(550)), p.inkMuted) }

            Group("On a bubble")
            Bubble("Late", "The number already includes the delay", departure(8, late = 3))
            Bubble("Early", "Leaves before its planned time", departure(8, late = -1))
            Bubble("One more", "Leaves at about the same time. No room for its number", departure(8), departure(10))
            Bubble("One more, cancelled", "The same, but it does not run", departure(8), departure(10, cancelled = true))
            Bubble("Ends early", "At the stop below the bubble", departure(8, terminus = "Grenzallee"))

            Group("Next to a station")
            Entry("Updating", "Live times are on their way") { FreshnessIcon(Freshness.REFRESHING) }
            Entry("Old", "Live times are too old to show") { FreshnessIcon(Freshness.STALE) }
            Entry("No live times", "The last update failed") { FreshnessIcon(Freshness.FAILED) }
            Entry("Rough distance", "Until your position is exact") { Label("~150 m", Type.label, p.inkMuted) }
            Entry("More directions", "Tap the station to see them") { Label("+3", Type.label, p.inkMuted) }

            Group("On the map")
            Entry("You", "Somewhere inside the circle") { Here(true) }
            Entry("Where you were", "Your position from an earlier time") { Here(false) }
            Entry("Station", "Its mark reaches over all of its lines") { Stop(Mode.SUBWAY) }
            Entry("Bus stop", "Tap any stop to see its departures and only its lines") { Stop(Mode.BUS) }

            Group("Lines and lists")
            Entry("Favourite", "On a station, tap a direction to add or remove it") { Symbol(R.drawable.ic_star, tint = p.ink) }
            Entry("Near you", "Pulses until your position is exact") { Symbol(R.drawable.ic_my_location, tint = p.inkMuted) }
            Entry("Disruption", "On a station, tap it to read more") { Symbol(R.drawable.ic_warning, tint = p.warn) }
            Entry("Replacement bus", "Runs instead of the train or tram") {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                    Symbol(R.drawable.ic_directions_bus)
                    Badge(M10, icon = false)
                }
            }
        }
    }
}

@Composable
private fun Here(now: Boolean) {
    val p = LocalPalette.current
    Spacer(Modifier.size(52.dp).drawBehind { position(center, if (now) 24.dp.toPx() else 0f, p) })
}

@Composable
private fun Stop(kind: Mode) {
    val p = LocalPalette.current
    Spacer(Modifier.size(52.dp).drawBehind {
        val unit = 6.dp.toPx()
        val rail = kind == Mode.SUBWAY
        val width = MapStyle.width(kind) * unit
        if (rail) drawLine(Color(U7.line.color), Offset(0f, center.y - width * 0.57f), Offset(size.width, center.y - width * 0.57f), width)
        drawLine(Color(M19_COLOR), Offset(0f, center.y + if (rail) width * 0.57f else 0f), Offset(size.width, center.y + if (rail) width * 0.57f else 0f), width)
        station(kind, center, Offset(0f, 1f), if (rail) 1.07f else 0f, 0.5f, unit, false, p)
    })
}

private const val M19_COLOR = 0xFF95276E

@Composable
private fun Group(name: String) = Label(name, Type.title, LocalPalette.current.ink, Modifier.padding(top = Space.xxl, bottom = Space.s).semantics { heading() })

@Composable
private fun Entry(name: String, detail: String, sample: @Composable () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().heightIn(min = Sizes.lane), Arrangement.spacedBy(Space.l), Alignment.CenterVertically) {
        Box(Modifier.width(72.dp), Alignment.Center) { sample() }
        Column(Modifier.weight(1f)) {
            Label(name, Type.body.copy(fontWeight = FontWeight(700)), p.ink)
            Label(detail, Type.label.copy(fontWeight = FontWeight(550)), p.inkMuted, maxLines = 3)
        }
    }
}
