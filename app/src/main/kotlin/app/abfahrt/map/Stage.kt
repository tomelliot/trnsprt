package app.abfahrt.map

import app.abfahrt.data.MapSection
import app.abfahrt.data.Mode
import app.abfahrt.data.trace
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Colours of the map as ARGB. */
class Ink(val ground: Int, val ink: Int, val muted: Int)

/** Triangles with a colour per corner, ready for Canvas.drawVertices. */
class Triangles(val points: FloatArray, val colors: IntArray, val indices: ShortArray)

/**
 * The lines of a [Scene] as triangles, for one zoom and one part of the map. The screen moves and stretches them while a
 * finger is on the map, so a frame costs almost nothing. A background thread builds the next stage in time.
 *
 * Points are px at [scale] px per metre, counted from ([x], [y]) on the map. [reachX] and [reachY] are metres to the edges.
 */
class Stage(
    val scene: Scene, val x: Float, val y: Float, val scale: Float, val reachX: Float, val reachY: Float,
    /** px per unit at [scale]. */
    val unit: Float,
    val parts: List<Triangles>, val marks: List<Mark>, val tags: List<Tag>,
) {
    /** False as soon as a better stage is worth its price. */
    fun fits(v: View): Boolean = v.scale / scale in 0.94f..1.065f && margin(v) > 0.12f

    /** Room between the screen and the edge of this stage, as a share of the screen. */
    private fun margin(v: View): Float = min((reachX - abs(v.x - x)) / (v.width / v.scale) - 0.5f, (reachY - abs(v.y - y)) / (v.height / v.scale) - 0.5f)

    companion object {
        /** Size of a stage, in screens. */
        private const val ROOM = 1.8f

        fun build(scene: Scene, v: View, density: Float, ink: Ink): Stage = trace("map:stage") {
            val zoom = v.scale / density * 1000
            val unit = MapStyle.unit(zoom) * density
            val reachX = v.width * ROOM / 2 / v.scale
            val reachY = v.height * ROOM / 2 / v.scale
            val t = Tessellator(scene, v, unit, ink, MapStyle.busOpacity(zoom))
            val margin = 12 * unit / v.scale
            fun near(x0: Float, x1: Float, y0: Float, y1: Float) = x1 > v.x - reachX - margin && x0 < v.x + reachX + margin && y1 > v.y - reachY - margin && y0 < v.y + reachY + margin
            fun near(s: MapSection) = near(min(s.xs.first(), s.xs.last()), max(s.xs.first(), s.xs.last()), min(s.ys.first(), s.ys.last()), max(s.ys.first(), s.ys.last()))
            fun near(i: Int) = near(scene.net.x[i], scene.net.x[i], scene.net.y[i], scene.net.y[i])

            val sections = scene.net.sections.indices.filter { scene.strokes[it].isNotEmpty() && near(scene.net.sections[it]) }
            val shown = BooleanArray(scene.net.sections.size).also { a -> for (i in sections) a[i] = true }
            val joins = scene.joins.filter { shown[it.from] && shown[it.to] }
            // Railways are on top, and the lines of the selected station are on top of everything.
            for (faded in listOf(true, false)) for (mode in listOf(Mode.BUS, Mode.TRAM, Mode.SUBWAY)) {
                fun Stroke.here() = this.faded == faded && (if (this.mode == Mode.SUBURBAN) Mode.SUBWAY else this.mode) == mode
                for (casing in if (mode == Mode.BUS || zoom < 30f) listOf(false) else listOf(true, false)) {
                    for (i in sections) for (s in scene.strokes[i]) if (s.here()) t.stroke(i, s, casing)
                    for (j in joins) if (j.fromStroke.here() && j.toStroke.here()) t.join(j, casing)
                }
            }
            Stage(
                scene, v.x, v.y, v.scale, reachX, reachY, unit, t.finish(),
                scene.marks.filter { zoom >= MapStyle.markFrom(it.kind) && near(it.station) && !it.faded }.sortedBy { -it.kind.ordinal },
                scene.tags.filter { it.from <= zoom * 1.3f && near(it.x, it.x, it.y, it.y) },
            )
        }
    }
}

/** What the screen shows: the middle in metres, px per metre, and the size in px. */
data class View(val x: Float, val y: Float, val scale: Float, val width: Float, val height: Float)

