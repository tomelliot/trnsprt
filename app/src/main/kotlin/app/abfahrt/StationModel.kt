package app.abfahrt

import androidx.compose.runtime.Immutable
import app.abfahrt.data.Favourite
import app.abfahrt.data.Line
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Duration

@Immutable
data class LineGroup(val line: Line, val lanes: ImmutableList<Lane>, val alerts: ImmutableList<String>)

@Immutable
data class StationState(
    val name: String = "",
    val groups: ImmutableList<LineGroup> = persistentListOf(),
    val freshness: Freshness = Freshness.FRESH,
    val old: Boolean = false,
    val favouriteDirections: ImmutableSet<Int> = persistentSetOf(),
    val loaded: Boolean = false,
)

class StationModel(private val graph: AppGraph, private val id: Int) {
    private val _state = MutableStateFlow(StationState())
    val state: StateFlow<StationState> = _state.asStateFlow()

    /** Keeps [state] current. Runs while the screen is visible. */
    suspend fun run() {
        withContext(Dispatchers.Default) {
            val core = graph.ready.await()
            launch { core.realtime.restore(id) }
            val ticks = flow {
                while (true) {
                    emit(Unit)
                    delay(15_000)
                }
            }
            combine(core.realtime.state(id), core.favourites.list, ticks) { live, favourites, _ -> live to favourites.items.filter { it.stationId == id } }.collectLatest { (live, mine) ->
                val directions = mine.mapNotNull { it.directionId }.toImmutableSet()
                val now = System.currentTimeMillis() / 1000
                val board = core.boards.board(id, now, live, directions) ?: return@collectLatest
                _state.value = state(board, directions)
            }
        }
    }

    suspend fun poll() {
        val core = graph.ready.await()
        val ref = core.boards.ref(id) ?: return
        while (true) {
            core.realtime.refresh(ref, WINDOW)
            delay(HomeModel.POLL)
        }
    }

    /** Fetches the station now, for a pull or a tap. Returns when the answer is in. */
    suspend fun refresh() {
        val core = graph.ready.await()
        core.boards.ref(id)?.let { core.realtime.refresh(it, WINDOW, force = true) }
    }

    fun toggle(direction: Int) {
        graph.scope.launch(Dispatchers.IO) {
            val detail = graph.ready.await().boards.detail(id) ?: return@launch
            graph.favourites.toggle(Favourite.of(detail.station, detail.byDirection.getValue(direction)))
        }
    }

    companion object {
        val WINDOW: Duration = Duration.ofMinutes(60)

        fun state(board: StationBoard, directions: ImmutableSet<Int>) = StationState(
            name = board.detail.station.name,
            groups = board.lanes.groupBy { it.direction.line }.map { (line, lanes) -> LineGroup(line, lanes.toImmutableList(), board.alerts[line.id].orEmpty().map { it.text }.toImmutableList()) }.toImmutableList(),
            freshness = board.freshness,
            old = board.old,
            favouriteDirections = directions,
            loaded = true,
        )
    }
}
