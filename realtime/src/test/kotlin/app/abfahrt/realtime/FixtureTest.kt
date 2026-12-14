package app.abfahrt.realtime

import app.abfahrt.data.BERLIN
import app.abfahrt.data.Mode
import app.abfahrt.data.TransitDb
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime

/** Parses every recorded response and matches it to the timetable that ships in the app. */
@RunWith(RobolectricTestRunner::class)
class FixtureTest {
    private val db = TransitDb.open(RuntimeEnvironment.getApplication())
    private val provider = VbbRestProvider(VbbApi(userAgent = "test")) { s, a, b -> db.departures(s, a, b) }

    private fun text(name: String) = javaClass.getResource("/$name.json")!!.readText()
    private fun parse(name: String) = VbbApi.parse(text("departures-$name"))

    private fun station(query: String) = StationRef(db.detail(db.searchIndex().search(query).first().id)!!)

    private fun map(fixture: String, query: String): RealtimeResult.Success {
        val dto = parse(fixture)
        val from = dto.departures.mapNotNull { d -> d.plannedWhen?.let { OffsetDateTime.parse(it).toEpochSecond() } }.min()
        assumeTrue("The fixtures are older than the feed", !Instant.ofEpochSecond(from).atZone(BERLIN).toLocalDate().isBefore(db.feed.validFrom))
        return provider.map(listOf(dto), station(query), Instant.ofEpochSecond(from), Duration.ofHours(2))
    }

    @Test
    fun `a busy station matches completely`() {
        val total = parse("alexanderplatz-busy").departures.size
        val result = map("alexanderplatz-busy", "alexanderplatz")
        assertEquals(128, total)
        assertEquals(total, result.departures.size)
        assertEquals(total, result.departures.map { it.key }.toSet().size)
        assertTrue(result.realtimeAvailable)
        assertTrue("some departures have no prediction", result.departures.any { it.predicted == null && !it.cancelled })
        assertTrue(result.departures.any { it.predicted != null })
    }

    @Test
    fun `cancelled departures keep their planned time`() {
        val cancelled = map("wittenbergplatz-cancelled", "wittenbergplatz").departures.single { it.cancelled }
        assertNull(cancelled.predicted)
        val direction = db.detail(station("wittenbergplatz").id)!!.byDirection.getValue(cancelled.directionId)
        assertEquals("M29", direction.line.name)
        assertEquals("2026-12-13T22:02", Instant.ofEpochSecond(cancelled.scheduled).atZone(BERLIN).toLocalDateTime().toString())
    }

    @Test
    fun `a delay is the difference between plan and prediction`() {
        val late = map("pankow-delayed", "pankow").departures.maxOf { (it.predicted ?: it.scheduled) - it.scheduled }
        assertEquals(1860L, late)
    }

    @Test
    fun `platform changes are marked`() {
        assertTrue(map("ostkreuz-platform-change", "ostkreuz").departures.any { it.platformChanged })
    }

    @Test
    fun `work and disruptions become alerts, lifts and news do not`() {
        val result = map("mehringdamm-remarks", "mehringdamm")
        assertTrue(result.alerts.isNotEmpty())
        assertTrue(result.alerts.none { it.text.contains("Aufzug") || it.text.contains('<') || it.text.contains("&#") })
        val lines = result.alerts.map { a -> station("mehringdamm").detail.directions.first { it.line.id == a.lineId }.line.name }.toSet()
        assertEquals(setOf("248", "140"), lines)
    }

    @Test
    fun `an empty answer is a success`() {
        assertEquals(0, parse("memhardstr-empty").departures.size)
    }

    @Test
    fun `an error body does not parse as departures`() {
        assertTrue(runCatching { VbbApi.parse(text("error-unknown-stop")) }.isFailure)
    }

    @Test
    fun `API stop ids equal GTFS stop ids at 26 stations`() {
        val samples = Json.parseToJsonElement(text("stop-id-mapping")).jsonArray.map { it.jsonObject }
        assertTrue(samples.size >= 20)
        val stations = db.searchIndex().let { _ -> (1..4000).mapNotNull { db.station(it) } }
        var total = 0
        var matched = 0
        var repeated = 0
        for (s in samples) {
            val id = s.getValue("query").jsonPrimitive.content
            val candidates = stations.filter { id in it.apiIds }.map { db.detail(it.id)!! }
            for (row in s.getValue("departures").jsonArray.map { r -> r.jsonArray.map { it.jsonPrimitive.content } }) {
                val time = OffsetDateTime.parse(row[5]).toEpochSecond()
                assumeTrue("The fixtures are older than the feed", !Instant.ofEpochSecond(time).atZone(BERLIN).toLocalDate().isBefore(db.feed.validFrom))
                val detail = candidates.firstOrNull { d -> d.platforms.any { it.gtfsId == row[0] } } ?: stations.filter { it.apiIds.contains(row[0].split(':').getOrNull(2)) }.map { db.detail(it.id)!! }.firstOrNull() ?: continue
                total++
                if (db.departures(detail, time, time + 59).any { it.platform.gtfsId == row[0] && it.direction.line.name == row[1] }) matched++
                // The timetable keeps one call of a trip that serves two stops of a station.
                else if (db.departures(detail, time - 300, time + 359).any { it.platform.gtfsId != row[0] && it.direction.line.name == row[1] }) repeated++
            }
        }
        println("matched $matched of $total, other stop of the same trip $repeated")
        assertTrue(total > 1000)
        assertTrue("$matched of $total", matched >= total * 0.9)
        assertTrue("$matched and $repeated of $total", matched + repeated >= total * 0.98)
    }

    @Test
    fun `alert text is plain`() {
        assertEquals("A > B & C", plainText("A &#62; B &amp; C <a href=\"x\" target=\"_blank\">[MEHR/MORE]</a>"))
        assertNull(RemarkDto(type = "hint", text = "Fahrradmitnahme möglich").toAlert(1))
        assertFalse(RemarkDto(type = "warning", text = "x", icon = IconDto("HIM1")).toAlert(1)!!.disruption)
    }

    @Test
    fun `missing and unknown fields are tolerated`() {
        val dto = VbbApi.parse("""{"departures":[{"plannedWhen":"2026-12-13T22:02:00+01:00","line":{"name":"U2","product":"subway","x":1},"new":[]},{"when":null},{"plannedWhen":"2026-12-13T22:02:00+01:00","line":{"name":"RE1","product":"regional"}}]}""")
        val trips = dto.departures.mapNotNull { it.toTrip() }
        assertEquals(listOf("U2" to Mode.SUBWAY), trips.map { it.line to it.mode })
        assertNull(trips[0].predicted)
    }
}
