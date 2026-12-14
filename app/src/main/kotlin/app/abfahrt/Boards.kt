package app.abfahrt

import androidx.compose.runtime.Immutable
import app.abfahrt.data.LineDirection
import app.abfahrt.data.ScheduledDeparture
import app.abfahrt.data.StationDetail
import app.abfahrt.data.TransitDb
import app.abfahrt.realtime.Alert
import app.abfahrt.realtime.Board
import app.abfahrt.realtime.Departure
import app.abfahrt.realtime.RealtimeRepository
import app.abfahrt.realtime.StationRealtime
import app.abfahrt.realtime.StationRef
import app.abfahrt.realtime.VbbRestProvider
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import java.util.concurrent.ConcurrentHashMap

enum class Freshness { FRESH, REFRESHING, STALE, FAILED }

/** One line-direction with its departures in time order. */
@Immutable
data class Lane(val direction: LineDirection, val departures: ImmutableList<Departure>) {
    val key get() = direction.id
    val label get() = when (direction.line.name.takeIf { direction.terminus == "Ringbahn" }) {
        "S41" -> "Ringbahn ↻"
        "S42" -> "Ringbahn ↺"
        else -> direction.terminus
    }

    /** The next service that still runs and has not left. Only this one gets the large figure. */
    fun lead(now: Long): Departure? = departures.firstOrNull { !it.cancelled && !it.hasLeft(now) }
}

/** What one station looks like now. [waiting] is true while the first real-time answer is on its way. */
class StationBoard(val detail: StationDetail, val lanes: List<Lane>, val alerts: Map<Int, List<Alert>>, val freshness: Freshness, val old: Boolean, val fetchedAt: Long?)

/** Builds station boards from the timetable and the real-time cache. Blocking: call it off the main thread. */
class Boards(private val db: TransitDb, private val realtime: RealtimeRepository) {
    private class Window(val from: Long, val to: Long, val departures: List<ScheduledDeparture>)

    private val details = ConcurrentHashMap<Int, StationDetail>()
    private val windows = ConcurrentHashMap<Int, Window>()

    fun detail(id: Int): StationDetail? = details[id] ?: db.detail(id)?.also { details[id] = it }

    fun ref(id: Int): StationRef? = detail(id)?.let(::StationRef)

    /**
     * [always] lists directions that get a lane even without a departure in the next hour: they show the next one of the day.
     * When nothing at all leaves in the next hour, every direction gets its next departure.
     */
    fun board(id: Int, now: Long, state: StationRealtime = realtime.state(id).value, always: Set<Int> = emptySet()): StationBoard? {
        val detail = detail(id) ?: return null
        val all = Board.combine(scheduled(detail, now), state.data, detail.byDirection, now).filter { it.time <= now + SPAN }.groupBy { it.directionId }
        val late = if (all.isEmpty()) detail.byDirection.keys else always.filterTo(HashSet()) { it !in all }
        val extra = if (late.isEmpty()) emptyMap() else Board.combine(db.departures(detail, now, now + DAY, late), null, detail.byDirection, now).groupBy { it.directionId }
        val lanes = detail.directions.mapNotNull { d -> (all[d.id] ?: extra[d.id]?.take(3))?.let { Lane(d, it.toImmutableList()) } }
        val stale = state.stale(now)
        val freshness = when {
            state.refreshing -> Freshness.REFRESHING
            state.error != null -> Freshness.FAILED
            stale -> Freshness.STALE
            else -> Freshness.FRESH
        }
        return StationBoard(detail, lanes, state.data?.alerts.orEmpty().groupBy { it.lineId }, freshness, stale && !state.refreshing, state.data?.fetchedAt)
    }

    /** The timetable part is kept for a while, because it only moves with the clock. */
    private fun scheduled(detail: StationDetail, now: Long): List<ScheduledDeparture> {
        val w = windows[detail.station.id]
        if (w != null && w.from <= now - VbbRestProvider.MAX_DELAY && w.to >= now + SPAN) return w.departures
        val from = now - VbbRestProvider.MAX_DELAY - 60
        val to = now + SPAN + 600
        return db.departures(detail, from, to).also { windows[detail.station.id] = Window(from, to, it) }
    }

    companion object {
        const val SPAN = 3600L
        private const val DAY = 24 * 3600L
    }
}
