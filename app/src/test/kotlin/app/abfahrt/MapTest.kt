package app.abfahrt

import androidx.test.core.app.ApplicationProvider
import app.abfahrt.data.Mode
import app.abfahrt.data.TransitDb
import app.abfahrt.map.Ink
import app.abfahrt.map.Measure
import app.abfahrt.map.MapStyle
import app.abfahrt.map.Route
import app.abfahrt.map.Scene
import app.abfahrt.map.Stage
import app.abfahrt.map.View
import app.abfahrt.map.left
import app.abfahrt.map.top
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZonedDateTime
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.system.measureNanoTime

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class MapTest {
    private val db = TransitDb.open(ApplicationProvider.getApplicationContext())
    private val net = db.networkMap()
    private val search = db.searchIndex()
    private val day = net.dayIndex(LocalDate.of(2026, 12, 15))
    private val measure = Measure { text, _, badge -> text.length * if (badge) 6.5f else 7f }
    private fun index(name: String) = search.search(name).first().id - 1
    private fun scene(modes: Set<Mode> = Mode.entries.toSet(), selected: Int? = null) = Scene.build(net, day, modes, measure, selected, selected?.let { s -> db.lines(s + 1).map { it.id }.toSet() }.orEmpty())
    private fun lines(a: String, b: String, d: Int = day) = net.sections.first { setOf(it.a, it.b) == setOf(index(a), index(b)) }.let { s -> s.lines.indices.filter { net.runs(s, it, d) }.map { net.lines.getValue(s.lines[it]).name } }

    @Test
    fun `neighbours on a line are neighbours on the map`() {
        assertEquals(listOf("U7"), lines("Hermannplatz", "Südstern").filter { it.startsWith("U") })
        assertTrue(lines("Alexanderplatz", "Jannowitzbrücke").containsAll(listOf("S3", "S5", "S7", "S9", "U8")))
    }

    @Test
    fun `most sections have one of eight directions`() {
        var good = 0
        var all = 0
        for (s in net.sections) for (i in 1 until s.xs.size) {
            val dx = abs(s.xs[i] - s.xs[i - 1])
            val dy = abs(s.ys[i] - s.ys[i - 1])
            if (hypot(dx, dy) < 40) continue
            all++
            val lean = Math.toDegrees(Math.atan2(minOf(dx, dy).toDouble(), maxOf(dx, dy).toDouble()))
            if (minOf(lean, 45 - lean) < 3.5) good++
        }
        assertTrue("$good of $all", good > all * 0.99)
    }

    @Test
    fun `a position at a station is at that station on the map`() {
        for (name in listOf("Alexanderplatz", "Hermannplatz", "Ostkreuz", "Wannsee", "Spandau")) {
            val s = db.station(index(name) + 1)!!
            val (x, y) = net.place(s.lat, s.lon)!!
            assertTrue(name, hypot(x - net.x[s.id - 1], y - net.y[s.id - 1]) < 30)
        }
        assertNull("Hamburg is not on the map", net.place(53.55, 10.0))
    }

    @Test
    fun `a walk through the city has no jumps on the map`() {
        var last = net.place(52.50, 13.35)!!
        for (i in 1..2000) {
            val next = net.place(52.50 + i * 1e-5, 13.35 + i * 2e-5)!!
            assertTrue("step $i", hypot(next.first - last.first, next.second - last.second) < 25)
            last = next
        }
    }

    @Test
    fun `the filter hides lines, stations and names`() {
        val rail = scene(setOf(Mode.SUBURBAN, Mode.SUBWAY))
        assertTrue(rail.strokes.all { l -> l.none { it.mode == Mode.TRAM || it.mode == Mode.BUS } })
        assertTrue("${rail.marks.size}", rail.marks.size in 250..300)
        assertTrue(rail.marks.none { it.station == index("Nikolaiviertel") })
        // The others move together when one mode is hidden.
        assertEquals(0f, scene(setOf(Mode.SUBWAY)).strokes.filter { it.size == 1 }.maxOf { abs(it[0].offset) })
        assertTrue(scene(emptySet()).marks.isEmpty())
    }

    @Test
    fun `lines are only there on the days they run`() {
        // The feed closes the north of the U6 for a part of its time.
        val s = net.sections.first { setOf(it.a, it.b) == setOf(index("Borsigwerke"), index("Alt-Tegel")) }
        val u6 = s.lines.indexOfFirst { net.lines.getValue(it).let { l -> l.name == "U6" && l.mode == Mode.SUBWAY } }
        val days = (0 until 360).count { net.runs(s, u6, it) }
        assertTrue("$days", days in 1..359)
    }

    @Test
    fun `night services belong to the day before`() {
        val night = MapModel.today(net, ZonedDateTime.parse("2026-12-15T02:30:00+01:00[Europe/Berlin]"))
        val noon = MapModel.today(net, ZonedDateTime.parse("2026-12-14T12:00:00+01:00[Europe/Berlin]"))
        assertEquals(noon, night)
    }

    @Test
    fun `a selected station keeps its lines and fades the rest`() {
        val s = scene(selected = index("Südstern"))
        val clear = s.strokes.flatMap { l -> l.filter { !it.faded } }.map { it.line }.toSet()
        assertEquals(setOf("U7", "bus"), clear.map { net.lines[it]?.name ?: "bus" }.toSet())
        val buses = db.lines(index("Südstern") + 1).map { it.name }.filter { it != "U7" }
        assertTrue(buses.any { n -> s.tags.any { it.text == n } })
        assertNotNull(s.tags.firstOrNull { it.station == index("Südstern") && it.from <= MapStyle.MIN_ZOOM })
    }

    @Test
    fun `a tap finds the station next to it`() {
        val s = scene()
        val i = index("Hermannplatz")
        assertEquals(i, s.hit(net.x[i] + 40, net.y[i] - 30, 120f, 206f))
        assertNull(s.hit(net.x[i], net.y[i] + 60_000, 120f, 206f))
        // A bus stop without a mark at this zoom cannot be hit.
        val bus = index("Nikolaiviertel")
        assertFalse(s.hit(net.x[bus], net.y[bus], 50f, 60f) == bus)
    }

    @Test
    fun `names do not cover each other`() {
        val s = scene()
        val zoom = 206f
        val unit = MapStyle.unit(zoom)
        val boxes = s.tags.filter { it.from <= zoom && it.station >= 0 }.map { t -> floatArrayOf(t.left(zoom / 1000, unit), t.top(zoom / 1000, unit, 16f), t.width) }
        val hits = boxes.indices.sumOf { i -> (i + 1 until boxes.size).count { j -> val a = boxes[i]; val b = boxes[j]; a[0] < b[0] + b[2] && b[0] < a[0] + a[2] && abs(a[1] - b[1]) < 14 } }
        assertTrue("$hits of ${boxes.size}", hits < boxes.size * 0.02)
    }

    @Test
    fun `stages are quick to build`() {
        val ink = Ink(-1, 0, 0)
        val s = scene()
        for ((name, zoom) in listOf("city" to 10f, "district" to 60f, "default" to 206f)) {
            val v = View(0f, 0f, zoom * 2.625f / 1000, 1080f, 2100f)
            repeat(15) { Stage.build(s, v, 2.625f, ink) }
            val stage: Stage
            val us = measureNanoTime { stage = Stage.build(s, v, 2.625f, ink) } / 1000
            println("stage $name: $us us, ${stage.parts.sumOf { it.colors.size }} corners, ${stage.tags.size} tags, ${stage.marks.size} marks")
            assertTrue(stage.fits(v))
        }
        repeat(5) { scene() }
        println("scene: ${measureNanoTime { scene() } / 1000} us")
        println("map from the database: ${measureNanoTime { db.networkMap() } / 1000} us")
    }

    private val rush = ZonedDateTime.parse("2026-12-15T17:32:10+01:00").toEpochSecond()
    private fun ways(station: String) = db.ways(net, index(station) + 1, rush, rush + 3600)
    private fun line(name: String) = net.lines.values.first { it.name == name }

    @Test
    fun `a way follows the line to its terminus`() {
        val u7 = ways("Hermannplatz").filter { it.line == line("U7").id }.map { w -> w.stops.map { net.names[it] } }
        assertEquals(2, u7.size)
        assertEquals(setOf("Rathaus Neukölln" to "Rudow", "Südstern" to "Rathaus Spandau"), u7.mapTo(HashSet()) { it.first() to it.last() })
    }

    @Test
    fun `every way is a chain of sections of its line with growing minutes`() {
        for (name in listOf("Alexanderplatz", "Hermannplatz", "Ostkreuz", "Zoologischer Garten")) for (w in ways(name)) {
            var at = index(name)
            for ((i, id) in w.sections.withIndex()) {
                val s = net.sections[id]
                assertTrue(w.line in s.lines && setOf(s.a, s.b) == setOf(at, w.stops[i]))
                at = w.stops[i]
            }
            assertEquals(w.minutes.sorted(), w.minutes.toList())
            assertEquals(w.stops.size, w.stops.toSet().size)
        }
    }

    @Test
    fun `a distance along a route leads to its stops`() {
        val start = index("Hermannplatz")
        val s = scene(selected = start)
        val w = ways("Hermannplatz").first { it.line == line("U8").id && net.names[it.stops[0]] == "Boddinstr." }
        val route = Route(s, start, w)
        assertTrue(route.shown)
        val end = w.stops.last()
        val length = w.sections.sumOf { id -> net.sections[id].let { p -> (1 until p.xs.size).sumOf { hypot(p.xs[it] - p.xs[it - 1], p.ys[it] - p.ys[it - 1]).toDouble() } } }.toFloat()
        var far = Float.MAX_VALUE
        route.at(length - 1) { x, y, _, _ -> far = hypot(x - net.x[end], y - net.y[end]) }
        assertTrue("$far", far < 2)
        route.at(length + 100) { _, _, _, _ -> throw AssertionError("after the end") }
        assertFalse(Route(scene(Mode.entries.toSet() - Mode.SUBWAY, start), start, w).shown)
    }

    @Test
    fun `a line in focus keeps its own names and fades the rest`() {
        val u7 = line("U7")
        val s = Scene.build(net, day, Mode.entries.toSet(), measure, focus = setOf(u7.id))
        assertTrue(s.strokes.all { list -> list.all { it.faded == (it.line != u7.id) } })
        assertTrue(s.marks.first { it.station == index("Rudow") }.let { !it.faded })
        assertTrue(s.marks.first { it.station == index("Alexanderplatz") }.faded)
        assertTrue(s.tags.filter { it.line != 0 }.all { it.line == u7.id })
        assertEquals(setOf("Rathaus Spandau", "Rudow"), db.termini(u7.id).toSet())
    }
}
