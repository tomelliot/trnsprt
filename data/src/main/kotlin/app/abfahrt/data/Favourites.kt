package app.abfahrt.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * One direction of one line at one station.
 * Identified by names and coordinates, because GTFS ids change between feeds. [stationId] and [directionId] are only
 * valid for the feed in [FavouriteList.feed] and are found again after a data update. A null [stationId] needs attention.
 */
@Serializable
data class Favourite(
    val stationName: String,
    val stationNorm: String,
    val lat: Double,
    val lon: Double,
    val line: String = "",
    val mode: Mode? = null,
    val terminus: String = "",
    val terminusNorm: String = "",
    val side: Int = 0,
    val stationId: Int? = null,
    val directionId: Int? = null,
) {
    val matched get() = stationId != null && directionId != null

    companion object {
        fun of(s: Station, d: LineDirection) = Favourite(s.name, s.norm, s.lat, s.lon, d.line.name, d.line.mode, d.terminus, d.terminusNorm, d.side, s.id, d.id)
    }
}

@Serializable
data class FavouriteList(val feed: String = "", val items: List<Favourite> = emptyList())

object FavouriteRemapper {
    /** A station may move this far between feeds and still count as the same one. */
    const val MAX_MOVE = 400.0

    /** Finds every favourite again in [db]. Unmatched ones stay in the list without ids. */
    fun remap(list: FavouriteList, db: TransitDb): FavouriteList =
        if (list.feed == db.feed.version) list else FavouriteList(db.feed.version, list.items.map { remap(it, db) })

    private fun remap(f: Favourite, db: TransitDb): Favourite {
        val station = findStation(f, db) ?: return f.copy(stationId = null, directionId = null)
        val candidates = db.detail(station.id)!!.directions.filter { it.line.name == f.line }
            .let { all -> all.filter { it.line.mode == f.mode }.ifEmpty { all } }
        val hit = candidates.filter { it.terminusNorm == f.terminusNorm }.minByOrNull { if (it.side == f.side) 0 else 1 }
            ?: candidates.singleOrNull { f.terminusNorm in it.termini }
        return f.copy(stationId = station.id, directionId = hit?.id)
    }

    private fun findStation(f: Favourite, db: TransitDb): Station? {
        fun move(s: Station) = Geo.metres(f.lat, f.lon, s.lat, s.lon)
        db.stationsByNorm(f.stationNorm).minByOrNull(::move)?.takeIf { move(it) <= MAX_MOVE }?.let { return it }
        // Renamed station: accept a neighbour that is all but in the same place and shares a word of the name.
        val words = f.stationNorm.split(' ').filter { it.length > 3 }.toSet()
        return db.nearby(f.lat, f.lon, radius = 120).map { it.station }.firstOrNull { s -> s.norm.split(' ').any { it in words } }
    }
}

/** Favourites in one small JSON file, replaced atomically on every change. */
class FavouriteStore(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true }
    private val state = MutableStateFlow(FavouriteList())
    val list: StateFlow<FavouriteList> = state.asStateFlow()

    constructor(context: Context) : this(File(context.filesDir, "favourites.json"))

    @Synchronized
    fun load(db: TransitDb) {
        val stored = runCatching { json.decodeFromString<FavouriteList>(file.readText()) }.getOrDefault(FavouriteList())
        // Entries without a line are whole stations from an early build.
        val mapped = FavouriteRemapper.remap(stored.copy(items = stored.items.filter { it.line.isNotEmpty() }), db)
        state.value = mapped
        if (mapped != stored) write(mapped)
    }

    @Synchronized
    fun toggle(favourite: Favourite) = update { items -> if (items.any { it.same(favourite) }) items.filterNot { it.same(favourite) } else items + favourite }

    @Synchronized
    fun remove(favourite: Favourite) = update { it - favourite }

    private fun update(change: (List<Favourite>) -> List<Favourite>) {
        val next = state.value.copy(items = change(state.value.items))
        state.value = next
        write(next)
    }

    private fun write(list: FavouriteList) {
        val tmp = File(file.path + ".tmp")
        tmp.writeText(json.encodeToString(list))
        tmp.renameTo(file)
    }

    private fun Favourite.same(o: Favourite) = stationId != null && stationId == o.stationId && directionId == o.directionId && line == o.line
}
