package app.abfahrt.map

import android.content.Context
import android.graphics.Paint
import android.text.TextPaint
import androidx.compose.ui.unit.Density
import app.abfahrt.R
import app.abfahrt.data.Mode

/** Text on the map. The canvas draws it directly, because a map has too many names for one text element each. */
class MapText(context: Context, private val screen: Density) : Measure {
    private val font = context.resources.getFont(R.font.sofia_sans)
    private val rail = paint(15f, 650)
    private val tram = paint(13f, 650)
    private val bus = paint(13f, 550)
    val badge = paint(12f, 750)

    fun paint(kind: Mode) = when (kind) {
        Mode.SUBURBAN, Mode.SUBWAY -> rail
        Mode.TRAM -> tram
        Mode.BUS -> bus
    }

    private fun paint(size: Float, weight: Int) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = font
        fontVariationSettings = "'wght' $weight"
        textSize = size * screen.fontScale * screen.density
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 3.5f * screen.density
    }

    override fun width(text: String, kind: Mode, badge: Boolean) = (if (badge) this.badge else paint(kind)).measureText(text) / screen.density
}
