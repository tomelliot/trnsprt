package app.abfahrt.realtime

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * One request, or a refresh that sent none. [result] is "OK", the label of an error, "cancelled", or "skipped: " with the
 * reason. [bytes] is the size of the unpacked answer.
 */
data class RequestEntry(val time: Long, val tap: Boolean, val result: String, val ms: Long? = null, val bytes: Int? = null) {
    val skipped get() = result.startsWith(SKIPPED)

    internal fun line() = "$time,${if (tap) "tap" else "auto"},$result,${ms ?: ""},${bytes ?: ""}"

    internal companion object {
        const val OK = "OK"
        const val CANCELLED = "cancelled"
        const val SKIPPED = "skipped: "

        /** Null for a line that the end of the app cut off. */
        fun parse(line: String): RequestEntry? {
            val f = line.split(',')
            if (f.size != 5 || f[2].isEmpty()) return null
            return RequestEntry(f[0].toLongOrNull() ?: return null, f[1] == "tap", f[2], f[3].toLongOrNull(), f[4].toIntOrNull())
        }
    }
}

/**
 * [answered] of [sent] requests since [since] got an answer that the app could read. Half of those took up to [median] ms and
 * 95% up to [p95] ms. Requests without a connection are only in [failures], because they say nothing about the service.
 */
data class RequestSummary(val since: Long, val sent: Int, val answered: Int, val median: Long?, val p95: Long?, val failures: List<Pair<String, Int>>)

/**
 * The requests to the live service, in a file on the phone. It has no stations, because over time they show where someone has
 * been. The oldest half goes when the file has [maxBytes].
 */
class RequestLog(private val file: File, private val scope: CoroutineScope, private val maxBytes: Long = 512 * 1024, private val now: () -> Long = { System.currentTimeMillis() / 1000 }) {
    /** One thread at a time, so entries keep their order and a summary has all entries before it. */
    private val io = Dispatchers.IO.limitedParallelism(1)

    internal fun add(tap: Boolean, result: String, ms: Long? = null, bytes: Int? = null) {
        val entry = RequestEntry(now(), tap, result, ms, bytes)
        scope.launch(io) {
            runCatching {
                file.parentFile?.mkdirs()
                file.appendText(entry.line() + "\n")
                if (file.length() > maxBytes) halve()
            }
        }
    }

    private fun halve() {
        val lines = file.readLines()
        val tmp = File(file.path + ".tmp")
        tmp.writeText(lines.drop(lines.size / 2).joinToString("") { "$it\n" })
        tmp.renameTo(file)
    }

    private fun read() = runCatching { file.readLines().mapNotNull(RequestEntry::parse) }.getOrDefault(emptyList())

    /** The last [days] days, or null without any request in them. */
    suspend fun summary(days: Int = 7): RequestSummary? = withContext(io) { summarise(read(), now() - days * 86_400L) }

    /** The whole log as CSV with a header. */
    suspend fun csv(): String = withContext(io) { read().joinToString("", "$HEADER\n") { it.line() + "\n" } }

    internal companion object {
        const val HEADER = "time,trigger,result,ms,bytes"

        fun summarise(all: List<RequestEntry>, from: Long): RequestSummary? {
            val sent = all.filter { it.time >= from && !it.skipped && it.result != RequestEntry.CANCELLED }
            if (sent.isEmpty()) return null
            val times = sent.filter { it.result == RequestEntry.OK }.mapNotNull { it.ms }.sorted()
            // The nearest rank: the smallest time that this share of the answers did not exceed.
            fun rank(percent: Int) = times.getOrNull((times.size * percent + 99) / 100 - 1)
            val failures = sent.filter { it.result != RequestEntry.OK }.groupingBy { it.result }.eachCount().toList().sortedByDescending { it.second }
            return RequestSummary(sent.minOf { it.time }, sent.count { it.result != RealtimeError.Offline.label }, sent.count { it.result == RequestEntry.OK }, rank(50), rank(95), failures)
        }
    }
}

/** Tells the client below the repository whether someone asked for the refresh. */
internal class Trigger(val tap: Boolean) : AbstractCoroutineContextElement(Trigger) {
    companion object Key : CoroutineContext.Key<Trigger>
}
