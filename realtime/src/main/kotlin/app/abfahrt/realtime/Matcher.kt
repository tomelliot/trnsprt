package app.abfahrt.realtime

import app.abfahrt.data.LineDirection
import app.abfahrt.data.Mode
import app.abfahrt.data.Normalizer
import app.abfahrt.data.ScheduledDeparture
import app.abfahrt.data.StationDetail
import app.abfahrt.data.TransitDb

/** A departure as a source reports it, before it is tied to the static data. Times are epoch seconds. */
data class LiveTrip(
    val line: String,
    val mode: Mode,
    val scheduled: Long,
    val predicted: Long?,
    val cancelled: Boolean,
    val direction: String?,
    val destination: String?,
    val stopId: String?,
    val platform: String?,
    val plannedPlatform: String?,
    val id: String? = null,
)

/**
 * Ties live trips to static line-directions: line name and mode, planned minute, then direction. The destination and the
 * platform settle trips whose direction text differs from the timetable ("Wedding, Virchow-Klinikum" for "Virchow-Klinikum").
 */
class Matcher(private val station: StationDetail, scheduled: List<ScheduledDeparture>) {
    private val byMinute = scheduled.groupBy { Triple(it.direction.line.name, it.direction.line.mode, it.time / 60) }
    private val platforms = station.platforms.associateBy { it.gtfsId }
    private val directionsAt = scheduled.groupBy({ it.platform.gtfsId to it.direction.line.id }, { it.direction })
    private val used = HashSet<Long>()

    fun match(trip: LiveTrip): Pair<RealtimeDeparture, LineDirection>? {
        if (!belongsHere(trip.stopId)) return null
        val names = names(trip)
        val hit = candidates(trip).filter { it.first.key !in used }.maxByOrNull { it.second }?.first
        if (hit != null) {
            used += hit.key
            return departure(trip, hit.key, hit.direction.id, hit.terminus, hit.platform.name) to hit.direction
        }
        val direction = directionOf(trip, names) ?: return null
        var key = TransitDb.departureKey(trip.scheduled, direction.id, platforms[trip.stopId]?.index ?: UNKNOWN_PLATFORM) + EXTRA
        while (!used.add(key)) key++
        return departure(trip, key, direction.id, terminusName(trip, direction), null) to direction
    }

    /**
     * Keeps one call of each trip, when it serves several stops of this station within a few minutes. The call that the
     * timetable knows wins, then the last one. The pipeline does the same for the timetable.
     */
    fun singleCalls(trips: List<LiveTrip>): List<LiveTrip> = trips.filter { it.id == null } + trips.filter { it.id != null }.groupBy { it.id }.values.flatMap { calls ->
        val groups = ArrayList<MutableList<LiveTrip>>()
        for (c in calls.sortedBy { it.scheduled }) {
            val last = groups.lastOrNull()
            if (last != null && c.scheduled - last.last().scheduled <= REPEAT) last += c else groups += mutableListOf(c)
        }
        groups.map { g -> g.lastOrNull { candidates(it).isNotEmpty() } ?: g.last() }
    }

    private fun candidates(trip: LiveTrip): List<Pair<ScheduledDeparture, Int>> {
        val names = names(trip)
        return byMinute[Triple(trip.line, trip.mode, trip.scheduled / 60)].orEmpty().map { it to score(it, names, trip.stopId) }.filter { it.second > 0 }
    }

    private fun names(trip: LiveTrip) = listOfNotNull(trip.direction, trip.destination).map(Normalizer::normalizeDirection)

    private fun score(s: ScheduledDeparture, names: List<String>, stopId: String?): Int =
        (if (s.terminusNorm in names) 4 else 0) + (if (s.platform.gtfsId == stopId) 2 else 0) + (if (names.any { it in s.direction.termini }) 1 else 0)

    /** For trips that are not in the timetable: extra trips, and diversions with a new planned time. */
    private fun directionOf(trip: LiveTrip, names: List<String>): LineDirection? {
        val candidates = station.directions.filter { it.line.name == trip.line && it.line.mode == trip.mode }
        return names.firstNotNullOfOrNull { n -> candidates.filter { it.terminusNorm == n }.singleOrNull() }
            ?: names.firstNotNullOfOrNull { n -> candidates.filter { n in it.termini }.singleOrNull() }
            ?: candidates.firstNotNullOfOrNull { c -> directionsAt[trip.stopId to c.line.id]?.distinct()?.singleOrNull() }
    }

    private fun terminusName(trip: LiveTrip, direction: LineDirection): String {
        val name = trip.direction ?: trip.destination ?: return direction.terminus
        return if (Normalizer.normalizeDirection(name) == direction.terminusNorm) direction.terminus else name.removeSuffix(" (Berlin)").removePrefix("S+U ").removePrefix("S ").removePrefix("U ")
    }

    private fun departure(t: LiveTrip, key: Long, direction: Int, terminus: String, staticPlatform: String?) = RealtimeDeparture(
        key = key,
        directionId = direction,
        scheduled = t.scheduled,
        predicted = t.predicted.takeIf { !t.cancelled },
        cancelled = t.cancelled,
        terminus = terminus,
        platform = t.platform ?: t.plannedPlatform ?: staticPlatform,
        platformChanged = t.platform != null && t.plannedPlatform != null && t.platform != t.plannedPlatform,
    )

    /** An interchange query also returns stops that belong to a neighbouring station in the static data. */
    private fun belongsHere(stopId: String?): Boolean = stopId == null || stopId in platforms || stopId.split(':').getOrNull(2) in station.station.apiIds

    private companion object {
        const val UNKNOWN_PLATFORM = 127
        const val EXTRA = 8L
        const val REPEAT = 5 * 60L
    }
}
