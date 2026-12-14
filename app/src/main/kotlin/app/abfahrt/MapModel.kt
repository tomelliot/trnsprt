package app.abfahrt

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Density
import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import app.abfahrt.data.BERLIN
import app.abfahrt.data.Line
import app.abfahrt.data.Mode
import app.abfahrt.data.NetworkMap
import app.abfahrt.data.Way
import app.abfahrt.map.MapCamera
import app.abfahrt.map.MapText
import app.abfahrt.map.Route
import app.abfahrt.map.Scene
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZonedDateTime
import kotlin.math.hypot

/** The position on the map. [accuracy] is a radius in metres, and 0 for a position from an earlier time. */
@Immutable
data class Place(val x: Float, val y: Float, val accuracy: Float)

@Immutable
data class MapState(
    val scene: Scene? = null,
    val modes: Set<Mode> = Mode.entries.toSet(),
    val selected: Int? = null,
    /** The next departures of the selected station. Shown until a line is in focus. */
    val panel: Block? = null,
    /** All directions of the selected station, and the way of each on the map by direction. */
    val lanes: List<Lane> = emptyList(),
    val routes: Map<Int, Route> = emptyMap(),
    /** The only line that stays in focus. */
    val line: Line? = null,
    val termini: List<String> = emptyList(),
    /** True when [line] is in focus because no other line leaves the station. */
    val alone: Boolean = false,
    /** True until it is clear whether the station starts with one line or with the table. */
    val choosing: Boolean = false,
    val place: Place? = null,
    val locating: Locating = Locating.SEARCHING,
    /** True when the selection came from a search and the map has to go there. */
    val travel: Boolean = false,
)

/** What the scene depends on. */
private data class Want(val modes: Set<Mode>, val selected: Int?, val line: Line?, val travel: Boolean)

class MapModel(private val graph: AppGraph, context: Context, private val density: Density, private val clock: () -> Long = { System.currentTimeMillis() / 1000 }) : ViewModel() {
    private val app = context.applicationContext
    private val prefs by lazy { app.getSharedPreferences("map", Context.MODE_PRIVATE) }
    private val _state = MutableStateFlow(MapState())
    val state: StateFlow<MapState> = _state.asStateFlow()
    val camera = MapCamera(density.density)

    /** False after the system ended the app in the background. */
    var opened = false
        private set
    private var text: Deferred<MapText>? = null
    private var position: Position? = null

    /** A new visit starts with the default view. [station] is an ID, or null for the surroundings. */
    fun open(station: Int? = null) {
        opened = true
        camera.reset()
        _state.update { it.copy(modes = saved(), selected = null, panel = null, lanes = emptyList(), routes = emptyMap(), line = null, alone = false, choosing = station != null, place = null, locating = Locating.SEARCHING) }
        position = null
        station?.let(::show)
    }

    /** Selects a station from outside the map. Its modes come back when the filter hides them. */
    fun show(station: Int) {
        _state.update { it.copy(selected = station, panel = null, lanes = emptyList(), routes = emptyMap(), line = null, alone = false, choosing = true, travel = true) }
    }

    fun arrived() = _state.update { it.copy(travel = false) }

    /** A line that someone put in focus stays in focus when it stops at the station. */
    fun select(station: Int?) = _state.update { s ->
        if (station != null && s.selected == station) return@update s
        val net = s.scene?.net
        val line = s.line?.takeIf { l -> !s.alone && station != null && net != null && net.around(station - 1).any { l.id in net.sections[it].lines } }
        s.copy(selected = station, panel = null, lanes = emptyList(), routes = emptyMap(), line = line, alone = false, choosing = station != null, travel = false)
    }

    /** Shows only one line. The same line again, or null, ends that. */
    fun focus(line: Line?) = _state.update { it.copy(line = line.takeIf { l -> l != it.line }, termini = emptyList(), alone = false) }

    /** One step back: the line first, then the station. A line that came with the station goes with it. */
    fun undo() = _state.value.let { if (it.line != null && !it.alone) focus(null) else select(null) }

    fun toggle(mode: Mode) {
        _state.update { it.copy(modes = if (mode in it.modes) it.modes - mode else it.modes + mode, line = it.line?.takeIf { l -> l.mode != mode }) }
        prefs.edit { putInt("modes", _state.value.modes.sumOf { 1 shl it.ordinal }) }
    }

    private fun saved() = prefs.getInt("modes", -1).let { bits -> Mode.entries.filterTo(LinkedHashSet()) { bits and (1 shl it.ordinal) != 0 } }

