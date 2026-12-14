package app.abfahrt.data

import android.database.sqlite.SQLiteDatabase
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate

/** Builds a small transit database with the production schema, so tests control dates, times and ids. */
class TestFeed(private val version: String, private val base: LocalDate, private val days: Int, private val idShift: Int = 0) {
    class Trip(val start: Int, val days: Set<Int>)

    private class S(val id: Int, val name: String, val lat: Double, val lon: Double)

    private val stations = ArrayList<S>()
    private val heads = ArrayList<String>()
    private val lines = ArrayList<Pair<String, Mode>>()
    private val dirs = ArrayList<Pair<Int, Int>>()
    private val sets = ArrayList<Set<Int>>()
    private val patterns = ArrayList<Triple<Int, Int, List<Trip>>>()
    private val visits = HashMap<Int, ArrayList<IntArray>>()
    private val termini = HashMap<Pair<Int, Int>, LinkedHashSet<Int>>()

    fun station(name: String, lat: Double = 52.5 + stations.size * 0.01, lon: Double = 13.4): Int {
        stations += S(stations.size + 1 + idShift, name, lat, lon)
        return stations.last().id
    }

    fun pattern(line: String, mode: Mode, side: Int, terminus: String, stops: List<Pair<Int, Int>>, trips: List<Trip>) = apply {
        val l = (line to mode).let { p -> lines.indexOf(p).takeIf { it >= 0 } ?: lines.also { it += p }.lastIndex }
        val d = (l to side).let { p -> dirs.indexOf(p).takeIf { it >= 0 } ?: dirs.also { it += p }.lastIndex }
        val h = heads.indexOf(terminus).takeIf { it >= 0 } ?: heads.also { it += terminus }.lastIndex
        val sorted = trips.sortedBy { it.start }
        patterns += Triple(d, h, sorted)
        for ((s, offset) in stops) {
            visits.getOrPut(s) { ArrayList() } += intArrayOf(patterns.size, offset, 0, sorted.first().start, sorted.last().start - sorted.first().start, set(sorted.flatMap { it.days }.toSet()))
            termini.getOrPut(s to d) { LinkedHashSet() } += h
        }
    }

    private fun set(s: Set<Int>) = sets.indexOf(s).takeIf { it >= 0 } ?: sets.also { it += s }.lastIndex

    fun write(file: File): TransitDb {
        file.delete()
        val db = SQLiteDatabase.openOrCreateDatabase(file, null)
        listOf(
            "CREATE TABLE meta(key TEXT PRIMARY KEY, value) WITHOUT ROWID",
            "CREATE TABLE line(id INTEGER PRIMARY KEY, name, mode, color, text_color, sort)",
            "CREATE TABLE headsign(id INTEGER PRIMARY KEY, name, norm)",
            "CREATE TABLE direction(id INTEGER PRIMARY KEY, line_id, side)",
            "CREATE TABLE station(id INTEGER PRIMARY KEY, name, norm, keys, lat, lon, modes, lines, api)",
            "CREATE TABLE timetable(station_id INTEGER PRIMARY KEY, visits BLOB)",
            "CREATE TABLE stop(station_id, idx, gtfs_id, platform, lat, lon, cell)",
            "CREATE TABLE station_direction(station_id, direction_id, headsign_id, trips, termini)",
            "CREATE TABLE pattern(id INTEGER PRIMARY KEY, direction_id, headsign_id, trips BLOB)",
        ).forEach(db::execSQL)
        patterns.forEachIndexed { i, (d, h, trips) ->
            val blob = ByteArrayOutputStream()
            var prev = 0
            for (t in trips) {
                blob.varint(t.start - prev)
                blob.varint(set(t.days))
                prev = t.start
            }
            db.execSQL("INSERT INTO pattern VALUES (?,?,?,?)", arrayOf<Any>(i + 1, d + 1 + idShift, h + 1, blob.toByteArray()))
        }
        val stride = (days + 7) / 8
        val bits = ByteArray(sets.size * stride)
        sets.forEachIndexed { i, s -> for (d in s) bits[i * stride + d / 8] = (bits[i * stride + d / 8].toInt() or (1 shl d % 8)).toByte() }
        val meta = mapOf<String, Any>(
            "feed_version" to version, "valid_from" to "$base", "valid_to" to "${base.plusDays(days - 1L)}", "base_date" to "$base", "days" to days,
            "license" to "CC BY 4.0", "attribution" to "VBB", "day_sets" to bits, "day_set_bytes" to stride,
        )
        for ((k, v) in meta) db.execSQL("INSERT INTO meta VALUES (?,?)", arrayOf(k, v))
        lines.forEachIndexed { i, (n, m) -> db.execSQL("INSERT INTO line VALUES (?,?,?,0,0,?)", arrayOf<Any>(i + 1, n, m.ordinal, i)) }
        heads.forEachIndexed { i, n -> db.execSQL("INSERT INTO headsign VALUES (?,?,?)", arrayOf<Any>(i + 1, n, Normalizer.normalizeDirection(n))) }
        dirs.forEachIndexed { i, (l, s) -> db.execSQL("INSERT INTO direction VALUES (?,?,?)", arrayOf<Any>(i + 1 + idShift, l + 1, s)) }
        for (s in stations) {
            val blob = ByteArrayOutputStream()
            var prev = 0
            for (v in visits[s.id].orEmpty()) {
                blob.varint(v[0] - prev)
                for (n in 1..5) blob.varint(v[n])
                prev = v[0]
            }
            db.execSQL("INSERT INTO timetable VALUES (?,?)", arrayOf<Any>(s.id, blob.toByteArray()))
            db.execSQL("INSERT INTO station VALUES (?,?,?,?,?,?,15,1,?)", arrayOf<Any>(s.id, s.name, Normalizer.normalize(s.name), Normalizer.normalize(s.name), s.lat, s.lon, "9${s.id}"))
            db.execSQL("INSERT INTO stop VALUES (?,0,?,'1',?,?,?)", arrayOf<Any>(s.id, "de:11000:9${s.id}::1", s.lat, s.lon, Grid.cell(s.lat, s.lon)))
        }
        for ((k, hs) in termini) db.execSQL("INSERT INTO station_direction VALUES (?,?,?,1,?)", arrayOf<Any>(k.first, k.second + 1 + idShift, hs.first() + 1, hs.joinToString(",") { "${it + 1}" }))
        db.close()
        return TransitDb.open(file)
    }

    private fun ByteArrayOutputStream.varint(value: Int) {
        var n = value
        while (n > 0x7F) {
            write(n and 0x7F or 0x80)
            n = n shr 7
        }
        write(n)
    }
}
