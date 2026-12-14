package app.abfahrt.realtime

import app.abfahrt.data.LineDirection
import app.abfahrt.data.ScheduledDeparture

/** One departure as the UI shows it: timetable and real-time data combined. Times are epoch seconds. */
data class Departure(
    val key: Long,
    val directionId: Int,
    val scheduled: Long,
    val predicted: Long?,
    val cancelled: Boolean,
    /** Set when the trip ends somewhere other than the main terminus of its direction. */
    val otherTerminus: String?,
    val platform: String?,
    val platformChanged: Boolean,
) {
    val time get() = predicted ?: scheduled
    val live get() = predicted != null

    /** Signed minutes between plan and prediction. */
    val delay get() = predicted?.let { Math.floorDiv(it - scheduled + 30, 60L).toInt() } ?: 0

    fun hasLeft(now: Long) = !cancelled && now > time

    /** A service that has left, or a cancelled one, stays for this long after its time. */
    fun visible(now: Long) = now - time <= LINGER

    companion object {
        const val LINGER = 60L
    }
}

object Board {
    /** Predictions older than this are no longer worth showing: the board falls back to the timetable. */
    const val MAX_AGE = 10 * 60L

    /**
     * Combines the timetable with the last real-time answer. A real-time entry replaces the scheduled one with the same key.
     * Scheduled departures without a counterpart stay, marked as not live. Times past their 60 seconds are dropped.
     */
    fun combine(scheduled: List<ScheduledDeparture>, live: RealtimeResult.Success?, directions: Map<Int, LineDirection>, now: Long): List<Departure> {
        val usable = live?.takeIf { now - it.fetchedAt <= MAX_AGE }
        val updates = usable?.departures.orEmpty().associateBy { it.key }
        val out = ArrayList<Departure>(scheduled.size + 8)
        val known = HashSet<Long>()
        for (s in scheduled) {
            known += s.key
            val u = updates[s.key]
            out += if (u != null) {
                u.toDeparture(directions[u.directionId] ?: s.direction)
            } else {
                Departure(s.key, s.direction.id, s.time, null, false, s.terminus.takeIf { s.terminusNorm != s.direction.terminusNorm }, s.platform.name.ifEmpty { null }, false)
            }
        }
        for (u in updates.values) if (u.key !in known) directions[u.directionId]?.let { out += u.toDeparture(it) }
        return out.filter { it.visible(now) }.sortedWith(compareBy({ it.time }, { it.key }))
    }

    private fun RealtimeDeparture.toDeparture(d: LineDirection) =
        Departure(key, directionId, scheduled, predicted, cancelled, terminus.takeIf { it != d.terminus }, platform, platformChanged)
}