    /** Keeps the scene current. Runs while the app is visible. */
    suspend fun run() = withContext(Dispatchers.Default) {
        val net = graph.network.await()
        val core = graph.ready.await()
        val write = (text ?: graph.scope.async { MapText(app, density) }.also { text = it }).await()
        var ways = emptyList<Way>()
        var waysFor = -1
        var waysAt = 0L
        _state.map { Want(it.modes, it.selected, it.line, it.travel) }.distinctUntilChanged().collectLatest { want ->
            val (modes, selected, line, travel) = want
            val now = clock()
            if (selected != null && (waysFor != selected || now - waysAt > WAYS_AGE)) {
                ways = core.db.ways(net, selected, now, now + 3600)
                waysFor = selected
                waysAt = now
            }
            if (line != null) _state.update { if (it.line == line) it.copy(termini = core.db.termini(line.id)) else it }
            // The lines that leave in the next hour. At night, when nothing runs, all lines of the station.
            val lines = if (selected == null) emptyList() else ways.map { net.lines.getValue(it.line) }.distinct().ifEmpty { core.db.lines(selected) }
            if (travel && lines.none { it.mode in modes }) {
                _state.update { s -> s.copy(modes = s.modes + lines.map { it.mode }) }
                return@collectLatest
            }
            if (selected != null && _state.value.choosing) {
                val only = if (line == null) single(ways.map { net.lines.getValue(it.line) }, modes) else null
                _state.update { if (it.selected == selected && it.line == line) it.copy(choosing = false, line = line ?: only, alone = only != null) else it }
                // The line changes what the scene needs, so this runs again.
                if (only != null) return@collectLatest
            }
            val scene = Scene.build(net, today(net), modes, write, selected?.let { it - 1 }, line?.let { setOf(it.id) } ?: lines.mapTo(HashSet()) { it.id })
            val routes = if (selected == null) emptyMap() else ways.filter { line == null || it.line == line.id }.associate { it.direction to Route(scene, selected - 1, it) }
            _state.update { if (it.modes == modes && it.selected == selected && it.line == line) it.copy(scene = scene, routes = routes) else it }
        }
    }

    /** Follows the position while the map is on the screen. */
    suspend fun follow() = withContext(Dispatchers.Default) {
        if (!graph.location.permitted) {
            _state.update { it.copy(locating = Locating.OFF) }
            return@withContext
        }
        val net = graph.network.await()
        if (position == null) (graph.location.last ?: graph.location.cached())?.let { at(net, it) }
        coroutineScope {
            launch {
                delay(LocationSource.TIMEOUT)
                _state.update { if (it.locating == Locating.DONE) it else it.copy(locating = if (it.place == null) Locating.FAILED else Locating.DONE) }
            }
            graph.location.follow().collect { at(net, it) }
        }
    }

    private fun at(net: NetworkMap, next: Position) {
        val old = _state.value.place
        position = next
        val place = net.place(next.lat, next.lon)?.let { (x, y) ->
            // A fix that only trembles leaves the point where it is.
            if (old != null && hypot(x - old.x, y - old.y) < TREMBLE) Place(old.x, old.y, next.accuracy) else Place(x, y, next.accuracy)
        }
        _state.update { it.copy(place = place, locating = if (next.confirmed && next.accuracy <= LocationSource.PRECISE || it.locating == Locating.DONE) Locating.DONE else Locating.REFINING) }
    }

    /** Fetches the selected station now, for a tap on its state. */
    suspend fun refresh() {
        val id = _state.value.selected ?: return
        val core = graph.ready.await()
        core.boards.ref(id)?.let { core.realtime.refresh(it, HomeModel.WINDOW, force = true) }
    }

    /** Fills the panel of the selected station and keeps its real-time data fresh. */
    suspend fun board() = withContext(Dispatchers.Default) {
        val core = graph.ready.await()
        _state.map { it.selected }.distinctUntilChanged().collectLatest { id ->
            if (id == null) return@collectLatest
            coroutineScope {
                launch { core.realtime.restore(id) }
                launch {
                    while (true) {
                        core.boards.ref(id)?.let { core.realtime.refresh(it, HomeModel.WINDOW) }
                        delay(HomeModel.POLL)
                    }
                }
                val ticks = flow {
                    while (true) {
                        emit(Unit)
                        delay(15_000)
                    }
                }
                combine(core.realtime.state(id), ticks) { live, _ -> live }.collect { live ->
                    val now = System.currentTimeMillis() / 1000
                    val b = core.boards.board(id, now, live) ?: return@collect
                    val lanes = b.lanes.filter { it.lead(now) != null }
                    val distance = position?.let { p -> core.db.distance(id, p.lat, p.lon)?.let { HomeLogic.distance(it.distance, p.exact) } }
                    val block = Block("m$id", id, b.detail.station.name, distance, lanes.toImmutableList(), b.freshness, b.old, 0)
                    _state.update { if (it.selected == id) it.copy(panel = block, lanes = lanes) else it }
                }
            }
        }
    }

    companion object {
        /** The line, when only one of the lines that leave is visible on the map. */
        fun single(leaving: List<Line>, modes: Set<Mode>): Line? = leaving.filter { it.mode in modes }.distinct().singleOrNull()

        /** Seconds. */
        private const val WAYS_AGE = 900

        /** Metres. */
        private const val TREMBLE = 6f

        /** Night services belong to the day before. */
        fun today(net: NetworkMap, now: ZonedDateTime = ZonedDateTime.now(BERLIN)) = net.dayIndex(now.minusHours(4).toLocalDate()).coerceAtLeast(0)
    }
}
