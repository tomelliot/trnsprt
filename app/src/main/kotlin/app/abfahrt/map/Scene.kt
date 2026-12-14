package app.abfahrt.map

import app.abfahrt.data.MapSection
import app.abfahrt.data.Mode
import app.abfahrt.data.NetworkMap
import app.abfahrt.data.trace
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Sizes on the map. [zoom] is dp per kilometre. One unit is the width of a railway line; everything else is a share of it,
 * so the proportions stay the same at every zoom.
 */
object MapStyle {
    /** The whole city, and the width of the screen for 500 m. */
    const val MIN_ZOOM = 8f
    const val MAX_ZOOM = 820f

    const val RAIL = 1f
    const val TRAM = 0.72f
    const val BUS = 0.44f
    const val GAP = 0.14f

    /** Ground around a line where it crosses another one. */
    const val CASING = 0.3f

    fun width(mode: Mode) = when (mode) {
        Mode.SUBURBAN, Mode.SUBWAY -> RAIL
        Mode.TRAM -> TRAM
        Mode.BUS -> BUS
    }

    /** dp. */
    fun unit(zoom: Float) = (5f * (zoom / 206f).pow(0.42f)).coerceIn(1.5f, 7.5f)

    /** The zoom from which a kind of station gets its mark, and its name at the earliest. */
    fun markFrom(kind: Mode) = when (kind) {
        Mode.SUBURBAN, Mode.SUBWAY -> 0f
        Mode.TRAM -> 45f
        Mode.BUS -> 95f
    }

    fun nameFrom(kind: Mode) = when (kind) {
        Mode.SUBURBAN, Mode.SUBWAY -> 18f
        Mode.TRAM -> 80f
        Mode.BUS -> 150f
    }

    /** Buses step back when the city is in view. */
    fun busOpacity(zoom: Float) = (0.3f + 0.4f * (zoom - 20f) / 130f).coerceIn(0.3f, 0.7f)
}

/** One stroke on one section. [offset] is the distance from the middle of the section to the left, in units. */
class Stroke(val line: Int, val mode: Mode, val color: Int, val width: Float, val offset: Float, val faded: Boolean) {
    /** How far the stroke ends before the station, in units. A curve fills the gap. */
    var trimA = 0f
    var trimB = 0f
}

/** The curve that takes a stroke through a station. */
class Join(val from: Int, val fromA: Boolean, val fromStroke: Stroke, val to: Int, val toA: Boolean, val toStroke: Stroke)

/** [across] is the direction of the longer side. [half] and [thick] are in units, [shift] moves the middle along [acrossX], [acrossY]. */
class Mark(val station: Int, val kind: Mode, val acrossX: Float, val acrossY: Float, val shift: Float, val half: Float, val thick: Float, val faded: Boolean)

/** A name or a line badge. It shows from [from] on, in dp per kilometre. [anchorX] and [anchorY] say which side of the point it is on. */
class Tag(
    val text: String, val line: Int, val station: Int, val kind: Mode, val x: Float, val y: Float, val shiftX: Float, val shiftY: Float,
    val anchorX: Float, val anchorY: Float, val width: Float, val strong: Boolean,
) {
    var from = Float.MAX_VALUE
}

/** Width of a text in dp. */
fun interface Measure {
    fun width(text: String, kind: Mode, badge: Boolean): Float
}

/**
 * Everything the map shows for one day, one choice of modes and one selected station, independent of zoom and place.
 * Building it takes some 20 ms and belongs off the main thread.
 */
class Scene private constructor(val net: NetworkMap, val strokes: Array<List<Stroke>>, val joins: List<Join>, val marks: List<Mark>, val tags: List<Tag>, val selected: Int?) {

    /** The station at a place on the map: the nearest one, with an advantage for railway stations. [reach] is in metres. */
    fun hit(x: Float, y: Float, reach: Float, zoom: Float): Int? = marks
        .filter { zoom >= MapStyle.markFrom(it.kind) && !it.faded }
        .map { it to hypot(net.x[it.station] - x, net.y[it.station] - y) * if (it.kind == Mode.BUS) 1.25f else 1f }
        .filter { it.second <= reach }.minByOrNull { it.second }?.first?.station

