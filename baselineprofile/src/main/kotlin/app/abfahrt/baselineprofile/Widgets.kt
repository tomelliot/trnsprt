package app.abfahrt.baselineprofile

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.view.ViewGroup
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Binds both widgets as a launcher does, waits for their content and saves a picture. The home screen stays as it is. */
@RunWith(AndroidJUnit4::class)
class Widgets {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test fun departures() = show("DeparturesWidgetReceiver", 368, 270)

    @Test fun shortcut() = show("ShortcutWidgetReceiver", 176, 180)

    private fun show(receiver: String, width: Int, height: Int) {
        val context = instrumentation.targetContext
        instrumentation.uiAutomation.executeShellCommand("appwidget grantbind --package ${context.packageName} --user 0").close()
        Thread.sleep(1_000)
        val manager = AppWidgetManager.getInstance(context)
        val host = AppWidgetHost(context, 1)
        val id = host.allocateAppWidgetId()
        try {
            val options = Bundle().apply {
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, width)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, width)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, height)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, height)
                putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, arrayListOf(SizeF(width.toFloat(), height.toFloat())))
            }
            assertTrue("no permission to bind", manager.bindAppWidgetIdIfAllowed(id, ComponentName(PACKAGE, "$PACKAGE.widget.$receiver"), options))
            for (night in listOf(false, true)) {
                val themed = context.createConfigurationContext(Configuration(context.resources.configuration).apply {
                    uiMode = uiMode and Configuration.UI_MODE_NIGHT_MASK.inv() or if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
                })
                lateinit var view: View
                instrumentation.runOnMainSync {
                    host.startListening()
                    view = host.createView(themed, id, manager.getAppWidgetInfo(id)).apply { setPadding(0, 0, 0, 0) }
                }
                Thread.sleep(if (night) 2_000 else 12_000)
                val density = context.resources.displayMetrics.density
                val (w, h) = (width * density).toInt() to (height * density).toInt()
                val picture = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                instrumentation.runOnMainSync {
                    view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
                    view.layout(0, 0, w, h)
                    view.draw(Canvas(picture))
                }
                assertNotNull("nothing to tap", clickable(view))
                val folder = File(InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")!!).apply { mkdirs() }
                File(folder, "$receiver-${if (night) "dark" else "light"}.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        } finally {
            instrumentation.runOnMainSync { host.stopListening() }
            host.deleteAppWidgetId(id)
            host.deleteHost()
        }
    }

    private fun clickable(v: View): View? =
        if (v.hasOnClickListeners()) v else (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { clickable(g.getChildAt(it)) } }
}