private class Tessellator(private val scene: Scene, private val v: View, private val unit: Float, private val ink: Ink, busOpacity: Float) {
    private val done = ArrayList<Triangles>()
    private var points = FloatArray(1 shl 14)
    private var colors = IntArray(1 shl 13)
    private var indices = ShortArray(1 shl 15)
    private var corners = 0
    private var count = 0

    // The line in work.
    private val lx = FloatArray(MAX)
    private val ly = FloatArray(MAX)
    private var n = 0
    private val bus = busOpacity

    private fun color(s: Stroke, casing: Boolean) = when {
        casing -> ink.ground
        s.faded -> mix(s.color, ink.ground, if (s.mode == Mode.BUS) 0.12f else 0.2f)
        s.mode == Mode.BUS -> mix(s.color, ink.ground, if (scene.selected != null) 0.85f else bus)
        else -> s.color
    }

    private fun half(s: Stroke, casing: Boolean) = (s.width / 2 + if (casing) MapStyle.CASING else 0f) * unit

    fun stroke(section: Int, s: Stroke, casing: Boolean) {
        path(scene.net.sections[section], s)
        draw(color(s, casing), half(s, casing))
    }

    private fun add(x: Float, y: Float) {
        if (n > 0 && abs(x - lx[n - 1]) + abs(y - ly[n - 1]) < 0.1f) return
        if (n == MAX) return
        lx[n] = x
        ly[n++] = y
    }

    /** The section moved to the side, with round corners and shorter ends. */
    private fun path(m: MapSection, s: Stroke) {
        n = 0
        val last = m.xs.size - 1
        val off = s.offset * unit
        fun px(i: Int) = (m.xs[i] - v.x) * v.scale
        fun py(i: Int) = (m.ys[i] - v.y) * v.scale
        for (i in 0..last) {
            val inX = if (i > 0) px(i) - px(i - 1) else 0f
            val inY = if (i > 0) py(i) - py(i - 1) else 0f
            val outX = if (i < last) px(i + 1) - px(i) else 0f
            val outY = if (i < last) py(i + 1) - py(i) else 0f
            val a = hypot(inX, inY)
            val b = hypot(outX, outY)
            when (i) {
                0 -> {
                    val t = trim(s.trimA, b, last)
                    add(px(0) + (outY * off + outX * t) / b.coerceAtLeast(EPS), py(0) + (-outX * off + outY * t) / b.coerceAtLeast(EPS))
                }
                last -> {
                    val t = trim(s.trimB, a, last)
                    add(px(i) + (inY * off - inX * t) / a.coerceAtLeast(EPS), py(i) + (-inX * off - inY * t) / a.coerceAtLeast(EPS))
                }
                else -> {
                    // Both moved sides meet in the bisector.
                    val ux = inX / a.coerceAtLeast(EPS)
                    val uy = inY / a.coerceAtLeast(EPS)
                    val wx = outX / b.coerceAtLeast(EPS)
                    val wy = outY / b.coerceAtLeast(EPS)
                    val mx = uy + wy
                    val my = -ux - wx
                    val q = 2 * off / max(mx * mx + my * my, 0.6f)
                    val cx = px(i) + mx * q
                    val cy = py(i) + my * q
                    val r = min(2.2f * unit, 0.45f * min(a, b))
                    curve(cx - ux * r, cy - uy * r, cx, cy, cx, cy, cx + wx * r, cy + wy * r, 5)
                }
            }
        }
    }

    /** A short section keeps a straight part between its two curves. */
    private fun trim(units: Float, length: Float, parts: Int) = min(units * unit, length * if (parts == 1) 0.45f else 0.5f)

    fun join(j: Join, casing: Boolean) {
        n = 0
        val e = end(j.from, j.fromA, j.fromStroke)
        val f = end(j.to, j.toA, j.toStroke)
        val h = hypot(f[0] - e[0], f[1] - e[1]) * 0.45f
        curve(e[0], e[1], e[0] - e[2] * h, e[1] - e[3] * h, f[0] - f[2] * h, f[1] - f[3] * h, f[0], f[1], 8)
        draw(color(j.fromStroke, casing), half(j.fromStroke, casing))
    }

