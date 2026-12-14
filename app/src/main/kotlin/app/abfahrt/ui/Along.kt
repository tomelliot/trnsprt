package app.abfahrt.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import app.abfahrt.Lane
import app.abfahrt.map.MapCamera
import app.abfahrt.map.MapStyle
import app.abfahrt.map.Route
import app.abfahrt.ui.theme.Palette

/** Room between the station and the first bubble, and the length of a minute. */
private val Start = 30.dp
private val Minute = 11.dp

/**
 * The departures of one line at a station, on the map. The route is the time axis: the station is now, and further away is
 * later. The length of a minute is the same at every zoom, so a bubble says nothing about the stops near it. Only for one
 * line at a time: with all lines of Alexanderplatz, half of the bubbles had no room.
 */
internal fun DrawScope.alongRoute(lanes: List<Lane>, routes: Map<Int, Route>, camera: MapCamera, now: Long, old: Boolean, tools: TimelineTools, p: Palette) {
    val unit = MapStyle.unit(camera.zoom) * density
    class Item(val pip: Pip, val bg: Color, val fg: Color)

    val items = ArrayList<Item>()
    for (lane in lanes) {
        val route = routes[lane.key]?.takeIf { it.shown } ?: continue
        val lead = lane.lead(now)
        for (d in lane.departures) {
            if (d.hasLeft(now) || d.time - now > SPAN * 60) continue
            var place = Offset.Unspecified
            route.at((Start + Minute * ((d.time - now) / 60f).coerceAtLeast(0f)).toPx() / camera.scale) { x, y, sx, sy -> place = camera.toScreen(x, y) + Offset(sx, sy) * unit }
            if (place == Offset.Unspecified || place.x !in 0f..size.width || place.y !in 0f..size.height) continue
            items += Item(pip(d, d === lead, now, tools, d.live && !old) { place }, Color(lane.direction.line.color), lane.direction.line.ink)
        }
    }
    // The soonest first. One that has no room becomes a dot.
    val shown = ArrayList<Item>()
    val gap = 3.dp.toPx()
    for (i in items.sortedWith(compareBy({ !it.pip.lead }, { it.pip.d.time }))) {
        val free = shown.none { o -> i.pip.x < o.pip.right + gap && i.pip.right + gap > o.pip.x && kotlin.math.abs(i.pip.y - o.pip.y) < (i.pip.h + o.pip.h) / 2 + gap }
        if (free) shown += i
    }
    for (i in items) if (i !in shown) {
        val c = Offset(i.pip.middle, i.pip.y)
        drawCircle(p.ground, 4.5.dp.toPx(), c)
        drawCircle(if (i.pip.d.cancelled) p.error else if (i.pip.live) i.bg else p.inkFaint, 3.dp.toPx(), c)
    }
    for (i in shown.asReversed()) body(i.pip, p, i.bg, i.fg, leaving = i.pip.lead && i.pip.d.time - now < 60)
    for (i in shown) tag(i.pip, tools, p, old)
}
