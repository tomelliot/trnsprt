package app.abfahrt.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

val BERLIN: ZoneId = ZoneId.of("Europe/Berlin")

/** Bit n of set s says whether the service runs on [base] + n days. */
class DaySets(private val bytes: ByteArray, private val stride: Int, private val base: LocalDate, private val days: Int) {
    fun dayIndex(date: LocalDate): Int {
        val n = date.toEpochDay() - base.toEpochDay()
        return if (n in 0 until days) n.toInt() else -1
    }

    fun runs(set: Int, day: Int): Boolean = bytes[set * stride + (day shr 3)].toInt() shr (day and 7) and 1 != 0
}

internal class VarintReader(private val b: ByteArray) {
    private var p = 0
    val more get() = p < b.size

    fun next(): Int {
        var v = 0
        var shift = 0
        while (true) {
            val x = b[p++].toInt()
            v = v or (x and 0x7F shl shift)
            if (x >= 0) return v
            shift += 7
        }
    }
}

/**
 * Timetable encoding
 *
 * A pattern is one sequence of stops with one set of offsets, one line-direction and one terminus. It stores its trips as
 * (start minute, day set) pairs. Offsets are stored once, inverted by station: a station's "visits" blob lists each pattern
 * that calls there with its offset, platform, first and last start, and the union of its day sets. A query reads that one
 * blob, skips the patterns that cannot match the time or the day, and loads trips only for the rest.
 */
internal object TimetableDecoder {
    /** One service day that overlaps the window. Minutes count from [origin], which is noon minus 12 hours (GTFS). */
    class Day(val index: Int, val origin: Long, val from: Int, val to: Int)

    class Visit(val pattern: Int, val offset: Int, val platform: Int, val days: List<Day>)

    private const val LAST_MINUTE = 32 * 60

    fun days(from: Long, to: Long, sets: DaySets): List<Day> {
        val date = Instant.ofEpochSecond(from).atZone(BERLIN).toLocalDate()
        return (-1L..1L).mapNotNull { shift ->
            val d = date.plusDays(shift)
            val index = sets.dayIndex(d)
            val origin = d.atTime(12, 0).atZone(BERLIN).toEpochSecond() - 12 * 3600
            val lo = Math.floorDiv(from - origin + 59, 60L).coerceAtLeast(0)
            val hi = Math.floorDiv(to - origin, 60L)
            if (index < 0 || hi < 0 || lo > LAST_MINUTE || lo > hi) null else Day(index, origin, lo.toInt(), hi.toInt())
        }
    }

    fun visits(blob: ByteArray, days: List<Day>, sets: DaySets): List<Visit> {
        val out = ArrayList<Visit>()
        val r = VarintReader(blob)
        var pattern = 0
        while (r.more) {
            pattern += r.next()
            val offset = r.next()
            val platform = r.next()
            val first = r.next() + offset
            val last = first + r.next()
            val union = r.next()
            val hit = days.filter { first <= it.to && last >= it.from && sets.runs(union, it.index) }
            if (hit.isNotEmpty()) out += Visit(pattern, offset, platform, hit)
        }
        return out
    }

    /** The offset of each pattern at a station. */
    fun offsets(blob: ByteArray): Map<Int, Int> {
        val out = HashMap<Int, Int>()
        val r = VarintReader(blob)
        var pattern = 0
        while (r.more) {
            pattern += r.next()
            out.putIfAbsent(pattern, r.next())
            repeat(4) { r.next() }
        }
        return out
    }

    inline fun trips(blob: ByteArray, visit: Visit, sets: DaySets, emit: (epochSecond: Long) -> Unit) {
        val r = VarintReader(blob)
        var start = 0
        while (r.more) {
            start += r.next()
            val set = r.next()
            val m = start + visit.offset
            for (d in visit.days) if (m in d.from..d.to && sets.runs(set, d.index)) emit(d.origin + m * 60L)
        }
    }
}