    companion object {
        fun build(net: NetworkMap, day: Int, modes: Set<Mode>, measure: Measure, selected: Int? = null, focus: Set<Int> = emptySet()): Scene = trace("map:scene") {
            val strokes = Array(net.sections.size) { strokes(net, net.sections[it], day, modes, selected != null || focus.isNotEmpty(), focus) }
            val ends = arrayOfNulls<ArrayList<End>>(net.size)
            for ((i, list) in strokes.withIndex()) if (list.isNotEmpty()) {
                val s = net.sections[i]
                ends[s.a] = (ends[s.a] ?: ArrayList()).also { it += End(i, true, s) }
                ends[s.b] = (ends[s.b] ?: ArrayList()).also { it += End(i, false, s) }
            }
            val joins = ArrayList<Join>()
            val marks = ArrayList<Mark>()
            for (n in 0 until net.size) ends[n]?.let { e ->
                join(e, strokes, joins)
                marks += mark(n, e, strokes, selected)
            }
            Scene(net, strokes, joins, marks, Tags(net, day, strokes, marks, ends, measure, selected, focus).place(), selected)
        }

        private fun strokes(net: NetworkMap, s: MapSection, day: Int, modes: Set<Mode>, fade: Boolean, focus: Set<Int>): List<Stroke> {
            class Plan(val line: Int, val mode: Mode, val color: Int, var faded: Boolean)

            val plans = ArrayList<Plan>(s.lines.size)
            for (i in s.lines.indices) {
                val line = net.lines.getValue(s.lines[i])
                if (line.mode !in modes || !net.runs(s, i, day)) continue
                val faded = fade && line.id !in focus
                val bus = if (line.mode == Mode.BUS) plans.lastOrNull()?.takeIf { it.mode == Mode.BUS } else null
                // One stroke stands for all buses. It is in focus when one of them is.
                if (bus != null) bus.faded = bus.faded && faded
                else plans += Plan(if (line.mode == Mode.BUS) 0 else line.id, line.mode, if (line.mode == Mode.BUS) BUS_COLOR else line.color, faded)
            }
            var left = (plans.sumOf { MapStyle.width(it.mode).toDouble() } + MapStyle.GAP * (plans.size - 1)).toFloat() / 2
            return plans.map {
                val w = MapStyle.width(it.mode)
                Stroke(it.line, it.mode, it.color, w, left - w / 2, it.faded).also { left -= w + MapStyle.GAP }
            }
        }

        private fun join(ends: List<End>, strokes: Array<List<Stroke>>, out: MutableList<Join>) {
            val byLine = HashMap<Int, ArrayList<Pair<End, Stroke>>>()
            for (e in ends) for (s in strokes[e.section]) byLine.getOrPut(s.line) { ArrayList(2) } += e to s
            for ((line, list) in byLine) {
                if (list.size < 2) continue
                // Buses without a neighbour meet in the middle of their stop.
                if (line == 0 && list.size > 2 && list.all { it.second.offset == 0f }) continue
                val pairs = HashSet<Pair<Int, Int>>()
                for (i in list.indices) {
                    // Every branch continues straight on, and smaller turns are possible as well.
                    val best = list.indices.filter { it != i }.maxBy { straight(list[i].first, list[it].first) }
                    for (j in list.indices) if (j != i && (j == best || straight(list[i].first, list[j].first) > 0.65f)) pairs += min(i, j) to max(i, j)
                }
                for ((i, j) in pairs.sortedWith(compareBy({ it.first }, { it.second }))) {
                    val (e, s) = list[i]
                    val (f, t) = list[j]
                    val ahead = straight(e, f)
                    if (ahead > 0.9995f && abs(e.lateral(s) + f.lateral(t)) < 0.01f && pairs.size == 1) continue
                    // tan(turn / 2), which is the length that the offset takes off at a corner.
                    val corner = sqrt(max(0f, (1 - ahead) / max(0.15f, 1 + ahead)))
                    val trim = 1.1f + min(1.7f, corner) * (max(abs(s.offset), abs(t.offset)) + 0.5f) + abs(e.lateral(s) + f.lateral(t)) * 0.8f
                    e.trim(s, trim)
                    f.trim(t, trim)
                    out += Join(e.section, e.atA, s, f.section, f.atA, t)
                }
            }
        }

        /** 1 when the way goes straight on from one end to the other, -1 when it turns back. */
        private fun straight(a: End, b: End) = -(a.dx * b.dx + a.dy * b.dy)

        private fun mark(station: Int, ends: List<End>, strokes: Array<List<Stroke>>, selected: Int?): Mark {
            var kind = Mode.BUS
            for (e in ends) for (s in strokes[e.section]) if (s.mode < kind) kind = s.mode
            val faded = station != selected && ends.all { e -> strokes[e.section].all { it.faded } }
            if (kind == Mode.BUS) return Mark(station, kind, 1f, 0f, 0f, 0f, 0f, faded)

            // The widest bundle gives the direction, and the others have to fit under the mark as well.
            class Span(val end: End, val low: Float, val high: Float)

            val spans = ends.mapNotNull { e ->
                val own = strokes[e.section].filter { it.mode != Mode.BUS }
                if (own.isEmpty()) null else Span(e, own.minOf { it.offset - it.width / 2 } * e.sign, own.maxOf { it.offset + it.width / 2 } * e.sign)
            }
            val main = spans.maxWith(compareBy({ abs(it.high - it.low) }, { -it.end.section }))
            // To the left of the main direction.
            val ax = main.end.dy
            val ay = -main.end.dx
            var low = Float.MAX_VALUE
            var high = -Float.MAX_VALUE
            var thick = if (kind == Mode.TRAM) MapStyle.TRAM else MapStyle.RAIL
            for (s in spans) {
                val same = s.end.dy * ax - s.end.dx * ay // cosine between the two left sides
                if (abs(same) > 0.9f) {
                    low = min(low, min(s.low * same, s.high * same))
                    high = max(high, max(s.low * same, s.high * same))
                } else {
                    thick = max(thick, abs(s.high - s.low) * sqrt(1 - same * same))
                    low = min(low, -abs(s.high - s.low) / 2 * abs(same))
                    high = max(high, abs(s.high - s.low) / 2 * abs(same))
                }
            }
            return Mark(station, kind, ax, ay, (low + high) / 2, max((high - low) / 2, thick / 2), thick / 2, faded)
        }
    }
}

