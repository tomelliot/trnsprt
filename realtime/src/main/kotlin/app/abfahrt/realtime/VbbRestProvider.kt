package app.abfahrt.realtime

import app.abfahrt.data.Mode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime

/** Real-time data from the community proxy for VBB HAFAS at v6.vbb.transport.rest. */
class VbbRestProvider internal constructor(private val api: VbbApi, private val schedule: Schedule) : RealtimeProvider {
    constructor(schedule: Schedule, userAgent: String, log: RequestLog? = null) : this(VbbApi(userAgent = userAgent, log = log), schedule)

    override val name = "v6.vbb.transport.rest"

    override suspend fun departures(station: StationRef, from: Instant, window: Duration): RealtimeResult = withContext(Dispatchers.Default) {
        try {
            val answers = coroutineScope { station.detail.station.apiIds.map { id -> async { api.departures(id, from, window) } }.awaitAll() }
            map(answers, station, from, window)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            RealtimeResult.Failure(e.toRealtimeError())
        }
    }

    /** The API sends alerts as remarks on departures, so this is one departures request. */
    override suspend fun alerts(station: StationRef): AlertsResult = when (val r = departures(station, Instant.now(), Duration.ofMinutes(60))) {
        is RealtimeResult.Success -> AlertsResult.Success(r.alerts)
        is RealtimeResult.Failure -> AlertsResult.Failure(r.error)
    }

    internal fun map(answers: List<DeparturesDto>, station: StationRef, from: Instant, window: Duration): RealtimeResult.Success {
        val until = from.epochSecond + window.seconds
        val matcher = Matcher(station.detail, schedule.departures(station.detail, from.epochSecond - MAX_DELAY, until))
        val departures = ArrayList<RealtimeDeparture>()
        val alerts = LinkedHashMap<Pair<String, Int>, Alert>()
        val seen = HashSet<List<Any?>>()
        val trips = LinkedHashMap<LiveTrip, DepartureDto>()
        for (dto in answers.flatMap { it.departures }) {
            val trip = dto.toTrip() ?: continue
            if (seen.add(listOf(trip.line, trip.stopId, trip.scheduled, trip.direction))) trips[trip] = dto
        }
        for (trip in matcher.singleCalls(trips.keys.toList())) {
            val dto = trips.getValue(trip)
            val (departure, direction) = matcher.match(trip) ?: continue
            departures += departure
            for (r in dto.remarks.orEmpty()) r.toAlert(direction.line.id)?.let { alerts.putIfAbsent(it.id to it.lineId, it) }
        }
        return RealtimeResult.Success(
            fetchedAt = from.epochSecond,
            until = until,
            realtimeAvailable = departures.any { it.predicted != null || it.cancelled },
            departures = departures,
            alerts = alerts.values.sortedByDescending { it.disruption },
        )
    }

    companion object {
        /** How far back to look for the planned time of a late trip. */
        const val MAX_DELAY = 3600L
    }
}

private val modes = mapOf("suburban" to Mode.SUBURBAN, "subway" to Mode.SUBWAY, "tram" to Mode.TRAM, "bus" to Mode.BUS)

internal fun DepartureDto.toTrip(): LiveTrip? {
    val planned = (plannedWhen ?: `when`)?.epoch() ?: return null
    val cancelled = cancelled == true
    return LiveTrip(
        line = line?.name ?: return null,
        mode = modes[line.product] ?: return null,
        scheduled = planned,
        // Without real-time data the API repeats the planned time in "when" and leaves "delay" null.
        predicted = if (cancelled || delay == null) null else `when`?.epoch(),
        cancelled = cancelled,
        direction = direction,
        destination = destination?.name,
        stopId = stop?.stationDHID ?: stop?.id,
        platform = platform,
        plannedPlatform = plannedPlatform,
        id = tripId,
    )
}

private fun String.epoch(): Long? = runCatching { OffsetDateTime.parse(this).toEpochSecond() }.getOrNull()

/** HIM1 is planned work and HIM2 a disruption. HIM0 is news and HIM3 a lift, which riders do not need on a line. */
internal fun RemarkDto.toAlert(lineId: Int): Alert? {
    val kind = icon?.type
    if (type != "warning" || kind == "HIM0" || kind == "HIM3") return null
    val clean = text?.let(::plainText)?.takeIf { it.isNotEmpty() } ?: return null
    return Alert(id ?: clean.hashCode().toString(), lineId, disruption = kind == "HIM2", text = clean)
}

private val links = Regex("<a\\b.*?</a>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
private val tags = Regex("<[^>]+>")
private val numeric = Regex("&#(\\d+);")
private val space = Regex("\\s+")

internal fun plainText(html: String): String = html.replace(links, "").replace(tags, " ")
    .replace(numeric) { it.groupValues[1].toInt().toChar().toString() }
    .replace("&amp;", "&").replace("&quot;", "\"").replace("&nbsp;", " ").replace("&gt;", ">").replace("&lt;", "<")
    .replace(space, " ").trim()
