package app.abfahrt.realtime

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min

/** What is known about one station right now. [error] belongs to the last attempt and clears on success. */
data class StationRealtime(val data: RealtimeResult.Success? = null, val refreshing: Boolean = false, val error: RealtimeError? = null) {
    fun stale(now: Long) = data != null && now - data.fetchedAt > RealtimeRepository.STALE_AFTER
}

data class Health(val provider: String, val lastSuccess: Long? = null, val lastError: String? = null, val lastErrorAt: Long? = null)

/** Caches the last answer per station in memory and on disk, joins requests in flight and backs off when the service struggles. */
class RealtimeRepository(
    private val provider: RealtimeProvider,
    private val dir: File,
    private val scope: CoroutineScope,
    private val now: () -> Long = { System.currentTimeMillis() / 1000 },
    private val log: RequestLog? = null,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val states = ConcurrentHashMap<Int, MutableStateFlow<StationRealtime>>()
    private val inFlight = HashMap<Int, Deferred<Unit>>()
    private val parallel = Semaphore(3)
    private val sent = ArrayDeque<Long>()
    private var failures = 0
    private var blockedUntil = 0L

    /** True when the service itself asked for the pause. A pause after a timeout is the choice of the app. */
    private var refused = false

    private val _health = MutableStateFlow(Health(provider.name))
    val health: StateFlow<Health> = _health.asStateFlow()

    fun state(stationId: Int): StateFlow<StationRealtime> = flow(stationId)

    private fun flow(id: Int) = states.getOrPut(id) { MutableStateFlow(StationRealtime()) }

    /** Reads the answer of an earlier session, unless this session already has one. */
    suspend fun restore(stationId: Int) {
        val flow = flow(stationId)
        if (flow.value.data != null) return
        val stored = withContext(Dispatchers.IO) { runCatching { json.decodeFromString<RealtimeResult.Success>(file(stationId).readText()) }.getOrNull() } ?: return
        if (now() - stored.fetchedAt <= Board.MAX_AGE) flow.update { if (it.data == null) it.copy(data = stored) else it }
    }

    /**
     * Fetches a station unless its data is younger than [REFRESH_EVERY] and covers [window].
     * [force] skips that check for a refresh the user asked for. It skips the pause after a timeout as well,
     * but never one that the service asked for.
     */
    suspend fun refresh(station: StationRef, window: Duration, force: Boolean = false) {
        val job = synchronized(inFlight) {
            inFlight[station.id]?.also { if (force) skip(true, "already on its way") } ?: run {
                val t = now()
                val data = flow(station.id).value.data
                val fresh = data != null && t - data.fetchedAt < REFRESH_EVERY - 1 && data.until >= t + window.seconds - 2 * REFRESH_EVERY
                if (!force && fresh) return
                if (t < blockedUntil && (refused || !force)) return skip(force, "pause")
                if (!allowance(t, station.detail.station.apiIds.size)) return skip(force, "limit")
                scope.async(Trigger(force)) { fetch(station, window) }.also { d ->
                    inFlight[station.id] = d
                    d.invokeOnCompletion { synchronized(inFlight) { if (inFlight[station.id] === d) inFlight.remove(station.id) } }
                }
            }
        }
        job.await()
    }

    private fun skip(tap: Boolean, reason: String) {
        log?.add(tap, RequestEntry.SKIPPED + reason)
    }

    /** The service allows 100 requests a minute. The app stays below [PER_MINUTE]. */
    private fun allowance(t: Long, requests: Int): Boolean {
        while (sent.isNotEmpty() && t - sent.first() >= 60) sent.removeFirst()
        if (sent.size + requests > PER_MINUTE) return false
        repeat(requests) { sent += t }
        return true
    }

    private suspend fun fetch(station: StationRef, window: Duration) {
        val flow = flow(station.id)
        flow.update { it.copy(refreshing = true) }
        try {
            when (val result = parallel.withPermit { provider.departures(station, Instant.ofEpochSecond(now()), window) }) {
                is RealtimeResult.Success -> {
                    synchronized(inFlight) {
                        failures = 0
                        if (!refused) blockedUntil = 0
                    }
                    _health.update { it.copy(lastSuccess = now()) }
                    flow.value = StationRealtime(result)
                    withContext(Dispatchers.IO) { runCatching { store(station.id, result) } }
                }
                is RealtimeResult.Failure -> {
                    _health.update { it.copy(lastError = result.error.label, lastErrorAt = now()) }
                    flow.update { it.copy(error = result.error) }
                    backOff(result.error)
                }
            }
        } finally {
            flow.update { it.copy(refreshing = false) }
        }
    }

    private fun backOff(error: RealtimeError) = synchronized(inFlight) {
        val retryAfter = (error as? RealtimeError.Http)?.retryAfter?.seconds
        val pause = when {
            retryAfter != null -> retryAfter
            error is RealtimeError.Http && (error.code == 429 || error.code >= 500) || error is RealtimeError.Timeout -> {
                if (now() >= blockedUntil) failures++
                min(FIRST_PAUSE shl (failures - 1).coerceIn(0, 6), LONGEST_PAUSE)
            }
            else -> 0
        }
        if (pause > 0) {
            refused = error is RealtimeError.Http || refused && now() < blockedUntil
            blockedUntil = maxOf(blockedUntil, now() + pause)
        }
    }

    private fun file(id: Int) = File(dir, "$id.json")

    private fun store(id: Int, r: RealtimeResult.Success) {
        dir.mkdirs()
        val tmp = File(dir, "$id.tmp")
        tmp.writeText(json.encodeToString(r))
        tmp.renameTo(file(id))
    }

    companion object {
        /** Seconds. Equals the max-age the service sends. */
        const val REFRESH_EVERY = 30L

        /** One missed refresh plus the request timeout. */
        const val STALE_AFTER = 45L
        private const val PER_MINUTE = 80
        private const val FIRST_PAUSE = 5L
        private const val LONGEST_PAUSE = 300L
    }
}
