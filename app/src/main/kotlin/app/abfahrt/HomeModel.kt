package app.abfahrt

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.abfahrt.data.Favourite
import app.abfahrt.data.Geo
import app.abfahrt.data.NearbyStation
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Duration

/** One station on Home with the lanes that fit there. */
@Immutable
data class Block(
    val key: String,
    val stationId: Int,
    val name: String,
    /** "140 m", or "~150 m" while the position is not exact. */
    val distance: String?,
    val lanes: ImmutableList<Lane>,
    val freshness: Freshness,
    val old: Boolean,
    /** Directions without a place on Home. */
    val hidden: Int,
)

/**
 * SEARCHING: no position yet. REFINING: a position to work with, a better one on its way. DONE: the search has ended.
 * OFF: no permission. FAILED: no position and no fix.
 */
enum class Locating { SEARCHING, REFINING, DONE, OFF, FAILED }

@Immutable
data class HomeState(
    val favourites: ImmutableList<Block> = persistentListOf(),
    val nearby: ImmutableList<Block> = persistentListOf(),
    val lost: ImmutableList<Favourite> = persistentListOf(),
    val favouritesFirst: Boolean = true,
    val locating: Locating = Locating.SEARCHING,
    val timetableEnding: Boolean = false,
    val loaded: Boolean = false,
)

/** What Home shows, before departures are filled in. */
data class HomePlan(val favourites: List<PlannedStation>, val nearby: List<PlannedStation>, val favouritesFirst: Boolean)

/** [directions] is null when all directions are meant. [except] holds directions that another block already shows. */
data class PlannedStation(val id: Int, val directions: Set<Int>?, val except: Set<Int>, val place: NearbyStation?)

object HomeLogic {
    /** Within this distance of a favourite, favourites come first. */
    const val AT_FAVOURITE = 300
    const val NEARBY_LANES = 4

    /** Metres. A smaller move does not reorder the list. */
    private const val MOVE = 25.0

    fun distance(metres: Int, exact: Boolean) = if (exact) "$metres m" else "~${((metres + 25) / 50 * 50).coerceAtLeast(50)} m"

    /** Keeps the old coordinates for a small move, so that stations at a similar distance do not swap places. */
    fun better(old: Position?, next: Position): Position =
        if (old != null && Geo.metres(old.lat, old.lon, next.lat, next.lon) <= MOVE) next.copy(lat = old.lat, lon = old.lon) else next

    fun plan(favourites: List<Favourite>, nearby: List<NearbyStation>, located: Boolean, distance: (Int) -> NearbyStation?): HomePlan {
        val matched = favourites.filter { it.matched }
        val favouritePlans = matched.groupBy { it.stationId!! }.map { (id, items) ->
            PlannedStation(id, items.mapTo(LinkedHashSet()) { it.directionId!! }, emptySet(), if (located) distance(id) else null)
        }.sortedBy { it.place?.distance ?: 0 }
        val shown = favouritePlans.associateBy { it.id }
        val near = nearby.map { PlannedStation(it.station.id, null, shown[it.station.id]?.directions.orEmpty(), it) }
        val first = !located || near.isEmpty() || favouritePlans.any { (it.place?.distance ?: Int.MAX_VALUE) <= AT_FAVOURITE }
        return HomePlan(favouritePlans, near, first)
    }

