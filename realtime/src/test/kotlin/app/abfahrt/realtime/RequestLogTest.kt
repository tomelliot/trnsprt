package app.abfahrt.realtime

import app.abfahrt.data.Station
import app.abfahrt.data.StationDetail
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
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
import java.io.File
import java.time.Duration

class RequestLogTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private var clock = 1_800_000_000L
    private val file by lazy { File(tmp.root, "log/requests.csv") }
    private fun log(maxBytes: Long = 512 * 1024) = RequestLog(file, CoroutineScope(Dispatchers.Default), maxBytes) { clock }
    private fun entries(csv: String) = csv.lines().drop(1).filter { it.isNotEmpty() }.map { it.split(',') }

    @Test
    fun `each request and each skipped refresh has a line, without the station`() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val body = """{"departures":[]}"""
            server.enqueue(MockResponse(code = 200, body = body))
            server.enqueue(MockResponse(code = 503))
            val log = log()
            val station = StationRef(StationDetail(Station(1, "A", "a", 0.0, 0.0, 2, 1, listOf("900100003")), emptyList(), emptyList()))
            val api = VbbApi(server.url("/"), "abfahrt-test", log)
            val repo = RealtimeRepository(VbbRestProvider(api) { _, _, _ -> emptyList() }, tmp.newFolder(), CoroutineScope(Dispatchers.Default), { clock }, log)
            val hour = Duration.ofHours(1)
            repo.refresh(station, hour)
            // Fresh data is no reason for a line.
            repo.refresh(station, hour)
            clock += 28
            repo.refresh(station, hour, force = true)
            clock += 2
            repo.refresh(station, hour)
            repo.refresh(station, hour, force = true)
            val csv = log.csv()
            val lines = entries(csv)
            assertEquals(listOf("auto OK", "tap HTTP 503", "auto skipped: pause", "tap skipped: pause"), lines.map { "${it[1]} ${it[2]}" })
            assertEquals("${body.length}", lines[0][4])
            assertNotNull(lines[0][3].toLongOrNull())
            assertFalse(csv.contains("900100003"))
        }
    }

    @Test
    fun `the summary covers seven days and leaves offline out of the share`() = runBlocking {
        val log = log()
        assertNull(log.summary())
        log.add(false, "timeout", 7000)
        log.summary()
        clock += 8 * 86_400
        val start = clock
        for (i in 1..20) log.add(false, "OK", i * 100L, 10)
        repeat(3) { log.add(false, "offline", 5) }
        log.add(true, "timeout", 7000)
        log.add(false, "cancelled", 5)
        log.add(false, "skipped: pause")
        assertEquals(RequestSummary(start, 21, 20, 1000, 1900, listOf("offline" to 3, "timeout" to 1)), log.summary())
    }

    @Test
    fun `the log keeps its newest lines and survives a broken one`() = runBlocking {
        val log = log(maxBytes = 2_000)
        for (i in 1..500) log.add(false, "OK", i.toLong(), 10)
        val times = entries(log.csv()).map { it[3].toInt() }
        assertTrue(file.length() <= 2_000)
        assertEquals(500, times.last())
        assertEquals(times.sorted(), times)
        file.appendText("18000\n")
        assertEquals(times.size, entries(log.csv()).size)
        // A later start of the app reads the same file.
        assertEquals(times.size, log().summary()?.answered)
    }
}
