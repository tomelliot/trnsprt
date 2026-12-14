package app.abfahrt.realtime

import app.abfahrt.data.ScheduledDeparture
import app.abfahrt.data.StationDetail
import kotlinx.serialization.Serializable
import java.time.Duration
import java.time.Instant

/** The static side of a station: what a provider needs to ask for it and to match the answer. */
class StationRef(val detail: StationDetail) {
    val id get() = detail.station.id
}

/** Scheduled departures from the bundled timetable, both ends in epoch seconds. */
fun interface Schedule {
    fun departures(station: StationDetail, from: Long, to: Long): List<ScheduledDeparture>
}

interface RealtimeProvider {
    /** Shown on the About screen. */
    val name: String

    /** Live departures for a station within a time window. Never throws, except for cancellation. */
    suspend fun departures(station: StationRef, from: Instant, window: Duration): RealtimeResult

    /** Service alerts affecting lines at a station. */
    suspend fun alerts(station: StationRef): AlertsResult
}

/**
 * One departure matched to a static line-direction. Times are epoch seconds.
 * [key] equals [ScheduledDeparture.key] when the trip is in the timetable.
 * [predicted] is null when the source has no prediction: the departure is then scheduled, not live.
 */
@Serializable
data class RealtimeDeparture(
    val key: Long,
    val directionId: Int,
    val scheduled: Long,
    val predicted: Long?,
    val cancelled: Boolean,
    val terminus: String,
    val platform: String?,
    val platformChanged: Boolean,
)

@Serializable
data class Alert(val id: String, val lineId: Int, val disruption: Boolean, val text: String)

sealed interface RealtimeResult {
    @Serializable
    data class Success(val fetchedAt: Long, val until: Long, val realtimeAvailable: Boolean, val departures: List<RealtimeDeparture>, val alerts: List<Alert>) : RealtimeResult

    data class Failure(val error: RealtimeError) : RealtimeResult
}

sealed interface AlertsResult {
    data class Success(val alerts: List<Alert>) : AlertsResult

    data class Failure(val error: RealtimeError) : AlertsResult
}

/** [label] is short enough to show as is. */
sealed interface RealtimeError {
    val label: String

    data object Offline : RealtimeError { override val label = "offline" }

    data object Timeout : RealtimeError { override val label = "timeout" }

    data object Malformed : RealtimeError { override val label = "JSON" }

    data class Http(val code: Int, val retryAfter: Duration?) : RealtimeError { override val label = "HTTP $code" }
}
