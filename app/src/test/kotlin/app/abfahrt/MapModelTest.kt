package app.abfahrt

import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import app.abfahrt.data.BERLIN
import app.abfahrt.data.Mode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class MapModelTest {
    private val graph = AppGraph(ApplicationProvider.getApplicationContext())
    private val search = runBlocking { graph.search.await() }
    private val morning = ZonedDateTime.of(2026, 12, 15, 9, 0, 0, 0, BERLIN).toEpochSecond()
    private val model = MapModel(graph, ApplicationProvider.getApplicationContext(), Density(1f)) { morning }
    private val scope = CoroutineScope(Dispatchers.Default).apply { launch { model.run() } }

    @After fun stop() = scope.cancel()

    private fun id(name: String) = search.search(name).first().id

    /** The state as soon as the scene shows the station and the choice is made. */
    private fun settled(station: Int) = runBlocking {
        withTimeout(60_000) { model.state.first { it.selected == station && !it.choosing && it.scene?.selected == station - 1 && it.routes.keys.isNotEmpty() && (it.line == null || it.routes.size <= 2) } }
    }

    @Test
    fun `a station with one line starts with its departures along the line, and Back leaves it in one step`() {
        model.select(id("Viktoria-Luise-Platz"))
        assertTrue(model.state.value.choosing)
        settled(id("Viktoria-Luise-Platz")).let { assertEquals("U4", it.line?.name); assertTrue(it.alone) }
        model.undo()
        assertNull(model.state.value.selected)
        assertNull(model.state.value.line)
    }

    @Test
    fun `a tap on the badge of the only line brings the table`() {
        val station = id("Viktoria-Luise-Platz")
        model.select(station)
        model.focus(settled(station).line)
        assertNull(settled(station).line)
        assertEquals(station, model.state.value.selected)
    }

    @Test
    fun `a station with more lines starts with the table`() {
        model.select(id("Hermannplatz"))
        assertNull(settled(id("Hermannplatz")).line)
    }

    @Test
    fun `the next station chooses again, unless someone picked the line`() {
        val single = id("Viktoria-Luise-Platz")
        val next = id("Nollendorfplatz")
        model.select(single)
        val u4 = settled(single).line!!
        model.select(next)
        assertNull(settled(next).line)
        model.focus(u4)
        model.select(single)
        settled(single).let { assertEquals(u4, it.line); assertFalse(it.alone) }
    }

    @Test
    fun `only lines that the filter shows count`() {
        val lines = runBlocking { graph.ready.await() }.db.lines(id("Südstern"))
        assertEquals("U7", MapModel.single(lines, setOf(Mode.SUBWAY))?.name)
        assertNull(MapModel.single(lines, Mode.entries.toSet()))
        assertNull(MapModel.single(lines, setOf(Mode.TRAM)))
    }
}