    /**
     * Picks the lanes with the soonest departures. A pick stays until one of its lanes runs empty, so lanes do not swap
     * places on every refresh. The order on screen is the network order.
     */
    fun pick(lanes: List<Lane>, limit: Int, previous: Set<Int>?, now: Long): List<Lane> {
        if (lanes.size <= limit) return lanes
        previous?.let { p -> lanes.filter { it.key in p }.takeIf { it.size == limit }?.let { return it } }
        val soonest = lanes.sortedBy { it.lead(now)?.time ?: Long.MAX_VALUE }.take(limit).mapTo(HashSet()) { it.key }
        return lanes.filter { it.key in soonest }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class HomeModel(private val graph: AppGraph) : ViewModel() {
    private val _state = MutableStateFlow(HomeState())
    val state: StateFlow<HomeState> = _state.asStateFlow()

    private val position = MutableStateFlow<Position?>(null)
    private val visible = MutableStateFlow<Set<Int>>(emptySet())
    private val picks = HashMap<String, Set<Int>>()
    private var atTop = true
    private val searching = MutableStateFlow(true)
    private var locating: Job? = null

    /** Keeps [state] current. Runs while the app is visible. */
    suspend fun run() = withContext(Dispatchers.Default) {
        if (position.value == null) position.value = graph.location.cached()
        val core = graph.ready.await()
        combine(position, searching, core.favourites.list) { p, s, f -> Triple(p, s, f.items) }.collectLatest { (p, s, items) -> follow(core, p, s, items) }
    }

    /** Looks for a new position. Called whenever Home comes to the foreground. */
    fun locate() {
        locating?.cancel()
        locating = viewModelScope.launch(Dispatchers.Default) {
            searching.value = true
            graph.location.positions().collect { next -> position.value = HomeLogic.better(position.value, next) }
            searching.value = false
        }
    }

    /** Called when the user has answered the permission prompt with no. */
    fun refused() {
        graph.asking = false
        searching.value = false
    }

    fun onVisible(stations: Set<Int>, top: Boolean) {
        visible.value = stations
        atTop = top
    }

    /** Keeps real-time data of the visible stations fresh. Runs while Home is on screen. */
    suspend fun poll() = withCore { core ->
        visible.collectLatest { ids ->
            delay(120) // Skips stations that only fly past while scrolling.
            while (true) {
                coroutineScope { for (id in ids) launch { core.boards.ref(id)?.let { core.realtime.refresh(it, WINDOW) } } }
                delay(POLL)
            }
        }
    }

    /** Fetches the visible stations now, for a pull or a tap. Returns when all answers are in. */
    suspend fun refresh() = withCore { core ->
        coroutineScope { for (id in visible.value) launch { core.boards.ref(id)?.let { core.realtime.refresh(it, WINDOW, force = true) } } }
    }

    fun forget(favourite: Favourite) = graph.scope.launch(Dispatchers.IO) { graph.favourites.remove(favourite) }

    private suspend fun withCore(block: suspend (Core) -> Unit) = block(graph.ready.await())

    private suspend fun follow(core: Core, p: Position?, searching: Boolean, items: List<Favourite>) = coroutineScope {
        val near = p?.let { core.db.nearby(it.lat, it.lon) }.orEmpty()
        var plan = HomeLogic.plan(items, near, p != null) { id -> p?.let { core.db.distance(id, it.lat, it.lon) } }
        if (!atTop) plan = plan.copy(favouritesFirst = _state.value.favouritesFirst)
        val stations = (plan.favourites + plan.nearby).distinctBy { it.id }
        val ending = core.db.feed.expiresSoon(java.time.LocalDate.now(app.abfahrt.data.BERLIN))
        val lost = items.filterNot { it.matched }.toImmutableList()

        val locating = when {
            !graph.location.permitted -> if (graph.location.asked && !graph.asking) Locating.OFF else Locating.SEARCHING
            searching -> if (p == null) Locating.SEARCHING else Locating.REFINING
            else -> if (p == null) Locating.FAILED else Locating.DONE
        }

        fun render() {
            val now = System.currentTimeMillis() / 1000
            _state.value = HomeState(
                favourites = plan.favourites.mapNotNull { block(core, it, "f", now, p?.exact == true) }.toImmutableList(),
                nearby = plan.nearby.mapNotNull { block(core, it, "n", now, p?.exact == true) }.filter { it.lanes.isNotEmpty() }.toImmutableList(),
                lost = lost,
                favouritesFirst = plan.favouritesFirst,
                locating = locating,
                timetableEnding = ending,
                loaded = true,
            )
        }
        for (s in stations) launch { core.realtime.restore(s.id) }
        val changes = if (stations.isEmpty()) flow { emit(Unit) } else combine(stations.map { core.realtime.state(it.id) }) { }
        // The second source moves departures out of the list as time passes.
        combine(changes, ticks()) { _, _ -> }.flowOn(Dispatchers.Default).collectLatest { render() }
    }

    private fun ticks() = flow {
        while (true) {
            emit(Unit)
            delay(15_000)
        }
    }

    private fun block(core: Core, s: PlannedStation, prefix: String, now: Long, exact: Boolean): Block? {
        val board = core.boards.board(s.id, now, always = s.directions.orEmpty()) ?: return null
        val lanes = board.lanes.filter { (s.directions == null || it.key in s.directions) && it.key !in s.except && it.lead(now) != null }
        val key = "$prefix${s.id}"
        val picked = if (s.directions != null) lanes else HomeLogic.pick(lanes, HomeLogic.NEARBY_LANES, picks[key], now).also { l -> picks[key] = l.mapTo(HashSet()) { it.key } }
        return Block(key, s.id, board.detail.station.name, s.place?.let { HomeLogic.distance(it.distance, exact) }, picked.toImmutableList(), board.freshness, board.old, lanes.size - picked.size)
    }

    companion object {
        val WINDOW: Duration = Duration.ofMinutes(45)
        const val POLL = 30_000L
    }
}
