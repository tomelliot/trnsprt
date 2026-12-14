package app.abfahrt.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import kotlin.math.hypot

const val PACKAGE = "app.abfahrt"
private const val WAIT = 5_000L

fun MacrobenchmarkScope.grantLocation() {
    device.executeShellCommand("pm grant $PACKAGE android.permission.ACCESS_FINE_LOCATION")
    device.executeShellCommand("pm grant $PACKAGE android.permission.ACCESS_COARSE_LOCATION")
}

fun MacrobenchmarkScope.home() {
    pressHome()
    startActivityAndWait()
    device.wait(Until.hasObject(By.res("station")), WAIT)
}

fun MacrobenchmarkScope.scrollHome() {
    val list = device.findObject(By.res("home")) ?: return
    list.setGestureMargin(device.displayWidth / 5)
    list.fling(Direction.DOWN)
    device.waitForIdle()
    list.fling(Direction.UP)
    device.waitForIdle()
}

/** The position on the map moves every second, so the device never counts as idle there. Each wait then takes 10 s without this. */
fun withShortWaits(block: () -> Unit) {
    val config = Configurator.getInstance()
    val before = config.waitForIdleTimeout
    config.waitForIdleTimeout = 500
    try {
        block()
    } finally {
        config.waitForIdleTimeout = before
    }
}

/** A visit to the map and back. */
fun MacrobenchmarkScope.visitMap() = withShortWaits {
    openMap()
    moveMap()
    tapMap()
    repeat(3) {
        if (device.hasObject(By.res("map"))) device.pressBack()
        Thread.sleep(500)
    }
}

private fun MacrobenchmarkScope.openMap() {
    // The search for the position takes up to 20 s.
    ready("homeReady", 25_000)
    device.findObject(By.desc("map")).click()
    ready("map", WAIT)
    ready("mapReady", 2 * WAIT)
}

private fun MacrobenchmarkScope.ready(tag: String, timeout: Long) = check(device.wait(Until.hasObject(By.res(tag)), timeout)) {
    "No $tag on ${device.currentPackageName}. There: " + device.findObjects(By.pkg(PACKAGE)).mapNotNull { runCatching { it.resourceName }.getOrNull() }.distinct()
}

/** Finds the map again for each step, because Android replaces its nodes while the map changes. */
private fun <T> MacrobenchmarkScope.onMap(step: (UiObject2) -> T): T {
    repeat(4) {
        try {
            return step(checkNotNull(device.wait(Until.findObject(By.res("map")), WAIT)) { "The map is not open" }.apply { setGestureMargin(device.displayWidth / 5) })
        } catch (_: StaleObjectException) {
            Thread.sleep(200)
        }
    }
    error("The map changes all the time")
}

/** Selects the station nearest to the middle of the map and then one of its lines. */
private fun MacrobenchmarkScope.tapMap() {
    ready("mapReady", 2 * WAIT)
    val c = onMap { it.visibleCenter }
    val stops = device.findObjects(By.res("stop")).mapNotNull { runCatching { it.visibleCenter }.getOrNull() }
    val at = stops.minBy { hypot((it.x - c.x).toDouble(), (it.y - c.y).toDouble()) }
    device.click(at.x, at.y)
    ready("panel", WAIT)
    Thread.sleep(600)
    device.wait(Until.findObject(By.descStartsWith("only ")), WAIT)?.click()
    Thread.sleep(1_000)
}

/** Pan, zoom out to the whole city, pan there, and back to the default view. Swipes, because fling() waits for scroll events that a map does not send. */
private fun MacrobenchmarkScope.moveMap() {
    val c = onMap { it.visibleCenter }
    val d = device.displayWidth / 4
    fun swipe(dx: Int, dy: Int) {
        device.swipe(c.x - dx, c.y - dy, c.x + dx, c.y + dy, 12)
        Thread.sleep(600)
    }
    for ((dx, dy) in listOf(d to 0, 0 to d, -d to 0, 0 to -d)) swipe(dx, dy)
    repeat(3) { onMap { it.pinchClose(0.7f) } }
    swipe(d, 0)
    swipe(-d, 0)
    onMap { it.pinchOpen(0.7f) }
    device.findObject(By.desc("here"))?.click()
    device.waitForIdle()
}

fun MacrobenchmarkScope.searchFor(text: String) {
    device.findObject(By.res("search")).click()
    val field = device.wait(Until.findObject(By.res("field")), WAIT)
    for (i in 1..text.length) {
        field.text = text.take(i)
        device.waitForIdle()
    }
    device.wait(Until.hasObject(By.res("hit")), WAIT)
}

/** The Go key opens the best match. */
fun MacrobenchmarkScope.openBestHit() {
    device.pressEnter()
    device.wait(Until.hasObject(By.res("stationScreen")), WAIT)
    device.wait(Until.hasObject(By.descStartsWith("favourite")), WAIT)
    device.waitForIdle()
}

/**
 * Ends the app and makes sure that it stays off. A start also draws the widgets, in a job. When a round ends the app in the
 * middle of that, Android starts it again for the job, and the next cold start fails. So the job goes first and the app after
 * it. The app schedules a new job when it starts.
 */
fun MacrobenchmarkScope.stayOff() {
    repeat(10) {
        device.executeShellCommand("cmd jobscheduler cancel -n androidx.work.systemjobscheduler $PACKAGE")
        killProcess()
        Thread.sleep(700)
        if (device.executeShellCommand("pidof $PACKAGE").isBlank()) return
    }
    error("$PACKAGE starts again and again")
}
