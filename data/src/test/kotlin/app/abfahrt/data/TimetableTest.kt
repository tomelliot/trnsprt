package app.abfahrt.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
class TimetableTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun at(text: String) = LocalDateTime.parse(text).atZone(BERLIN).toEpochSecond()

    private fun TransitDb.times(station: Int, from: String, minutes: Long) =
        detail(station)!!.let { departures(it, at(from), at(from) + minutes * 60) }.map { Instant.ofEpochSecond(it.time).atZone(BERLIN).toLocalDateTime().toString() }

    /** 1 March 2027 is a Monday. Day 0 is 1 March. */
    private fun feed(days: Int = 10) = TestFeed("a", LocalDate.of(2027, 3, 1), days)

    @Test
    fun `trips after midnight belong to the previous service day`() {
        val f = feed()
        val a = f.station("A")
        f.pattern("N1", Mode.BUS, 0, "B", listOf(a to 0), listOf(TestFeed.Trip(23 * 60 + 50, setOf(0)), TestFeed.Trip(24 * 60 + 10, setOf(0)), TestFeed.Trip(5, setOf(1)), TestFeed.Trip(5, setOf(2))))
        f.write(tmp.newFile()).use { db ->
            assertEquals(listOf("2027-03-01T23:50", "2027-03-02T00:05", "2027-03-02T00:10"), db.times(a, "2027-03-01T23:45:00", 60))
            assertEquals(listOf("2027-03-02T00:05", "2027-03-02T00:10"), db.times(a, "2027-03-02T00:01:00", 60))
        }
    }

    @Test
    fun `a trip runs only on the days in its set`() {
        val f = feed()
        val a = f.station("A")
        // Weekday service, removed on day 2, added on Saturday (day 5).
        f.pattern("U1", Mode.SUBWAY, 0, "B", listOf(a to 3), listOf(TestFeed.Trip(600, setOf(0, 1, 3, 4, 5))))
        f.write(tmp.newFile()).use { db ->
            assertEquals(listOf("2027-03-02T10:03"), db.times(a, "2027-03-02T10:00:00", 30))
            assertEquals(emptyList<String>(), db.times(a, "2027-03-03T10:00:00", 30))
            assertEquals(listOf("2027-03-06T10:03"), db.times(a, "2027-03-06T10:00:00", 30))
        }
    }

    @Test
    fun `nothing runs outside the feed, and late trips of the last day still do`() {
        val f = feed(days = 2)
        val a = f.station("A")
        f.pattern("U1", Mode.SUBWAY, 0, "B", listOf(a to 0), listOf(TestFeed.Trip(600, setOf(0, 1)), TestFeed.Trip(25 * 60, setOf(0, 1))))
        f.write(tmp.newFile()).use { db ->
            assertEquals(emptyList<String>(), db.times(a, "2027-02-28T09:30:00", 60))
            assertEquals(listOf("2027-03-03T01:00"), db.times(a, "2027-03-03T00:30:00", 60))
            assertEquals(emptyList<String>(), db.times(a, "2027-03-03T09:30:00", 60))
            assertTrue(db.feed.expiresSoon(LocalDate.of(2027, 2, 23)))
            assertTrue(!db.feed.expiresSoon(LocalDate.of(2027, 2, 22)))
        }
    }

    @Test
    fun `times follow the clock change`() {
        // Clocks go forward at 02:00 on 28 March 2027. GTFS counts from noon minus 12 hours.
        val f = TestFeed("a", LocalDate.of(2027, 3, 28), 1)
        val a = f.station("A")
        f.pattern("N1", Mode.BUS, 0, "B", listOf(a to 0), listOf(TestFeed.Trip(8 * 60, setOf(0))))
        f.write(tmp.newFile()).use { db -> assertEquals(listOf("2027-03-28T08:00"), db.times(a, "2027-03-28T07:30:00", 60)) }
    }

    @Test
    fun `keys are unique and do not depend on the window`() {
        val f = feed()
        val a = f.station("A")
        f.pattern("M4", Mode.TRAM, 0, "B", listOf(a to 0), listOf(TestFeed.Trip(600, setOf(0))))
        f.pattern("M4", Mode.TRAM, 0, "C", listOf(a to 0), listOf(TestFeed.Trip(600, setOf(0)), TestFeed.Trip(610, setOf(0))))
        f.write(tmp.newFile()).use { db ->
            val detail = db.detail(a)!!
            val wide = db.departures(detail, at("2027-03-01T09:00:00"), at("2027-03-01T11:00:00"))
            val narrow = db.departures(detail, at("2027-03-01T10:00:00"), at("2027-03-01T10:05:00"))
            assertEquals(3, wide.map { it.key }.toSet().size)
            assertEquals(wide.take(2).map { it.key to it.terminus }, narrow.map { it.key to it.terminus })
            assertNotEquals(narrow[0].key, narrow[1].key)
        }
    }
}
