package app.abfahrt.data

import kotlin.math.cos
import kotlin.math.hypot

/**
 * The way between two neighbouring stations, as a line with corners. [a] and [b] are indices into [NetworkMap].
 * [lines] are line IDs from left to right, seen from [a]. Line n runs here on the days of set [days] n. All buses share
 * one stroke, so they follow each other.
 */
class MapSection(val a: Int, val b: Int, val xs: FloatArray, val ys: FloatArray, val lines: IntArray, val days: IntArray)

/** The stops of one direction after a station, with the travel minutes to each and the section that leads there. Stops are indices into [NetworkMap]. */
class Way(val direction: Int, val line: Int, val stops: IntArray, val minutes: IntArray, val sections: IntArray)

/**
 * The schematic network. The pipeline computes it from the timetable feed.
 *
 * Coordinates are metres, x to the east and y to the south. Station i has the ID i + 1. Stations are near their true
 * places but not on them: [place] moves any other point along with the stations around it.
 */
class NetworkMap(
    val names: Array<String>, private val trueX: FloatArray, private val trueY: FloatArray, val x: FloatArray, val y: FloatArray,
    val sections: List<MapSection>, val lines: Map<Int, Line>, private val sets: DaySets,
) {
    val size get() = x.size

    private val near: Array<IntArray> by lazy {
        val lists = Array(size) { ArrayList<Int>(4) }
        for ((i, s) in sections.withIndex()) {
            lists[s.a] += i
            lists[s.b] += i
        }
        Array(size) { lists[it].toIntArray() }
    }

    /** The sections that meet at a station. */
    fun around(station: Int): IntArray = near[station]

    fun runs(section: MapSection, line: Int, day: Int) = sets.runs(section.days[line], day)

    fun dayIndex(date: java.time.LocalDate) = sets.dayIndex(date)

    /** The place on the map for a position in the city, or null when it is more than [FAR] away from every station. */
    fun place(lat: Double, lon: Double): Pair<Float, Float>? {
        val px = east(lon)
        val py = south(lat)
        // The nearest stations, sorted by distance.
        val best = IntArray(NEIGHBOURS + 1)
        val far = DoubleArray(NEIGHBOURS + 1) { Double.MAX_VALUE }
        for (i in x.indices) {
            val d = hypot(trueX[i] - px, trueY[i] - py)
            if (d >= far[NEIGHBOURS]) continue
            var k = NEIGHBOURS
            while (k > 0 && far[k - 1] > d) {
                far[k] = far[k - 1]
                best[k] = best[k - 1]
                k--
            }
            far[k] = d
            best[k] = i
        }
        if (far[0] > FAR) return null
        // A neighbour loses its weight before it leaves the list, so the place never jumps.
        val edge = far[NEIGHBOURS]
        var sum = 0.0
        var dx = 0.0
        var dy = 0.0
        for (k in 0 until NEIGHBOURS) {
            val w = ((edge - far[k]) / (edge * (far[k] + 1))).let { it * it }
            sum += w
            dx += w * (x[best[k]] - trueX[best[k]])
            dy += w * (y[best[k]] - trueY[best[k]])
        }
        if (sum == 0.0) return (px + x[best[0]] - trueX[best[0]]).toFloat() to (py + y[best[0]] - trueY[best[0]]).toFloat()
        return (px + dx / sum).toFloat() to (py + dy / sum).toFloat()
    }

    companion object {
        private const val LAT = 52.52
        private const val LON = 13.4
        private const val DEGREE = 111194.93
        private val EAST = cos(Math.toRadians(LAT)) * DEGREE
        private const val NEIGHBOURS = 6

        /** Metres. */
        const val FAR = 3_000.0

        internal fun east(lon: Double) = (lon - LON) * EAST

        internal fun south(lat: Double) = (LAT - lat) * DEGREE

        /** The reverse of encode() in tools/build-transit/transit/network.py. */
        internal fun decode(blob: ByteArray, names: Array<String>, trueX: FloatArray, trueY: FloatArray, lines: Map<Int, Line>, sets: DaySets): NetworkMap {
            val r = VarintReader(blob)
            fun signed() = r.next().let { (it ushr 1) xor -(it and 1) }
            val n = r.next()
            check(n == names.size) { "The map has $n stations and the timetable ${names.size}" }
            val x = FloatArray(n)
            val y = FloatArray(n)
            var px = 0
            var py = 0
            for (i in 0 until n) {
                px += signed()
                py -= signed()
                x[i] = px.toFloat()
                y[i] = py.toFloat()
            }
            val sections = List(r.next()) {
                val a = r.next() - 1
                val b = a + r.next()
                val corners = r.next()
                val xs = FloatArray(corners + 2)
                val ys = FloatArray(corners + 2)
                xs[0] = x[a]
                ys[0] = y[a]
                for (c in 1..corners) {
                    xs[c] = x[a] + signed()
                    ys[c] = y[a] - signed()
                }
                xs[corners + 1] = x[b]
                ys[corners + 1] = y[b]
                val count = r.next()
                val ids = IntArray(count)
                val days = IntArray(count)
                for (l in 0 until count) {
                    ids[l] = r.next()
                    days[l] = r.next()
                }
                MapSection(a, b, xs, ys, ids, days)
            }
            return NetworkMap(names, trueX, trueY, x, y, sections, lines, sets)
        }
    }
}
