package app.abfahrt

import app.abfahrt.data.Favourite
import app.abfahrt.data.Line
import app.abfahrt.data.LineDirection
import app.abfahrt.data.Mode
import app.abfahrt.data.NearbyStation
import app.abfahrt.data.Station
import app.abfahrt.realtime.Departure
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeLogicTest {
    private fun station(id: Int) = Station(id, "S$id", "s$id", 52.5, 13.4, 0, 1, emptyList())
    private fun near(id: Int, d: Int) = NearbyStation(station(id), d)
    private val line = Line(1, "U2", Mode.SUBWAY, 0, 0, 0, false)
    private fun lane(id: Int, at: Long) = Lane(LineDirection(id, 0, line, "T$id", "t$id", emptySet()), persistentListOf(Departure(id.toLong(), id, at, null, false, null, null, false)))
    private fun favourite(id: Int, dir: Int) = station(id).let { Favourite(it.name, it.norm, it.lat, it.lon, "U2", stationId = id, directionId = dir) }

    @Test
    fun `favourites come first only when one is within 300 m`() {
        fun first(d: Int) = HomeLogic.plan(listOf(favourite(1, 10)), listOf(near(2, 50)), true) { near(it, d) }.favouritesFirst
        assertTrue(first(300))
        assertFalse(first(301))
    }

    @Test
    fun `without a position favourites come first and have no distance`() {
        val plan = HomeLogic.plan(listOf(favourite(1, 10)), emptyList(), false) { error("no position") }
        assertTrue(plan.favouritesFirst)
        assertEquals(null, plan.favourites.single().place)
    }

    @Test
    fun `favourite directions of a station share one block and are left out nearby`() {
        val plan = HomeLogic.plan(listOf(favourite(1, 10), favourite(2, 20), favourite(1, 11)), listOf(near(1, 10), near(2, 20), near(3, 30)), true) { near(it, 10) }
        assertEquals(listOf(1, 2), plan.favourites.map { it.id })
        assertEquals(setOf(10, 11), plan.favourites[0].directions)
        assertEquals(listOf(1, 2, 3), plan.nearby.map { it.id })
        assertEquals(listOf(setOf(10, 11), setOf(20), emptySet()), plan.nearby.map { it.except })
    }

    @Test
    fun `a pick stays until one of its lanes runs empty`() {
        val lanes = listOf(lane(1, 300), lane(2, 100), lane(3, 200))
        assertEquals(listOf(2, 3), HomeLogic.pick(lanes, 2, null, 0).map { it.key })
        assertEquals(listOf(1, 2), HomeLogic.pick(lanes, 2, setOf(1, 2), 0).map { it.key })
        assertEquals(listOf(2, 3), HomeLogic.pick(lanes, 2, setOf(1, 9), 0).map { it.key })
    }

    @Test
    fun `distances are rounded while the position is not exact`() {
        assertEquals("137 m", HomeLogic.distance(137, true))
        assertEquals("~150 m", HomeLogic.distance(137, false))
        assertEquals("~50 m", HomeLogic.distance(3, false))
    }

    @Test
    fun `a small move sharpens the position without moving it`() {
        val old = Position(52.5, 13.4, 80f, false)
        val close = HomeLogic.better(old, Position(52.5001, 13.4, 12f, true))
        assertEquals(52.5, close.lat, 0.0)
        assertTrue(close.exact)
        assertEquals(52.51, HomeLogic.better(old, Position(52.51, 13.4, 12f, true)).lat, 0.0)
    }
}
