package app.abfahrt

import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.abfahrt.data.Favourite
import app.abfahrt.data.TransitDb
import app.abfahrt.realtime.Departure
import app.abfahrt.realtime.FakeRealtimeProvider
import app.abfahrt.realtime.RealtimeError
import app.abfahrt.realtime.RealtimeRepository
import app.abfahrt.realtime.RealtimeResult
import app.abfahrt.realtime.RequestSummary
import app.abfahrt.realtime.StationRealtime
import app.abfahrt.realtime.StationRef
import app.abfahrt.ui.AboutScreen
import app.abfahrt.ui.AboutState
import app.abfahrt.ui.Hit
import app.abfahrt.ui.HomeScreen
import app.abfahrt.ui.LegendScreen
import app.abfahrt.ui.SearchScreen
import app.abfahrt.ui.SearchState
import app.abfahrt.ui.StationScreen
import app.abfahrt.ui.Timeline
import app.abfahrt.ui.rememberTimelineTools
import app.abfahrt.ui.requestFacts
import app.abfahrt.ui.theme.AppTheme
import app.abfahrt.ui.theme.LocalPalette
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import androidx.compose.ui.platform.ViewRootForTest
import java.io.File
import app.abfahrt.data.Mode
import app.abfahrt.map.MapCamera
import app.abfahrt.map.MapText
import app.abfahrt.map.Route
import app.abfahrt.map.Scene
import app.abfahrt.ui.MapScreen
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Density
import kotlin.coroutines.EmptyCoroutineContext
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime

