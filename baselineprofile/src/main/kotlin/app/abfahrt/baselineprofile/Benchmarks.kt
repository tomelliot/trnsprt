package app.abfahrt.baselineprofile

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.TraceSectionMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class Benchmarks {
    @get:Rule val rule = MacrobenchmarkRule()

    /** timeToFullDisplay ends when Home shows its stations. */
    @Test
    fun coldStart() = rule.measureRepeated(
        PACKAGE, listOf(StartupTimingMetric()), CompilationMode.Partial(), StartupMode.COLD, 15,
        setupBlock = { grantLocation(); pressHome(); dropJobs() },
    ) { startActivityAndWait() }

    /** Frames while positions arrive and stations move into order. */
    @Test
    fun locating() = rule.measureRepeated(
        PACKAGE, listOf(FrameTimingMetric()), CompilationMode.Partial(), StartupMode.COLD, 5,
        setupBlock = { grantLocation(); pressHome(); dropJobs() },
    ) {
        home()
        Thread.sleep(6_000)
    }

    @Test
    fun scrollHome() = rule.measureRepeated(
        PACKAGE, listOf(FrameTimingMetric()), CompilationMode.Partial(), StartupMode.WARM, 5,
        setupBlock = { grantLocation(); home() },
    ) { scrollHome() }

    /** Search, a station and back, as on any day after the first: the graphics driver has its programs cached. */
    @Test
    fun navigate() {
        var first = true
        rule.measureRepeated(
            PACKAGE, listOf(FrameTimingMetric()), CompilationMode.Partial(), StartupMode.WARM, 8,
            setupBlock = {
                grantLocation()
                home()
                if (first) visitStation()
                first = false
            },
        ) { visitStation() }
    }

    /** Opens the map, moves it, and goes back. */
    @OptIn(ExperimentalMetricApi::class)
    @Test
    fun map() = rule.measureRepeated(
        PACKAGE,
        listOf("map:scene", "map:stage", "db:ways").flatMap { n -> listOf(TraceSectionMetric(n, TraceSectionMetric.Mode.Max), TraceSectionMetric(n, TraceSectionMetric.Mode.Average)) } + FrameTimingMetric(),
        CompilationMode.Partial(), StartupMode.WARM, 8,
        setupBlock = { grantLocation(); home() },
    ) {
        visitMap()
        device.waitForIdle()
    }

    private fun MacrobenchmarkScope.visitStation() {
        searchFor("alexander")
        openBestHit()
        device.pressBack()
        device.wait(Until.hasObject(By.res("station")), 5_000)
        device.waitForIdle()
    }

    @OptIn(ExperimentalMetricApi::class)
    @Test
    fun queries() = rule.measureRepeated(
        PACKAGE,
        listOf("nearby", "departures", "search").flatMap { n -> listOf(TraceSectionMetric("db:$n", TraceSectionMetric.Mode.Max), TraceSectionMetric("db:$n", TraceSectionMetric.Mode.Average)) } + FrameTimingMetric(),
        CompilationMode.Partial(), StartupMode.COLD, 8,
        setupBlock = { grantLocation(); pressHome(); dropJobs() },
    ) {
        home()
        searchFor("alexander")
        openBestHit()
    }
}
