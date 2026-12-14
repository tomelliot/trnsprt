package app.abfahrt.data

import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot

object Geo {
    private const val EARTH = 6_371_000.0

    /** Equirectangular distance. The error within Berlin is below a metre per kilometre. */
    fun metres(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val x = Math.toRadians(lon2 - lon1) * cos(Math.toRadians((lat1 + lat2) / 2))
        return hypot(Math.toRadians(lat2 - lat1), x) * EARTH
    }
}

/** Grid over the city. The pipeline writes the same cell numbers into the stop table. */
internal object Grid {
    private const val ROW = 10_000

    fun cell(lat: Double, lon: Double): Int = floor(lat * 200).toInt() * ROW + floor(lon * 125).toInt()

    fun neighbourhood(lat: Double, lon: Double): IntArray {
        val c = cell(lat, lon)
        return IntArray(9) { c + (it / 3 - 1) * ROW + (it % 3 - 1) }
    }
}
