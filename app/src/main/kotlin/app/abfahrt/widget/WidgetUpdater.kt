package app.abfahrt.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.updateAll
import app.abfahrt.App
import app.abfahrt.AppGraph
import app.abfahrt.HomeModel
import app.abfahrt.Lane
import app.abfahrt.data.Line
import app.abfahrt.realtime.Board
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** One favourite line-direction. [times] is in time order. [lead] is the next service that still runs. */
data class WidgetRow(val stationId: Int, val station: String, val line: Line, val direction: String, val times: List<WidgetTime>, val lead: Long)

data class WidgetTime(val time: Long, val live: Boolean, val cancelled: Boolean)

data class WidgetStation(val id: Int, val name: String, val lines: List<Line>)

/** [updatedAt] is the age of the oldest real-time answer in use. [old] means that the times come from the timetable alone. */
data class WidgetState(val rows: List<WidgetRow>, val stations: List<WidgetStation>, val updatedAt: Long?, val old: Boolean, val drawnAt: Long)

/**
 * Fills both widgets. Times are clock times, so they stay true between redraws. A redraw is due when the first departure
 * on the widget has left, when the real-time data gets too old, or when the axis is [AXIS_AGE] old. The alarm for it does not
 * wake the phone.
 */
class WidgetUpdater(private val context: Context, private val graph: AppGraph) {
    val state = MutableStateFlow<WidgetState?>(null)

    /** Draws from the data at hand. Does nothing without a widget on the home screen. */
    fun redraw() = graph.scope.launch { if (any()) draw() }

    /** Fetches real-time data, then draws. [force] is for a tap on refresh. */
    suspend fun refresh(force: Boolean) {
        if (!any()) return
        val core = graph.ready.await()
        withTimeoutOrNull(8_000) {
            coroutineScope {
                for (id in stations().take(MAX_STATIONS)) launch { core.realtime.restore(id); core.boards.ref(id)?.let { core.realtime.refresh(it, HomeModel.WINDOW, force) } }
            }
        }
        draw()
    }

    suspend fun load(): WidgetState {
        val core = graph.ready.await()
        for (id in stations().take(MAX_STATIONS)) core.realtime.restore(id)
        val now = System.currentTimeMillis() / 1000
        val rows = ArrayList<WidgetRow>()
        val ages = ArrayList<Long?>()
        val byStation = graph.favourites.list.value.items.filter { it.matched }.groupBy { it.stationId!! }
        for ((id, items) in byStation.entries.take(MAX_STATIONS)) {
            val wanted = items.mapNotNullTo(HashSet()) { it.directionId }
            val board = core.boards.board(id, now, always = wanted) ?: continue
            val lanes = board.lanes.filter { it.key in wanted }
            lanes.mapNotNullTo(rows) { row(id, board.detail.station.name, it, now) }
            ages += board.fetchedAt
        }
        val stations = byStation.keys.mapNotNull { id -> core.db.station(id)?.let { WidgetStation(id, it.name, core.db.lines(id)) } }
        val oldest = if (ages.any { it == null }) null else ages.filterNotNull().minOrNull()
        return WidgetState(rows, stations, oldest, oldest == null || now - oldest > Board.MAX_AGE, now)
    }

    private fun row(id: Int, station: String, lane: Lane, now: Long): WidgetRow? {
        val lead = lane.lead(now) ?: return null
        val times = lane.departures.filter { !it.hasLeft(now) && it.time >= now }.map { WidgetTime(it.time, it.live, it.cancelled) }
        return WidgetRow(id, station, lane.direction.line, lane.label, times, lead.time)
    }

    private suspend fun draw() {
        val next = load()
        state.value = next
        DeparturesWidget().updateAll(context)
        ShortcutWidget().updateAll(context)
        schedule(next)
    }

    private fun schedule(s: WidgetState) {
        val now = System.currentTimeMillis() / 1000
        val due = listOfNotNull(s.rows.minOfOrNull { it.lead }?.plus(1), s.updatedAt?.takeIf { !s.old }?.plus(Board.MAX_AGE + 1), (now + AXIS_AGE).takeIf { s.rows.isNotEmpty() }).minOrNull() ?: return
        context.getSystemService(AlarmManager::class.java).setExact(AlarmManager.RTC, maxOf(due, now + 20) * 1000, pending())
    }

    private fun pending() = PendingIntent.getBroadcast(context, 0, Intent(context, RedrawReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun stations() = graph.favourites.list.value.items.filter { it.matched }.map { it.stationId!! }.distinct()

    private fun any(): Boolean {
        val m = AppWidgetManager.getInstance(context)
        return listOf(DeparturesWidgetReceiver::class.java, ShortcutWidgetReceiver::class.java).any { m.getAppWidgetIds(ComponentName(context, it)).isNotEmpty() }
    }

    companion object {
        private const val MAX_STATIONS = 4

        /** Seconds until the left edge of the axis is too far from now. */
        private const val AXIS_AGE = 300L
    }
}

class RedrawReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        val graph = (context.applicationContext as App).graph
        graph.scope.launch { try { graph.widgets.refresh(force = false) } finally { result.finish() } }
    }
}
