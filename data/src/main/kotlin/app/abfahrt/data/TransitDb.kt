package app.abfahrt.data

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.time.LocalDate

/** Read-only access to the bundled transit database. Every method blocks; call it off the main thread. */
class TransitDb private constructor(private val db: SQLiteDatabase) : AutoCloseable {
    private val lines: Map<Int, Line>
    private val heads: Map<Int, Pair<String, String>>
    val daySets: DaySets
    val feed: FeedInfo

    init {
        val meta = HashMap<String, String>()
        db.rows("SELECT key, value FROM meta WHERE key <> 'day_sets'") { meta[getString(0)] = getString(1) }
        feed = FeedInfo(
            version = meta.getValue("feed_version"),
            validFrom = LocalDate.parse(meta.getValue("valid_from")),
            validTo = LocalDate.parse(meta.getValue("valid_to")),
            license = meta.getValue("license"),
            attribution = meta.getValue("attribution"),
            buildDate = BuildConfig.TRANSIT_BUILD_DATE,
        )
        lateinit var sets: ByteArray
        db.rows("SELECT value FROM meta WHERE key = 'day_sets'") { sets = getBlob(0) }
        daySets = DaySets(sets, meta.getValue("day_set_bytes").toInt(), LocalDate.parse(meta.getValue("base_date")), meta.getValue("days").toInt())

        val loaded = ArrayList<Line>()
        db.rows("SELECT id, name, mode, color, text_color, sort FROM line") {
            loaded += Line(getInt(0), getString(1), Mode.entries[getInt(2)], getInt(3) or OPAQUE, getInt(4) or OPAQUE, getInt(5), false)
        }
        val rail = loaded.filter { it.mode != Mode.BUS }.mapTo(HashSet()) { it.name }
        lines = loaded.associate { it.id to if (it.mode == Mode.BUS && it.name in rail) it.copy(replacement = true) else it }
        heads = HashMap<Int, Pair<String, String>>().also { m ->
            db.rows("SELECT id, name, norm FROM headsign") { m[getInt(0)] = getString(1) to getString(2) }
        }
    }

    fun station(id: Int): Station? = stations("WHERE id = $id").firstOrNull()

    fun stations(ids: Collection<Int>): List<Station> = if (ids.isEmpty()) emptyList() else stations("WHERE id IN (${ids.joinToString()})")

    fun stationsByNorm(norm: String): List<Station> = stations("WHERE norm = ?", norm)

    private fun stations(where: String, vararg args: String): List<Station> = buildList {
        db.rows("SELECT id, name, norm, lat, lon, modes, lines, api FROM station $where", *args) { add(readStation()) }
    }

    private fun Cursor.readStation() =
        Station(getInt(0), getString(1), getString(2), getDouble(3), getDouble(4), getInt(5), getInt(6), getString(7).split(',').filter { it.isNotEmpty() })

    fun detail(stationId: Int): StationDetail? {
        val station = station(stationId) ?: return null
        val platforms = ArrayList<Platform>()
        db.rows("SELECT idx, gtfs_id, platform FROM stop WHERE station_id = $stationId ORDER BY idx") {
            platforms += Platform(getInt(0), getString(1), getString(2))
        }
        val directions = ArrayList<LineDirection>()
        db.rows("SELECT sd.direction_id, d.line_id, d.side, sd.headsign_id, sd.termini FROM station_direction sd JOIN direction d ON d.id = sd.direction_id WHERE sd.station_id = $stationId") {
            val (name, norm) = heads.getValue(getInt(3))
            directions += LineDirection(getInt(0), getInt(2), lines.getValue(getInt(1)), name, norm, getString(4).split(',').mapTo(HashSet()) { heads.getValue(it.toInt()).second })
        }
        directions.sortWith(compareBy({ it.line.sort }, { it.line.name }, { it.side }))
        return StationDetail(station, directions, platforms)
    }

    /** Departures with [from] <= time <= [to] in epoch seconds, in time order. [only] limits the result to some directions. */
    fun departures(detail: StationDetail, from: Long, to: Long, only: Set<Int>? = null): List<ScheduledDeparture> = trace("db:departures") {
        val days = TimetableDecoder.days(from, to, daySets)
        if (days.isEmpty()) return emptyList()
        lateinit var blob: ByteArray
        db.rows("SELECT visits FROM timetable WHERE station_id = ${detail.station.id}") { blob = getBlob(0) }
        val visits = TimetableDecoder.visits(blob, days, daySets).groupBy { it.pattern }
        if (visits.isEmpty()) return emptyList()
        val found = ArrayList<ScheduledDeparture>()
        db.rows("SELECT id, direction_id, headsign_id, trips FROM pattern WHERE id IN (${visits.keys.joinToString()})") {
            val directionId = getInt(1)
            if (only == null || directionId in only) {
                val direction = detail.byDirection.getValue(directionId)
                val (name, norm) = heads.getValue(getInt(2))
                val trips = getBlob(3)
                for (v in visits.getValue(getInt(0))) {
                    TimetableDecoder.trips(trips, v, daySets) { found += ScheduledDeparture(0, direction, it, name, norm, detail.platforms[v.platform]) }
                }
            }
        }
        found.sortWith(compareBy({ it.time }, { it.direction.id }, { it.platform.index }, { it.terminusNorm }))
        return withKeys(found)
    }

