package app.abfahrt

import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.abfahrt.data.TransitDb
import app.abfahrt.realtime.FakeRealtimeProvider
import app.abfahrt.realtime.RealtimeError
import app.abfahrt.realtime.RealtimeRepository
import app.abfahrt.realtime.StationRealtime
import app.abfahrt.ui.StationScreen
import app.abfahrt.ui.theme.AppTheme
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** A pull on the list and a tap on the state of the data both ask for new data. */
@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class, qualifiers = "w411dp-h914dp-420dpi")
class RefreshTest {
    @get:Rule val compose = createComposeRule()

    private lateinit var db: TransitDb
    private lateinit var boards: Boards

    @Before
    fun setUp() {
        db = TransitDb.open(ApplicationProvider.getApplicationContext())
        val fake = FakeRealtimeProvider({ s, from, to -> db.departures(s, from, to) })
        boards = Boards(db, RealtimeRepository(fake, kotlin.io.path.createTempDirectory().toFile(), CoroutineScope(Dispatchers.Unconfined)))
    }

    @After
    fun close() = db.close()

    private var calls = 0

    private fun offline() {
        val id = db.searchIndex().search("Alexanderplatz").first().id
        val now = System.currentTimeMillis() / 1000
        val state = StationModel.state(boards.board(id, now, StationRealtime(error = RealtimeError.Offline))!!, persistentSetOf())
        compose.setContent { AppTheme(false) { StationScreen(state, mutableLongStateOf(now), {}, {}, {}) { calls++ } } }
    }

    @Test
    fun tapOnCloud() {
        offline()
        compose.onNodeWithContentDescription("refresh").performClick()
        compose.waitForIdle()
        assertEquals(1, calls)
    }

    @Test
    fun pullDown() {
        offline()
        compose.onNodeWithTag("stationScreen").performTouchInput { swipeDown(startY = centerY / 2, endY = bottom, durationMillis = 400) }
        compose.waitForIdle()
        assertEquals(1, calls)
    }
}
