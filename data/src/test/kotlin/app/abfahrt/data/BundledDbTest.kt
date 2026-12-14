package app.abfahrt.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.system.measureNanoTime

/** Checks the database that ships in the app. */
@RunWith(RobolectricTestRunner::class)
class BundledDbTest {
    private val db = TransitDb.open(RuntimeEnvironment.getApplication())
    private val search = db.searchIndex()
    private fun find(q: String) = search.search(q).first()

    @Test
    fun `well-known lines have the right mode`() {
        val modes = search.search("Alexanderplatz").first().let { db.lines(it.id) }.filter { !it.replacement }.associate { it.name to it.mode }
        assertEquals(Mode.SUBWAY, modes["U2"])
        assertEquals(Mode.SUBURBAN, modes["S7"])
        assertEquals(Mode.TRAM, modes["M4"])
        assertEquals(Mode.BUS, modes["100"])
        assertTrue(db.lines(find("ostkreuz").id).any { it.name == "S41" })
        assertTrue(db.lines(find("zoologischer garten").id).any { it.name == "N1" && it.mode == Mode.BUS })
        assertTrue(db.lines(find("hermannplatz").id).any { it.name == "M29" && it.mode == Mode.BUS })
        assertTrue(db.lines(find("warschauer str").id).any { it.name == "M10" && it.mode == Mode.TRAM })
        assertTrue(search.search("a").flatMap { db.lines(it.id) }.none { it.name.startsWith("RE") || it.name.startsWith("RB") })
    }

    @Test
    fun `search finds stations the way people type them`() {
        assertEquals("Alexanderplatz", find("alex").name)
        assertEquals("Köpenick", find("koepenick").name)
        assertEquals("Köpenick", find("KÖPENICK").name)
        assertEquals("Warschauer Str.", find("warschauer straße").name)
        assertEquals("Warschauer Str.", find("S+U Warschauer").name)
        assertEquals("Hauptbahnhof", find("hbf").name)
        assertEquals("Zoologischer Garten", find("zoo").name)
    }

    @Test
    fun `alexanderplatz is one station with its main directions`() {
        val detail = db.detail(find("alexanderplatz").id)!!
        val u2 = detail.directions.filter { it.line.name == "U2" && !it.line.replacement }
        assertEquals(setOf("Ruhleben", "Pankow"), u2.map { it.terminus }.toSet())
        assertTrue("theodor heuss platz" in u2.first { it.terminus == "Ruhleben" }.termini)
        val noon = db.feed.validFrom.plusDays(5).atTime(12, 0).atZone(BERLIN).toEpochSecond()
        val deps = db.departures(detail, noon, noon + 3600)
        assertTrue("${deps.size}", deps.size in 150..500)
        assertEquals(deps.size, deps.map { it.key }.toSet().size)
    }

    @Test
    fun `queries are fast`() {
        val noon = db.feed.validFrom.plusDays(5).atTime(12, 0).atZone(BERLIN).toEpochSecond()
        val busy = listOf("alexanderplatz", "zoologischer garten", "hauptbahnhof", "schoneweide").map { db.detail(find(it).id)!! }
        repeat(20) { busy.forEach { db.departures(it, noon, noon + 3600) } }
        for (d in busy) println("departures ${d.station.name}: ${measureNanoTime { db.departures(d, noon, noon + 3600) } / 1000} us")
        repeat(20) { db.nearby(52.5219, 13.4132) }
        println("nearby: ${measureNanoTime { db.nearby(52.5219, 13.4132) } / 1000} us")
        println("search: ${measureNanoTime { search.search("str") } / 1000} us")
    }
}
