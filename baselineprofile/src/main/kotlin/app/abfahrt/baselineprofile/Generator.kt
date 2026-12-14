package app.abfahrt.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Launch, Home, search, station and a favourite toggle. The start alone also goes into the startup profile. */
@RunWith(AndroidJUnit4::class)
class Generator {
    @get:Rule val rule = BaselineProfileRule()

    @Test
    fun startup() = rule.collect(PACKAGE, includeInStartupProfile = true) {
        grantLocation()
        home()
    }

    @Test
    fun journey() = rule.collect(PACKAGE, maxIterations = 5) {
        grantLocation()
        home()
        scrollHome()
        visitMap()
        device.waitForIdle()
        searchFor("alex")
        openBestHit()
        // Twice, so the favourite ends as it began.
        repeat(2) {
            device.findObject(By.descStartsWith("favourite")).click()
            device.waitForIdle()
        }
        device.pressBack()
        device.waitForIdle()
    }
}
