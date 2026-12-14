package app.abfahrt.map

import app.abfahrt.data.Line
import app.abfahrt.data.Way
import kotlin.math.hypot

/** A [Way] on the map as one line of points in metres, so that a distance along it leads to a place. */
class Route(scene: Scene, start: Int, val way: Way) {
    val line: Line = scene.net.lines.getValue(way.line)
    private val x = ArrayList<Float>()
    private val y = ArrayList<Float>()

    /** Offset of the stroke to the left in units, for the part that ends at each point. */
    private val left = ArrayList<Float>()

    /** False when the filter hides the line. */
    val shown = way.sections.isNotEmpty() && stroke(scene, way.sections[0]) != null

    private fun stroke(scene: Scene, section: Int) = scene.strokes[section].firstOrNull { it.line == if (line.mode == app.abfahrt.data.Mode.BUS) 0 else line.id }

    init {
        val net = scene.net
        var at = start
        x += net.x[start]
        y += net.y[start]
        left += 0f
        for ((i, id) in way.sections.withIndex()) {
            val s = net.sections[id]
            val ahead = s.a == at
            val offset = (stroke(scene, id)?.offset ?: 0f) * if (ahead) 1 else -1
            for (k in if (ahead) 1 until s.xs.size else s.xs.size - 2 downTo 0) {
                x += s.xs[k]
                y += s.ys[k]
                left += offset
            }
            at = way.stops[i]
        }
    }

    /** Calls [f] with the place in metres and the offset to the left as a vector in units, or does nothing after the end of the line. */
    fun at(metres: Float, f: (x: Float, y: Float, shiftX: Float, shiftY: Float) -> Unit) {
        var rest = metres
        for (i in 1 until x.size) {
            val dx = x[i] - x[i - 1]
            val dy = y[i] - y[i - 1]
            val l = hypot(dx, dy)
            if (l == 0f) continue
            if (rest <= l) return f(x[i - 1] + dx * rest / l, y[i - 1] + dy * rest / l, dy / l * left[i], -dx / l * left[i])
            rest -= l
        }
    }
}