private val BUS_COLOR = 0xFF95276E.toInt()

/** Where a section meets a station. [dx], [dy] point away from the station. */
internal class End(val section: Int, val atA: Boolean, s: MapSection) {
    val dx: Float
    val dy: Float

    /** Left of the section is left of the way out at its start, and right of it at its end. */
    val sign = if (atA) 1f else -1f

    init {
        val n = s.xs.size
        val x = if (atA) s.xs[1] - s.xs[0] else s.xs[n - 2] - s.xs[n - 1]
        val y = if (atA) s.ys[1] - s.ys[0] else s.ys[n - 2] - s.ys[n - 1]
        val l = hypot(x, y).coerceAtLeast(1f)
        dx = x / l
        dy = y / l
    }

    fun lateral(s: Stroke) = s.offset * sign

    fun trim(s: Stroke, by: Float) {
        if (atA) s.trimA = max(s.trimA, by) else s.trimB = max(s.trimB, by)
    }
}

/**
 * Chooses a side for each name and the zoom from which there is room for it. The order of importance is the same at every
 * zoom and place, so names never move or blink while the map moves. They only appear while it gets larger.
 */
internal class Tags(
    private val net: NetworkMap, private val day: Int, private val strokes: Array<List<Stroke>>, private val marks: List<Mark>, private val ends: Array<ArrayList<End>?>,
    private val measure: Measure, private val selected: Int?, private val focus: Set<Int>,
) {
    /** [station] has an index when the box keeps names of other stations away. */
    private class Box(val l: Float, val t: Float, val r: Float, val b: Float, val station: Int = -1)

    private class Grid {
        private val cells = HashMap<Long, ArrayList<Box>>()

        private inline fun over(b: Box, f: (Long) -> Unit) {
            for (cx in Math.floorDiv(b.l.toInt(), CELL)..Math.floorDiv(b.r.toInt(), CELL)) for (cy in Math.floorDiv(b.t.toInt(), CELL)..Math.floorDiv(b.b.toInt(), CELL)) f(cx.toLong() shl 32 or (cy.toLong() and 0xFFFFFFFF))
        }

        fun free(b: Box): Boolean {
            over(b) { c -> cells[c]?.let { list -> for (o in list) if ((o.station < 0 || o.station != b.station) && b.l < o.r && b.r > o.l && b.t < o.b && b.b > o.t) return false } }
            return true
        }

        fun add(b: Box) = over(b) { cells.getOrPut(it) { ArrayList(4) } += b }
    }

    /** Something that wants a place, with its possible places in order of preference. */
    private class Wish(val from: Float, val options: List<Tag>, val apart: Int = 0, val always: Boolean = false) {
        var placed: Tag? = null
    }

    fun place(): List<Tag> {
        val wishes = names() + badges()
        val badges = HashMap<Int, ArrayList<Tag>>()
        var zoom = MapStyle.MIN_ZOOM
        while (zoom < MapStyle.MAX_ZOOM * STEP) {
            val unit = MapStyle.unit(zoom)
            val metre = zoom / 1000
            val grid = Grid()
            val others = Grid()
            for (m in marks) if (!m.faded && zoom >= MapStyle.markFrom(m.kind) && m.kind != Mode.BUS) {
                // A name that touches the mark of another station would look like its name.
                val r = m.thick * unit
                fun around(r: Float, station: Int) = Box(net.x[m.station] * metre - r, net.y[m.station] * metre - r, net.x[m.station] * metre + r, net.y[m.station] * metre + r, station)
                grid.add(around(r, -1))
                others.add(around(r + 6, m.station))
            }
            badges.clear()
            for (w in wishes) w.placed?.let {
                grid.add(box(it, metre, unit))
                if (it.line != 0) badges.getOrPut(it.line) { ArrayList() } += it
            }
            for (w in wishes) if (w.placed == null && zoom >= w.from) {
                val tag = w.options.firstOrNull { o ->
                    (w.apart == 0 || badges[o.line].orEmpty().none { hypot(it.x - o.x, it.y - o.y) * metre < w.apart }) && box(o, metre, unit).let { grid.free(it) && (o.line != 0 || others.free(it)) }
                } ?: if (w.always) w.options.first() else continue
                tag.from = zoom
                w.placed = tag
                grid.add(box(tag, metre, unit))
                if (tag.line != 0) badges.getOrPut(tag.line) { ArrayList() } += tag
            }
            zoom *= STEP
        }
        return wishes.mapNotNull { it.placed }
    }

    private fun box(t: Tag, metre: Float, unit: Float): Box {
        val h = if (t.line != 0) BADGE_HEIGHT else NAME_HEIGHT
        val l = t.left(metre, unit)
        val top = t.top(metre, unit, h)
        return Box(l - 2, top - 1, l + t.width + 2, top + h + 1, t.station)
    }

    private fun names(): List<Wish> = marks.filter { !it.faded }.map { m ->
        val here = ends[m.station]!!
        val weight = here.sumOf { e -> strokes[e.section].sumOf { s -> (4 - s.mode.ordinal) * (4 - s.mode.ordinal) } }
        val strong = m.station == selected || m.kind <= Mode.SUBWAY
        val text = net.names[m.station]
        val w = measure.width(text, if (strong) Mode.SUBWAY else m.kind, false)
        val reachX = abs(m.acrossX) * m.half + abs(m.acrossY) * m.thick
        val reachY = abs(m.acrossY) * m.half + abs(m.acrossX) * m.thick
        // Sides without a line are best.
        val options = SIDES.map { (sx, sy, dislike) ->
            val l = hypot(sx, sy)
            var cost = dislike
            for (e in here) {
                val toward = (e.dx * sx + e.dy * sy) / l
                if (toward > 0.6f) for (s in strokes[e.section]) if (!s.faded) cost += (toward - 0.4f) * (if (s.mode == Mode.BUS) 2f else 5f)
            }
            cost to Tag(text, 0, m.station, m.kind, net.x[m.station], net.y[m.station], m.acrossX * m.shift + sx * reachX, m.acrossY * m.shift + sy * reachY, sx, sy, w, strong)
        }.sortedBy { it.first }.map { it.second }
        val from = if (m.station == selected) 0f else MapStyle.nameFrom(m.kind)
        Triple((if (m.station == selected) 1_000_000 else 0) + (3 - m.kind.ordinal) * 10_000 + weight, m.station, Wish(from, options, always = m.station == selected))
    }.sortedWith(compareBy({ -it.first }, { it.second })).map { it.third }

    /** The name of a line, on the line. After a station is selected, its buses get theirs too. */
    private fun badges(): List<Wish> {
        val out = ArrayList<Pair<Float, Wish>>()
        val widths = HashMap<String, Float>()
        for ((i, list) in strokes.withIndex()) for (stroke in list) {
            if (stroke.faded) continue
            val s = net.sections[i]
            val lines = if (stroke.mode != Mode.BUS) listOf(stroke.line) else if (focus.isEmpty()) continue else s.lines.indices.filter { s.lines[it] in focus && net.runs(s, it, day) }.map { s.lines[it] }
            // The longest straight part.
            val k = (0 until s.xs.size - 1).maxBy { hypot(s.xs[it + 1] - s.xs[it], s.ys[it + 1] - s.ys[it]) }
            val dx = s.xs[k + 1] - s.xs[k]
            val dy = s.ys[k + 1] - s.ys[k]
            val length = hypot(dx, dy)
            if (length < 120) continue
            for (id in lines) {
                val line = net.lines.getValue(id)
                val w = widths.getOrPut(line.name) { measure.width(line.name, line.mode, true) + 8f }
                val options = PLACES.map { t ->
                    Tag(line.name, id, -1, line.mode, s.xs[k] + dx * t, s.ys[k] + dy * t, dy / length * stroke.offset, -dx / length * stroke.offset, 0f, 0f, w, false)
                }
                val from = when (stroke.mode) {
                    Mode.SUBURBAN, Mode.SUBWAY -> 24f
                    Mode.TRAM -> 70f
                    Mode.BUS -> 60f
                }
                out += (line.mode.ordinal * 1e6f - length) to Wish(from, options, if (line.mode == Mode.BUS) 170 else 260)
            }
        }
        return out.sortedBy { it.first }.map { it.second }
    }

    companion object {
        private const val CELL = 64
        private const val STEP = 1.15f
        const val NAME_HEIGHT = 16f
        const val BADGE_HEIGHT = 16f
        const val NAME_GAP = 4f

        /** Right is best. Above and below come before the corners, because there a name cannot be taken for the one of its neighbour. */
        private val SIDES = listOf(
            Triple(1f, 0f, 0f), Triple(-1f, 0f, 0.5f), Triple(0f, -1f, 0.9f), Triple(0f, 1f, 0.9f),
            Triple(1f, -1f, 1.1f), Triple(1f, 1f, 1.1f), Triple(-1f, -1f, 1.5f), Triple(-1f, 1f, 1.5f),
        )
        private val PLACES = listOf(0.5f, 0.36f, 0.64f, 0.22f, 0.78f)
    }
}

/** Left and upper edge in dp, with [metre] and [unit] in dp. A badge sits on its point and a name next to it. */
fun Tag.left(metre: Float, unit: Float) = x * metre + shiftX * unit + anchorX * (if (line != 0) 0f else Tags.NAME_GAP * (if (anchorY == 0f) 1f else 0.6f)) + (anchorX - 1) / 2 * width

fun Tag.top(metre: Float, unit: Float, height: Float) = y * metre + shiftY * unit + anchorY * (if (line != 0) 0f else 1f) + (anchorY - 1) / 2 * height
