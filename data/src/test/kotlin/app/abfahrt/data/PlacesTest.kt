package app.abfahrt.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class PlacesTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val base = LocalDate.of(2027, 3, 1)
    private val trip = listOf(TestFeed.Trip(600, setOf(0)))

    /** Metres north of 52.5 as a latitude. */
    private fun north(m: Double) = 52.5 + Math.toDegrees(m / 6_371_000.0)

    @Test
    fun `nearby stops at 500 m, keeps 8 and sorts by distance`() {
        val f = TestFeed("a", base, 1)
        f.station("Just outside", north(501.0))
        f.station("Just inside", north(499.0))
        f.write(tmp.newFile()).use { db -> assertEquals(listOf("Just inside"), db.nearby(52.5, 13.4).map { it.station.name }) }

        val g = TestFeed("a", base, 1)
        (10 downTo 1).forEach { g.station("S$it", north(it * 45.0)) }
        g.write(tmp.newFile()).use { db ->
            val near = db.nearby(52.5, 13.4)
            assertEquals((1..8).map { "S$it" }, near.map { it.station.name })
            assertEquals(45.0, near[0].distance.toDouble(), 1.0)
        }
    }

    @Test
    fun `search ranks exact, prefix, word prefix, contains, then lines`() {
        fun s(id: Int, name: String, lines: Int) = Station(id, name, Normalizer.normalize(name), 0.0, 0.0, 0, lines, emptyList())
        val all = listOf(s(1, "Am Tegeler Hafen", 9), s(2, "Tegel", 1), s(3, "Tegeler Weg", 2), s(4, "Alt-Tegel", 5), s(5, "Tegelort", 4), s(6, "Mariategel", 9))
        val index = SearchIndex(all, all.map { listOf(it.norm) })
        assertEquals(listOf(2, 5, 3, 1, 4, 6), index.search("tegel").map { it.id })
        assertEquals(emptyList<Station>(), index.search("  "))
    }

    @Test
    fun `favourites survive new ids, a new main terminus and report what is gone`() {
        val v1 = TestFeed("v1", base, 1)
        val a = v1.station("Alexanderplatz")
        val b = v1.station("Bernauer Str.")
        v1.pattern("U2", Mode.SUBWAY, 0, "Ruhleben", listOf(a to 0), trip).pattern("U2", Mode.SUBWAY, 1, "Pankow", listOf(a to 0), trip)
            .pattern("M10", Mode.TRAM, 0, "Warschauer Str.", listOf(b to 0), trip).pattern("N40", Mode.BUS, 0, "Ostkreuz", listOf(b to 0), trip)
        val file = File(tmp.root, "favourites.json")
        val store = FavouriteStore(file)
        v1.write(tmp.newFile()).use { db ->
            store.load(db)
            fun add(id: Int, line: String, terminus: String) = db.detail(id)!!.let { d ->
                store.toggle(Favourite.of(d.station, d.directions.first { it.line.name == line && it.terminus == terminus }))
            }
            add(a, "U2", "Ruhleben")
            add(a, "U2", "Pankow")
            add(b, "M10", "Warschauer Str.")
            add(b, "N40", "Ostkreuz")
        }

        // New ids, stations in another order and moved by 100 m, M10 now ends at Ostkreuz most of the time, N40 is gone.
        val v2 = TestFeed("v2", base, 1, idShift = 50)
        v2.station("Zoologischer Garten", 52.6)
        val b2 = v2.station("Bernauer Str.", 52.511)
        val a2 = v2.station("Alexanderplatz", 52.501)
        v2.station("Alexanderplatz", 52.7)
        v2.pattern("U2", Mode.SUBWAY, 1, "Ruhleben", listOf(a2 to 0), trip).pattern("U2", Mode.SUBWAY, 0, "Pankow", listOf(a2 to 0), trip)
            .pattern("M10", Mode.TRAM, 0, "Ostkreuz", listOf(b2 to 0), trip).pattern("M10", Mode.TRAM, 0, "Warschauer Str.", listOf(b2 to 0), trip)
        v2.write(tmp.newFile()).use { db ->
            val next = FavouriteStore(file).apply { load(db) }.list.value
            assertEquals("v2", next.feed)
            assertEquals(listOf(a2, a2, b2, b2), next.items.map { it.stationId })
            assertEquals("Pankow", db.detail(a2)!!.byDirection.getValue(next.items[1].directionId!!).terminus)
            assertEquals("M10", db.detail(b2)!!.byDirection.getValue(next.items[2].directionId!!).line.name)
            assertTrue(next.items.take(3).all { it.matched })
            assertNull(next.items[3].directionId)
            assertFalse(next.items[3].matched)
            assertEquals("N40", next.items[3].line)
        }
    }

    @Test
    fun `toggle removes what it added`() {
        val f = TestFeed("a", base, 1)
        val a = f.station("A")
        f.pattern("U2", Mode.SUBWAY, 0, "Ruhleben", listOf(a to 0), trip).pattern("U2", Mode.SUBWAY, 1, "Pankow", listOf(a to 0), trip)
        f.write(tmp.newFile()).use { db ->
            val store = FavouriteStore(File(tmp.root, "f.json")).apply { load(db) }
            val (fav, other) = db.detail(a)!!.let { d -> d.directions.map { Favourite.of(d.station, it) } }
            store.toggle(other)
            store.toggle(fav)
            assertEquals(listOf(other, fav), FavouriteStore(File(tmp.root, "f.json")).apply { load(db) }.list.value.items)
            store.toggle(fav)
            assertEquals(listOf(other), store.list.value.items)
        }
    }
}