    private fun withKeys(sorted: List<ScheduledDeparture>): List<ScheduledDeparture> {
        var previous = -1L
        var repeat = 0
        return sorted.map {
            val k = departureKey(it.time, it.direction.id, it.platform.index)
            repeat = if (k == previous) repeat + 1 else 0
            previous = k
            it.copy(key = k + repeat)
        }
    }

    /** Stations with a platform within [radius] metres, nearest first. The distance is to the nearest platform. */
    fun nearby(lat: Double, lon: Double, radius: Int = 500, limit: Int = 8): List<NearbyStation> = trace("db:nearby") {
        val best = HashMap<Int, Double>()
        db.rows("SELECT station_id, lat, lon FROM stop WHERE cell IN (${Grid.neighbourhood(lat, lon).joinToString()})") {
            val d = Geo.metres(lat, lon, getDouble(1), getDouble(2))
            val id = getInt(0)
            if (d <= radius && d < (best[id] ?: Double.MAX_VALUE)) best[id] = d
        }
        val order = best.entries.sortedWith(compareBy({ it.value }, { it.key })).take(limit)
        val byId = stations(order.map { it.key }).associateBy { it.id }
        return order.map { (id, d) -> NearbyStation(byId.getValue(id), d.toInt()) }
    }

    /** Metres from a position to the nearest platform of a station. */
    fun distance(stationId: Int, lat: Double, lon: Double): NearbyStation? {
        val station = station(stationId) ?: return null
        var best: NearbyStation? = null
        db.rows("SELECT lat, lon FROM stop WHERE station_id = $stationId") {
            val d = Geo.metres(lat, lon, getDouble(0), getDouble(1)).toInt()
            if (d < (best?.distance ?: Int.MAX_VALUE)) best = NearbyStation(station, d)
        }
        return best
    }

    /** Lines at a station in network order, without loading directions. */
    fun lines(stationId: Int): List<Line> = buildSet {
        db.rows("SELECT d.line_id FROM station_direction sd JOIN direction d ON d.id = sd.direction_id WHERE sd.station_id = $stationId") { add(lines.getValue(getInt(0))) }
    }.sortedWith(compareBy({ it.sort }, { it.name }))

    fun searchIndex(): SearchIndex {
        val stations = ArrayList<Station>(3000)
        val keys = ArrayList<List<String>>(3000)
        db.rows("SELECT id, name, norm, lat, lon, modes, lines, api, keys FROM station ORDER BY norm, id") {
            stations += readStation()
            keys += getString(8).split('|')
        }
        return SearchIndex(stations, keys)
    }

    override fun close() = db.close()

    companion object {
        private const val OPAQUE = 0xFF shl 24

        /** Minute (27 bits), direction (12), platform (7), repeat (4). */
        fun departureKey(time: Long, direction: Int, platform: Int): Long = (time / 60 shl 23) or (direction.toLong() shl 11) or (platform.toLong() shl 4)

        fun open(context: Context): TransitDb {
            val dir = File(context.noBackupFilesDir, "transit").apply { mkdirs() }
            val file = File(dir, "${BuildConfig.TRANSIT_SHA256.take(16)}.db")
            if (!file.exists()) {
                val part = File(dir, "new.part")
                context.assets.open("transit.db").use { i -> part.outputStream().use { i.copyTo(it, 1 shl 16) } }
                dir.listFiles()?.filter { it != part }?.forEach { it.delete() }
                check(part.renameTo(file)) { "Cannot move the transit database into place" }
            }
            return open(file)
        }

        fun open(file: File): TransitDb =
            TransitDb(SQLiteDatabase.openDatabase(file, SQLiteDatabase.OpenParams.Builder().addOpenFlags(SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS).build()))
    }
}

private inline fun SQLiteDatabase.rows(sql: String, vararg args: String, row: Cursor.() -> Unit) =
    rawQuery(sql, args).use { while (it.moveToNext()) it.row() }

/** A section in system traces. The macrobenchmarks read these. */
internal inline fun <T> trace(name: String, block: () -> T): T {
    android.os.Trace.beginSection(name)
    try {
        return block()
    } finally {
        android.os.Trace.endSection()
    }
}
