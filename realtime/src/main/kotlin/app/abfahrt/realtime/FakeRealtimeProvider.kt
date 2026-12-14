package app.abfahrt.realtime

import kotlinx.coroutines.delay
import java.time.Duration
import java.time.Instant
import kotlin.random.Random

/** Shares are between 0 and 1. The same [seed] gives every trip the same fate on every refresh. */
data class FakeConfig(
    val seed: Int = 1,
    val late: Double = 0.25,
    val early: Double = 0.08,
    val cancelled: Double = 0.05,
    val linesWithoutRealtime: Double = 0.1,
    val platformChange: Double = 0.03,
    val alerts: Double = 0.15,
    val latency: LongRange = 100L..3000L,
    val timeouts: Double = 0.05,
    val httpErrors: Double = 0.05,
)

/** Generates real-time data from the timetable, so every state can be shown without a network. */
class FakeRealtimeProvider(private val schedule: Schedule, private val config: FakeConfig = FakeConfig()) : RealtimeProvider {
    override val name = "fake"
    private val requests = Random(config.seed)

    override suspend fun departures(station: StationRef, from: Instant, window: Duration): RealtimeResult {
        if (!config.latency.isEmpty()) delay(config.latency.random(requests))
        val dice = requests.nextDouble()
        if (dice < config.timeouts) {
            delay(4000)
            return RealtimeResult.Failure(RealtimeError.Timeout)
        }
        if (dice < config.timeouts + config.httpErrors) return RealtimeResult.Failure(RealtimeError.Http(503, null))
        val until = from.epochSecond + window.seconds
        val departures = schedule.departures(station.detail, from.epochSecond - VbbRestProvider.MAX_DELAY, until).mapNotNull { s ->
            val r = Random(s.key * 31 + config.seed)
            val line = Random(s.direction.line.id * 7919 + config.seed)
            val fate = r.nextDouble()
            val cancelled = fate < config.cancelled
            val shift = when {
                fate < config.cancelled + config.late -> r.nextInt(1, 7)
                fate < config.cancelled + config.late + config.early -> -r.nextInt(1, 3)
                else -> 0
            }
            val blind = line.nextDouble() < config.linesWithoutRealtime
            val predicted = if (cancelled || blind) null else s.time + shift * 60
            val changed = r.nextDouble() < config.platformChange
            RealtimeDeparture(s.key, s.direction.id, s.time, predicted, cancelled && !blind, s.terminus, if (changed) "2" else s.platform.name, changed)
                .takeIf { (predicted ?: s.time) >= from.epochSecond - 60 }
        }
        return RealtimeResult.Success(from.epochSecond, until, departures.any { it.predicted != null }, departures, alertsFor(station))
    }

    override suspend fun alerts(station: StationRef): AlertsResult = AlertsResult.Success(alertsFor(station))

    private fun alertsFor(station: StationRef): List<Alert> = station.detail.directions.map { it.line }.distinct()
        .filter { Random(it.id * 104729 + config.seed).nextDouble() < config.alerts }
        .map { Alert("fake-${it.id}", it.id, disruption = it.id % 2 == 0, text = "${it.name}: Umleitung wegen Bauarbeiten. Nächster Halt 150 m in Fahrtrichtung.") }
}
