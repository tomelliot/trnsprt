package app.abfahrt.realtime

import app.abfahrt.data.Line
import app.abfahrt.data.LineDirection
import app.abfahrt.data.Mode
import app.abfahrt.data.Platform
import app.abfahrt.data.ScheduledDeparture
import app.abfahrt.data.Station
import app.abfahrt.data.StationDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardTest {
    private val line = Line(1, "U2", Mode.SUBWAY, 0, 0, 0, false)
    private val west = LineDirection(1, 0, line, "Ruhleben", "ruhleben", setOf("ruhleben", "theodor heuss platz"))
    private val east = LineDirection(2, 1, line, "Pankow", "pankow", setOf("pankow"))
    private val p1 = Platform(0, "de:11000:900100003::1", "1")
    private val p2 = Platform(1, "de:11000:900100003::2", "2")
    private val station = StationDetail(Station(1, "A", "a", 0.0, 0.0, 2, 1, listOf("900100003")), listOf(west, east), listOf(p1, p2))
    private val t0 = 1_800_000_000L / 60 * 60

    private fun scheduled(key: Long, time: Long, d: LineDirection = west, terminus: String = d.terminus, norm: String = d.terminusNorm, p: Platform = if (d === west) p1 else p2) =
        ScheduledDeparture(key, d, time, terminus, norm, p)

    private fun live(key: Long, time: Long, predicted: Long?, cancelled: Boolean = false) = RealtimeDeparture(key, 1, time, predicted, cancelled, "Ruhleben", "1", false)
    private fun success(vararg d: RealtimeDeparture, at: Long = t0) = RealtimeResult.Success(at, at + 3600, true, d.toList(), emptyList())
    private fun combine(s: List<ScheduledDeparture>, r: RealtimeResult.Success?, now: Long) = Board.combine(s, r, station.byDirection, now)

    private fun trip(direction: String?, destination: String? = null, stop: String? = p1.gtfsId, time: Long = t0) =
        LiveTrip("U2", Mode.SUBWAY, time, time + 60, false, direction, destination, stop, "1", "1")

    @Test
    fun `a service stays for 60 seconds after it leaves`() {
        val s = listOf(scheduled(1, t0))
        assertFalse(combine(s, null, t0).single().hasLeft(t0))
        assertTrue(combine(s, null, t0 + 1).single().hasLeft(t0 + 1))
        assertEquals(1, combine(s, null, t0 + 60).size)
        assertEquals(0, combine(s, null, t0 + 61).size)
    }

    @Test
    fun `the 60 seconds count from the predicted time`() {
        val s = listOf(scheduled(1, t0))
        val r = success(live(1, t0, t0 + 300))
        assertFalse(combine(s, r, t0 + 200).single().hasLeft(t0 + 200))
        assertEquals(5, combine(s, r, t0 + 200).single().delay)
        assertEquals(1, combine(s, r, t0 + 360).size)
        assertEquals(0, combine(s, r, t0 + 361).size)
    }

    @Test
    fun `real time replaces the plan, and the rest stays scheduled`() {
        val out = combine(listOf(scheduled(1, t0 + 60), scheduled(2, t0 + 120)), success(live(1, t0 + 60, t0 + 240), live(9, t0 + 180, t0 + 180)), t0)
        assertEquals(listOf(2L, 9L, 1L), out.map { it.key })
        assertEquals(listOf(false, true, true), out.map { it.live })
    }

    @Test
    fun `cancelled departures keep their place and never count as gone`() {
        val out = combine(listOf(scheduled(1, t0 + 60), scheduled(2, t0 + 120)), success(live(1, t0 + 60, null, cancelled = true)), t0)
        assertEquals(listOf(1L, 2L), out.map { it.key })
        assertTrue(out[0].cancelled)
        assertFalse(out[0].hasLeft(t0 + 90))
    }

    @Test
    fun `old predictions are dropped in favour of the timetable`() {
        val out = combine(listOf(scheduled(1, t0 + 1200)), success(live(1, t0 + 1200, t0 + 1500)), t0 + 601)
        assertNull(out.single().predicted)
    }

    @Test
    fun `short workings name their terminus`() {
        val out = combine(listOf(scheduled(1, t0 + 60, terminus = "Theodor-Heuss-Platz", norm = "theodor heuss platz"), scheduled(2, t0 + 90)), null, t0)
        assertEquals(listOf("Theodor-Heuss-Platz", null), out.map { it.otherTerminus })
    }

    @Test
    fun `matching uses line, minute and direction`() {
        val s = listOf(scheduled(1, t0), scheduled(2, t0, east), scheduled(3, t0 + 60))
        val m = Matcher(station, s)
        assertEquals(2L, m.match(trip("S+U Pankow (Berlin)", stop = null))!!.first.key)
        assertEquals(1L, m.match(trip("Ruhleben"))!!.first.key)
        assertNull("another line", Matcher(station, s).match(trip("Ruhleben").copy(line = "U5")))
        assertNull("another mode", Matcher(station, s).match(trip("Ruhleben").copy(mode = Mode.BUS)))
        assertNull("another station", Matcher(station, s).match(trip("Ruhleben", stop = "de:11000:900000001::1")))
    }

    @Test
    fun `destination and platform settle unknown direction texts`() {
        val s = listOf(scheduled(1, t0), scheduled(2, t0, east))
        assertEquals(2L, Matcher(station, s).match(trip("Richtung Norden", "S+U Pankow (Berlin)", stop = null))!!.first.key)
        assertEquals(2L, Matcher(station, s).match(trip("Richtung Norden", stop = p2.gtfsId))!!.first.key)
        assertNull(Matcher(station, s).match(trip("Richtung Norden", stop = null)))
    }

    @Test
    fun `two trips in the same minute match two departures`() {
        val m = Matcher(station, listOf(scheduled(1, t0), scheduled(2, t0)))
        assertEquals(setOf(1L, 2L), setOf(m.match(trip("Ruhleben"))!!.first.key, m.match(trip("Ruhleben"))!!.first.key))
    }

    @Test
    fun `a trip that calls at two stops of a station counts once`() {
        val m = Matcher(station, listOf(scheduled(1, t0)))
        fun call(stop: Platform, minute: Int, id: String? = "a") = trip("Ruhleben", stop = stop.gtfsId, time = t0 + minute * 60).copy(id = id)
        assertEquals("the timetable knows the first call", listOf(call(p1, 0)), m.singleCalls(listOf(call(p1, 0), call(p2, 1))))
        assertEquals("the timetable knows none", listOf(call(p2, 11)), m.singleCalls(listOf(call(p1, 10), call(p2, 11))))
        assertEquals("a loop that comes back later", 2, m.singleCalls(listOf(call(p1, 0), call(p1, 30))).size)
        assertEquals("other trips", 3, m.singleCalls(listOf(call(p1, 0), call(p1, 1, "b"), call(p1, 1, null))).size)
    }

    @Test
    fun `an extra trip gets its direction without a timetable entry`() {
        val (d, direction) = Matcher(station, emptyList()).match(trip("U Theodor-Heuss-Platz (Berlin)"))!!
        assertEquals(west, direction)
        assertEquals("Theodor-Heuss-Platz", d.terminus)
    }
}
