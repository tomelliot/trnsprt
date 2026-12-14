package app.abfahrt.realtime

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.io.InterruptedIOException
import java.time.Duration
import java.time.Instant
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * The part of the response the app reads. The spec (openapi/vbb-v6.json) types a departure as a bare object and points to
 * the hafas-client format, so these names are checked against the recorded fixtures. All fields that can be absent are nullable.
 */
@Serializable
internal data class DeparturesDto(val departures: List<DepartureDto>, val realtimeDataUpdatedAt: Long? = null)

@Serializable
internal data class DepartureDto(
    val tripId: String? = null,
    val stop: StopDto? = null,
    val `when`: String? = null,
    val plannedWhen: String? = null,
    val delay: Int? = null,
    val platform: String? = null,
    val plannedPlatform: String? = null,
    val direction: String? = null,
    val line: LineDto? = null,
    val remarks: List<RemarkDto>? = null,
    val destination: StopDto? = null,
    val cancelled: Boolean? = null,
)

@Serializable
internal data class StopDto(val id: String? = null, val name: String? = null, val stationDHID: String? = null)

@Serializable
internal data class LineDto(val name: String? = null, val product: String? = null)

@Serializable
internal data class RemarkDto(val type: String? = null, val id: String? = null, val text: String? = null, val icon: IconDto? = null)

@Serializable
internal data class IconDto(val type: String? = null)

internal class VbbHttpException(val code: Int, val retryAfter: Duration?) : IOException("HTTP $code")

/** Client for the one endpoint the app uses: GET /stops/{id}/departures. */
internal class VbbApi(private val base: HttpUrl = "https://v6.vbb.transport.rest/".toHttpUrl(), private val userAgent: String, private val log: RequestLog? = null) {
    // Answers took 0.5 to 3 s in December 2026, and some longer. The widget has 10 s for everything.
    private val http = OkHttpClient.Builder()
        .callTimeout(Duration.ofSeconds(7))
        .connectTimeout(Duration.ofSeconds(3))
        .retryOnConnectionFailure(true)
        .build()

    suspend fun departures(stopId: String, from: Instant, window: Duration): DeparturesDto {
        // The product filters work and are in the project's docs, but the spec does not list them for this endpoint.
        val url = base.newBuilder().addPathSegments("stops/$stopId/departures")
            .addQueryParameter("when", from.epochSecond.toString())
            .addQueryParameter("duration", window.toMinutes().toString())
            .addQueryParameter("results", "400")
            .addQueryParameter("remarks", "true")
            .addQueryParameter("language", "de")
            .apply { for ((product, on) in PRODUCTS) addQueryParameter(product, on.toString()) }
            .build()
        val tap = currentCoroutineContext()[Trigger]?.tap == true
        val start = System.nanoTime()
        var bytes: Int? = null
        fun record(result: String) = log?.add(tap, result, (System.nanoTime() - start) / 1_000_000, bytes)
        try {
            val answer = http.newCall(Request.Builder().url(url).header("User-Agent", userAgent).build()).await { response ->
                if (!response.isSuccessful) throw VbbHttpException(response.code, response.header("Retry-After")?.toLongOrNull()?.let(Duration::ofSeconds))
                parse(response.body.bytes().also { bytes = it.size }.decodeToString())
            }
            record(RequestEntry.OK)
            return answer
        } catch (e: Exception) {
            record(if (e is CancellationException) RequestEntry.CANCELLED else e.toRealtimeError().label)
            throw e
        }
    }

    companion object {
        private val PRODUCTS = listOf("suburban" to true, "subway" to true, "tram" to true, "bus" to true, "ferry" to false, "express" to false, "regional" to false)
        private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

        fun parse(body: String): DeparturesDto = json.decodeFromString(body)
    }
}

private suspend fun <T> Call.await(read: (Response) -> T): T = suspendCancellableCoroutine { c ->
    c.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) = c.resumeWithException(e)

        override fun onResponse(call: Call, response: Response) {
            val result = runCatching { response.use(read) }
            result.fold({ c.resume(it) }, { c.resumeWithException(it) })
        }
    })
}

internal fun Throwable.toRealtimeError(): RealtimeError = when (this) {
    is VbbHttpException -> RealtimeError.Http(code, retryAfter)
    is InterruptedIOException -> RealtimeError.Timeout
    is IOException -> RealtimeError.Offline
    else -> RealtimeError.Malformed
}
