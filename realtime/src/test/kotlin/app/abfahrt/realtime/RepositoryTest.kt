package app.abfahrt.realtime

import app.abfahrt.data.Station
import app.abfahrt.data.StationDetail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Duration
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class RepositoryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val station = StationRef(StationDetail(Station(1, "A", "a", 0.0, 0.0, 2, 1, listOf("900100003")), emptyList(), emptyList()))
    private val hour = Duration.ofHours(1)
    private var clock = 1_800_000_000L

    private class Scripted(val answers: ArrayDeque<RealtimeError?>, val clock: () -> Long) : RealtimeProvider {
        override val name = "scripted"
        var calls = 0

        override suspend fun departures(station: StationRef, from: Instant, window: Duration): RealtimeResult {
            calls++
            delay(100)
            val e = answers.removeFirstOrNull()
            return if (e == null) RealtimeResult.Success(clock(), clock() + window.seconds, true, emptyList(), emptyList()) else RealtimeResult.Failure(e)
        }

        override suspend fun alerts(station: StationRef) = AlertsResult.Success(emptyList())
    }

    private fun TestScope.repo(p: RealtimeProvider) = RealtimeRepository(p, tmp.root, this, { clock })

    @Test
    fun `requests in flight are shared and fresh data is not fetched again`() = runTest {
        val p = Scripted(ArrayDeque()) { clock }
        val repo = repo(p)
        launch { repo.refresh(station, hour) }
        launch { repo.refresh(station, hour) }
        testScheduler.advanceUntilIdle()
        assertEquals(1, p.calls)
        clock += 20
        repo.refresh(station, hour)
        assertEquals(1, p.calls)
        clock += 10
        repo.refresh(station, hour)
        assertEquals(2, p.calls)
    }

    @Test
    fun `failures keep the data, and the pause doubles`() = runTest {
        val p = Scripted(ArrayDeque(listOf(null, RealtimeError.Http(503, null), RealtimeError.Timeout))) { clock }
        val repo = repo(p)
        repo.refresh(station, hour)
        clock += 60
        repo.refresh(station, hour)
        repo.state(1).value.let {
            assertNotNull(it.data)
            assertEquals("HTTP 503", it.error?.label)
            assertTrue(it.stale(clock))
            assertFalse(it.refreshing)
        }
        clock += 4
        repo.refresh(station, hour, force = true)
        assertEquals("paused", 2, p.calls)
        clock += 1
        repo.refresh(station, hour)
        assertEquals(3, p.calls)
        clock += 9
        repo.refresh(station, hour)
        assertEquals("paused for 10 s", 3, p.calls)
        clock += 1
        repo.refresh(station, hour)
        assertEquals(4, p.calls)
        assertNull(repo.state(1).value.error)
        assertEquals("timeout", repo.health.value.lastError)
    }

    @Test
    fun `Retry-After wins over the back-off`() = runTest {
        val p = Scripted(ArrayDeque(listOf(RealtimeError.Http(429, Duration.ofSeconds(42))))) { clock }
        val repo = repo(p)
        repo.refresh(station, hour)
        clock += 41
        repo.refresh(station, hour)
        assertEquals(1, p.calls)
        clock += 1
        repo.refresh(station, hour)
        assertEquals(2, p.calls)
    }

    @Test
    fun `a tap skips the pause after a timeout but not one of the service`() = runTest {
        val p = Scripted(ArrayDeque(listOf(RealtimeError.Timeout, null, RealtimeError.Http(503, null)))) { clock }
        val repo = repo(p)
        repo.refresh(station, hour)
        repo.refresh(station, hour)
        assertEquals(1, p.calls)
        repo.refresh(station, hour, force = true)
        assertEquals(2, p.calls)
        assertNull(repo.state(1).value.error)
        // The answer also ends the pause for everyone.
        clock += 30
        repo.refresh(station, hour)
        assertEquals(3, p.calls)
        repo.refresh(station, hour, force = true)
        assertEquals(3, p.calls)
    }

    @Test
    fun `a later session starts with the stored answer`() = runTest {
        repo(Scripted(ArrayDeque()) { clock }).refresh(station, hour)
        val next = repo(Scripted(ArrayDeque()) { clock })
        next.restore(1)
        assertNotNull(next.state(1).value.data)
        clock += Board.MAX_AGE + 1
        val late = repo(Scripted(ArrayDeque()) { clock })
        late.restore(1)
        assertNull(late.state(1).value.data)
    }

    @Test
    fun `the client asks for the four products and reads errors`() = runBlocking(Dispatchers.IO) {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse(code = 200, body = """{"departures":[]}"""))
            server.enqueue(MockResponse.Builder().code(429).addHeader("Retry-After", "7").build())
            server.enqueue(MockResponse(code = 200, body = "<html>"))
            val p = VbbRestProvider(VbbApi(server.url("/"), "abfahrt-test")) { _, _, _ -> emptyList() }
            val now = Instant.ofEpochSecond(1_797_193_756)
            assertTrue(p.departures(station, now, hour) is RealtimeResult.Success)
            val sent = server.takeRequest()
            assertEquals("/stops/900100003/departures", sent.url.encodedPath)
            assertEquals("60", sent.url.queryParameter("duration"))
            assertEquals(listOf("true", "true", "true", "true", "false", "false", "false"), listOf("suburban", "subway", "tram", "bus", "ferry", "express", "regional").map { sent.url.queryParameter(it) })
            assertEquals("abfahrt-test", sent.headers["User-Agent"])
            assertEquals(RealtimeError.Http(429, Duration.ofSeconds(7)), (p.departures(station, now, hour) as RealtimeResult.Failure).error)
            assertEquals(RealtimeError.Malformed, (p.departures(station, now, hour) as RealtimeResult.Failure).error)
        }
    }
}