    /** Where a stroke ends near its station, and the direction away from the station. */
    private fun end(section: Int, atA: Boolean, s: Stroke): FloatArray {
        val m = scene.net.sections[section]
        val last = m.xs.size - 1
        val i = if (atA) 0 else last
        val k = if (atA) 1 else last - 1
        val dx = (m.xs[k] - m.xs[i]) * v.scale
        val dy = (m.ys[k] - m.ys[i]) * v.scale
        val l = hypot(dx, dy).coerceAtLeast(EPS)
        val ux = dx / l
        val uy = dy / l
        val off = s.offset * unit * if (atA) 1 else -1
        val t = trim(if (atA) s.trimA else s.trimB, l, last)
        return floatArrayOf((m.xs[i] - v.x) * v.scale + uy * off + ux * t, (m.ys[i] - v.y) * v.scale - ux * off + uy * t, ux, uy)
    }

    private fun curve(x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float, steps: Int) {
        for (i in 0..steps) {
            val t = i / steps.toFloat()
            val u = 1 - t
            val a = u * u * u
            val b = 3 * u * u * t
            val c = 3 * u * t * t
            val d = t * t * t
            add(a * x0 + b * x1 + c * x2 + d * x3, a * y0 + b * y1 + c * y2 + d * y3)
        }
    }

    /** Four corners across the line at each point. The outer ones are transparent, which makes the edge smooth. */
    private fun draw(color: Int, half: Float) {
        if (n < 2) return
        if (corners + n * 4 > MAX_CORNERS) flush()
        reserve()
        val inner = max(0f, half - 0.5f)
        val outer = half + 0.5f
        // A line thinner than a pixel gets lighter instead.
        val solid = if (half < 0.5f) (color and 0xFFFFFF) or ((half * 2 * 255).toInt() shl 24) else color
        val clear = color and 0xFFFFFF
        for (i in 0 until n) {
            val ax = lx[i] - lx[max(0, i - 1)]
            val ay = ly[i] - ly[max(0, i - 1)]
            val bx = lx[min(n - 1, i + 1)] - lx[i]
            val by = ly[min(n - 1, i + 1)] - ly[i]
            val la = hypot(ax, ay).coerceAtLeast(EPS)
            val lb = hypot(bx, by).coerceAtLeast(EPS)
            var nx = ay / la + by / lb
            var ny = -ax / la - bx / lb
            val q = max(nx * nx + ny * ny, EPS)
            val ends = i == 0 || i == n - 1
            val k = if (ends) 1f else min(2 / q, 1.2f)
            nx *= k
            ny *= k
            put(lx[i] + nx * outer, ly[i] + ny * outer, clear)
            put(lx[i] + nx * inner, ly[i] + ny * inner, solid)
            put(lx[i] - nx * inner, ly[i] - ny * inner, solid)
            put(lx[i] - nx * outer, ly[i] - ny * outer, clear)
            if (i > 0) for (s in 0 until 3) {
                val c = corners - 8 + s
                indices[count++] = c.toShort()
                indices[count++] = (c + 1).toShort()
                indices[count++] = (c + 4).toShort()
                indices[count++] = (c + 1).toShort()
                indices[count++] = (c + 5).toShort()
                indices[count++] = (c + 4).toShort()
            }
        }
    }

    private fun put(x: Float, y: Float, color: Int) {
        points[corners * 2] = x
        points[corners * 2 + 1] = y
        colors[corners++] = color
    }

    private fun reserve() {
        if ((corners + n * 4) * 2 > points.size) {
            points = points.copyOf(points.size * 2)
            colors = colors.copyOf(colors.size * 2)
        }
        if (count + n * 18 > indices.size) indices = indices.copyOf(indices.size * 2)
    }

    private fun flush() {
        if (corners > 0) done += Triangles(points.copyOf(corners * 2), colors.copyOf(corners), indices.copyOf(count))
        corners = 0
        count = 0
    }

    fun finish(): List<Triangles> {
        flush()
        return done
    }

    private fun mix(a: Int, b: Int, share: Float): Int {
        fun c(shift: Int) = ((a shr shift and 0xFF) * share + (b shr shift and 0xFF) * (1 - share)).toInt() shl shift
        return 0xFF shl 24 or c(16) or c(8) or c(0)
    }

    companion object {
        private const val MAX = 64
        private const val EPS = 1e-4f

        /** Indices have 16 bits. */
        private const val MAX_CORNERS = 65_000
    }
}
