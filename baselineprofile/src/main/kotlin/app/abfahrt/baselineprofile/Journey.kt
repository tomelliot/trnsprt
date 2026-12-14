package app.abfahrt.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until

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