/** Every screen and every departure state, light and dark. Real timetable, fixed clock, real-time data from [FakeRealtimeProvider]. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, qualifiers = "w411dp-h914dp-420dpi")
class ScreenshotTest(private val theme: String) {
    @get:Rule val compose = createComposeRule()

    private val now = ZonedDateTime.parse("2026-12-15T17:32:10+01:00").toEpochSecond()
    private val clock = mutableLongStateOf(now)
    private lateinit var db: TransitDb
    private lateinit var boards: Boards
    private lateinit var fake: FakeRealtimeProvider

    @Before
    fun setUp() {
        db = TransitDb.open(ApplicationProvider.getApplicationContext())
        fake = FakeRealtimeProvider({ s, from, to -> db.departures(s, from, to) })
        boards = Boards(db, RealtimeRepository(fake, kotlin.io.path.createTempDirectory().toFile(), CoroutineScope(Dispatchers.Unconfined)))
    }

    @After
    fun close() = db.close()

    private fun id(name: String) = db.searchIndex().search(name).first().id

    private fun live(id: Int): StationRealtime = runBlocking { StationRealtime(fake.departures(StationRef(db.detail(id)!!), Instant.ofEpochSecond(now), Duration.ofMinutes(60)) as RealtimeResult.Success) }

    private fun shoot(name: String, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent { AppTheme(theme == "dark") { Surface(color = LocalPalette.current.ground, content = content) } }
        compose.mainClock.advanceTimeBy(600)
        // Robolectric sometimes copies an empty window, although the screen is composed. Another try gets the picture. A
        // real change fails every time.
        val file = File("src/test/screenshots/$name-$theme.png")
        for (attempt in 1..TRIES) {
            val result = runCatching { compose.onRoot().captureRoboImage(file.path) }
            if (result.isSuccess && !file.isEmptyPicture()) return
            println("Capture $attempt of $name-$theme: ${result.exceptionOrNull()?.message ?: "empty"}")
            if (attempt == TRIES) throw result.exceptionOrNull() ?: AssertionError("$name-$theme is empty")
            compose.runOnIdle { (compose.onRoot().fetchSemanticsNode().root as ViewRootForTest).view.rootView.invalidate() }
        }
    }

    private fun File.isEmptyPicture(): Boolean {
        val picture = BitmapFactory.decodeFile(path)
        val row = IntArray(picture.width)
        val first = picture.getPixel(0, 0)
        return (0 until picture.height).all { y -> picture.getPixels(row, 0, picture.width, 0, y, picture.width, 1); row.all { it == first } }
    }

    private fun block(name: String, distance: String?, state: StationRealtime, only: Int = 4): Block {
        val id = id(name)
        val b = boards.board(id, now, state)!!
        val lanes = HomeLogic.pick(b.lanes.filter { it.lead(now) != null }, only, null, now)
        return Block("n$id", id, b.detail.station.name, distance, lanes.toImmutableList(), b.freshness, b.old, b.lanes.size - lanes.size)
    }

    private fun home(exact: Boolean, locating: Locating, first: Boolean = true) = HomeState(
        favourites = persistentListOf(block("Eberswalder Str.", HomeLogic.distance(140, exact), live(id("Eberswalder Str.")), only = 2).let { it.copy(key = "f1", hidden = 0) }),
        nearby = persistentListOf(
            block("Milastr.", HomeLogic.distance(210, exact), live(id("Milastr."))),
            block("Friedrich-Ludwig-Jahn-Sportpark", HomeLogic.distance(330, exact), live(id("Friedrich-Ludwig-Jahn-Sportpark")).let { s -> s.copy(data = s.data!!.copy(fetchedAt = now - 90)) }),
            block("Schönhauser Allee", HomeLogic.distance(450, exact), StationRealtime(error = RealtimeError.Offline)),
        ),
        favouritesFirst = first, locating = locating, loaded = true,
    )

    private fun shootHome(name: String, s: HomeState) = shoot(name) { HomeScreen(s, clock, {}, {}, {}, {}, {}, {}) }

    @Test fun home() = shootHome("home", home(true, Locating.DONE))

    @Test fun homeNearbyFirst() = shootHome("home-nearby-first", home(true, Locating.DONE, first = false))

    @Test fun homeLocating() = shootHome("home-locating", home(true, Locating.SEARCHING).let { s -> s.copy(favourites = s.favourites.map { it.copy(distance = null) }.toImmutableList(), nearby = persistentListOf()) })

    @Test fun homeFirstStart() = shootHome("home-first-start", HomeState())

    @Test fun homeRefining() = shootHome("home-refining", home(false, Locating.REFINING))

    @Test fun homeNoLocation() = shootHome("home-no-location", home(true, Locating.OFF).let { s ->
        s.copy(favourites = s.favourites.map { it.copy(distance = null) }.toImmutableList(), nearby = persistentListOf(), timetableEnding = true, lost = persistentListOf(Favourite("Alte Station", "alte station", 0.0, 0.0, "U2")))
    })

    @Test fun homeRefreshing() = shootHome("home-refreshing", HomeState(nearby = persistentListOf(block("Milastr.", "210 m", StationRealtime(refreshing = true))), locating = Locating.DONE, loaded = true))

    private fun station(name: String, state: (StationRealtime) -> StationRealtime = { it }): StationState {
        val id = id(name)
        val b = boards.board(id, now, state(live(id)))!!
        return StationModel.state(b, persistentSetOf(b.lanes[1].key))
    }

    @Test fun stationBusy() = station("Alexanderplatz").let { s -> shoot("station") { StationScreen(s, clock, {}, {}, {}) } }

    @Test fun stationStale() = station("Alexanderplatz") { it.copy(data = it.data!!.copy(fetchedAt = now - 120)) }.let { s -> shoot("station-stale") { StationScreen(s, clock, {}, {}, {}) } }

    @Test fun stationOffline() = station("Eberswalder Str.") { StationRealtime(error = RealtimeError.Offline) }.let { s -> shoot("station-offline") { StationScreen(s, clock, {}, {}, {}) } }

    private fun hits(q: String) = SearchState(q, db.searchIndex().search(q).map { Hit(it.id, it.name, db.lines(it.id).toImmutableList()) }.toImmutableList())

    @Test fun search() = hits("alex").let { s -> shoot("search") { SearchScreen(TextFieldValue("alex"), s, {}, {}, {}, autoFocus = false) } }

    @Test fun searchNone() = hits("alexb").let { s -> shoot("search-none") { SearchScreen(TextFieldValue("alexb"), s, {}, {}, {}, autoFocus = false) } }

    @Test fun searchEmpty() = hits("Eberswalder").let { s ->
        shoot("search-empty") { SearchScreen(TextFieldValue(), SearchState("", s.hits.take(2).map { it.copy(favourite = true) }.toImmutableList()), {}, {}, {}, autoFocus = false) }
    }

    /** The network on the day of the fixed clock. [at] is a position in the city. */
    private fun map(
        name: String, at: Pair<Double, Double>? = null, accuracy: Float = 12f, locating: Locating = Locating.DONE, modes: Set<Mode> = Mode.entries.toSet(), station: String? = null, line: String? = null, zoom: Float = 1f,
    ) {
        val density = Density(ApplicationProvider.getApplicationContext<android.content.Context>())
        val net = db.networkMap()
        val id = station?.let(::id)
        val only = line?.let { n -> net.lines.values.first { it.name == n } }
        val ways = id?.let { db.ways(net, it, now, now + 3600) }.orEmpty().filter { only == null || it.line == only.id }
        val focus = only?.let { setOf(it.id) } ?: ways.map { it.line }.toSet()
        val scene = Scene.build(net, MapModel.today(net, Instant.ofEpochSecond(now).atZone(app.abfahrt.data.BERLIN)), modes, MapText(ApplicationProvider.getApplicationContext(), density), id?.let { it - 1 }, focus)
        val place = at?.let { (lat, lon) -> net.place(lat, lon)!!.let { (x, y) -> Place(x, y, accuracy) } }
        val camera = MapCamera(density.density)
        val panel = station?.let { block(it, "480 m", live(id!!), only = 99).copy(hidden = 0) }
        val lanes = id?.let { i -> boards.board(i, now, live(i))!!.lanes.filter { it.lead(now) != null } }.orEmpty()
        val state = MapState(
            scene, modes, id, panel, lanes, ways.associate { it.direction to Route(scene, id!! - 1, it) }, only, only?.let { db.termini(it.id) }.orEmpty(), place = place, locating = locating, travel = id != null,
        )
        shoot(name) {
            MapScreen(state, camera, clock, {}, {}, {}, {}, {}, {}, {}, {}, background = EmptyCoroutineContext)
            androidx.compose.runtime.LaunchedEffect(camera.ready) { if (camera.ready && zoom != 1f) camera.drag(Offset.Zero, zoom, Offset(camera.size.width / 2f, camera.size.height / 2f)) }
        }
    }

    private val hermannplatz = 52.4870 to 13.4248

    @Test fun map() = map("map", hermannplatz)

    @Test fun mapRough() = map("map-rough", 52.5219 to 13.4100, accuracy = 260f, locating = Locating.REFINING)

    @Test fun mapCity() = map("map-city", locating = Locating.OFF)

    @Test fun mapFar() = map("map-far", hermannplatz, zoom = 0.07f)

    @Test fun mapClose() = map("map-close", 52.5219 to 13.4100, zoom = 2.4f)

    @Test fun mapRail() = map("map-rail", 52.5219 to 13.4100, modes = setOf(Mode.SUBURBAN, Mode.SUBWAY, Mode.TRAM), zoom = 0.4f)

    @Test fun mapStation() = map("map-station", hermannplatz, station = "Hermannplatz")

    @Test fun mapStationLine() = map("map-station-line", hermannplatz, station = "Hermannplatz", line = "U7")

    /** Only the U4 stops here, so it is in focus from the start. */
    @Test fun mapStationSingle() = map("map-station-single", 52.4962 to 13.3434, station = "Viktoria-Luise-Platz", line = "U4")

    @Test fun mapStationTable() = map("map-station-table", 52.5219 to 13.4100, station = "Alexanderplatz")

    @Test fun mapStationBusy() = map("map-station-busy", 52.5219 to 13.4100, station = "Alexanderplatz", line = "U2")

    @Test fun mapLine() = map("map-line", 52.5219 to 13.4100, line = "U7", zoom = 0.12f)

    @Test fun about() = shoot("about") { AboutScreen(AboutState("v6.vbb.transport.rest", "17:31", "HTTP 503", "16:02", "11.12.2027", null, "10.12.2026", "ecb2dad4", requestFacts(RequestSummary(now - 5 * 86_400, 412, 397, 910, 2840, listOf("offline" to 12, "timeout" to 11, "HTTP 503" to 4)))), {}, {}, {}, {}) }

    @Test fun aboutEnding() = shoot("about-ending") { AboutScreen(AboutState("v6.vbb.transport.rest", "17:31", null, null, "20.12.2026", 5, "10.12.2026", "ecb2dad4"), {}, {}, {}, {}) }

    @Test @Config(qualifiers = "w411dp-h2400dp-420dpi") fun legend() = shoot("legend") { LegendScreen {} }

    /** One lane per departure state, in the order of this list. */
    @Test
    fun departureStates() {
        val d = db.detail(id("Eberswalder Str."))!!.directions.first()
        var key = 0L
        fun dep(min: Int, predicted: Int? = min, sec: Int = 20, cancelled: Boolean = false, to: String? = null) =
            Departure(++key, d.id, now + min * 60 + sec, predicted?.let { now + it * 60 + sec }, cancelled, to, null, false)
        val states = listOf(
            listOf(dep(4), dep(14)), // live
            listOf(dep(4, null), dep(14, null)), // timetable only
            listOf(dep(0), dep(10)), // leaving now
            listOf(dep(3, 6), dep(14, 15)), // late
            listOf(dep(5, 4), dep(14, 12)), // early
            listOf(dep(5, null, cancelled = true), dep(15)), // cancelled
            listOf(dep(-1, -1, 25), dep(5)), // just left
            listOf(dep(4, to = "Theodor-Heuss-Platz"), dep(14)), // short working
            listOf(dep(42)), // beyond the axis
            listOf(dep(95, null)), // beyond the hour
        ).map { Lane(d, it.toImmutableList()) }
        shoot("departure-states") {
            val tools = rememberTimelineTools()
            Column {
                for (s in states) Timeline(s, clock, tools, Modifier.padding(horizontal = 24.dp))
                Timeline(states[0], clock, tools, Modifier.padding(horizontal = 24.dp), old = true)
            }
        }
    }

    /** Writes one picture per frame, 30 a second. [steps] holds a change of state and how long to film after it. */
    private fun film(name: String, steps: List<Pair<() -> Unit, Int>>, tick: () -> Unit = {}, content: @Composable () -> Unit) {
        assumeTrue(System.getProperty("film") == "true")
        val dir = java.io.File("build/film/$name-$theme").apply { deleteRecursively(); mkdirs() }
        compose.mainClock.autoAdvance = false
        compose.setContent { AppTheme(theme == "dark") { Surface(color = LocalPalette.current.ground, content = content) } }
        var frame = 0
        for ((change, ms) in steps) {
            compose.runOnUiThread(change)
            repeat(ms / 33) {
                compose.runOnUiThread(tick)
                compose.mainClock.advanceTimeBy(33)
                compose.onRoot().captureRoboImage(java.io.File(dir, "%04d.png".format(frame++)), RoborazziOptions(recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)))
            }
        }
    }

    /** From the first start to exact distances and live times. */
    @Test
    fun filmLoading() {
        fun Block.fetching() = copy(freshness = Freshness.REFRESHING)
        val done = home(true, Locating.DONE).copy(favourites = persistentListOf())
        val names = listOf("Milastr." to 210, "Eberswalder Str." to 240, "Schönhauser Allee" to 450)
        val live = names.map { (n, m) -> block(n, HomeLogic.distance(m, true), live(id(n))) }
        val plain = names.map { (n, m) -> block(n, HomeLogic.distance(m + 30, false), StationRealtime(refreshing = true)).fetching() }
        val rough = listOf(plain[1], plain[0], plain[2])
        val state = mutableStateOf(HomeState())
        film("loading", listOf(
            {} to 1400,
            { state.value = done.copy(nearby = rough.toImmutableList(), locating = Locating.REFINING) } to 1500,
            { state.value = state.value.copy(nearby = listOf(live[1].copy(distance = rough[0].distance), plain[0], plain[2]).toImmutableList()) } to 700,
            { state.value = state.value.copy(nearby = listOf(live[1].copy(distance = rough[0].distance), live[0].copy(distance = rough[1].distance), live[2].copy(distance = rough[2].distance)).toImmutableList()) } to 1300,
            { state.value = state.value.copy(nearby = live.toImmutableList(), locating = Locating.DONE) } to 1800,
        )) { HomeScreen(state.value, clock, {}, {}, {}, {}, {}, {}) }
    }

    /** A train gets late, the next one leaves, and its mark fades after a minute. Time runs 15 times faster. */
    @Test
    fun filmDepartures() {
        val d = db.detail(id("Eberswalder Str."))!!.directions.first()
        fun dep(key: Long, sec: Int, late: Int = 0, live: Boolean = true) = Departure(key, d.id, now + sec, if (live) now + sec + late * 60 else null, false, null, null, false)
        val lane = mutableStateOf(Lane(d, persistentListOf(dep(1, 50, live = false), dep(2, 360, live = false), dep(3, 960, live = false))))
        val milliseconds = mutableLongStateOf(now * 1000)
        film("departures", listOf(
            {} to 1000,
            { lane.value = Lane(d, persistentListOf(dep(1, 50), dep(2, 360), dep(3, 960))) } to 1200,
            { lane.value = Lane(d, persistentListOf(dep(1, 50), dep(2, 360, late = 3), dep(3, 960))) } to 7500,
        ), tick = {
            milliseconds.longValue += 33 * 15
            clock.longValue = milliseconds.longValue / 1000
        }) { Timeline(lane.value, clock, rememberTimelineTools(), Modifier.padding(horizontal = 24.dp)) }
    }

    companion object {
        private const val TRIES = 4

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun themes() = listOf("light", "dark")
    }
}
