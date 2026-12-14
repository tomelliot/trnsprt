package app.abfahrt.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap
import app.abfahrt.R
import app.abfahrt.data.BERLIN
import app.abfahrt.data.Mode
import app.abfahrt.ui.AxisFromBottom
import app.abfahrt.ui.SPAN
import app.abfahrt.ui.clockText
import app.abfahrt.ui.ink
import app.abfahrt.ui.theme.Palette
import app.abfahrt.ui.theme.Sizes
import java.time.Instant

/**
 * The timeline lanes of the departures widget, as pictures: a widget has no canvas and no custom fonts.
 * Bubbles show the minute of departure and the scale shows the hour.
 */
class LanePainter(private val context: Context, private val width: Float) {
    private val px = context.resources.displayMetrics.density
    private val axisStart = 14f + Sizes.badgeWidth.value + Sizes.laneGap.value
    private val axisWidth = width - axisStart - 12f
    private val perMinute = (axisWidth - LEAD_WIDTH) / SPAN

    /** The middle of a bubble that leaves in so many minutes. */
    private fun x(minutes: Float) = axisStart + 17f + minutes * perMinute

    fun describe(r: WidgetRow) = "${r.station}, ${r.line.name} ${r.direction}, ${r.times.filterNot { it.cancelled }.take(3).joinToString { clockText(it.time) }}"

    /** The current hour at the left edge and the next hour where it begins. */
    fun scale(now: Long, p: Palette) = picture(SCALE) {
        val paint = text(15f, 650, p.inkMuted.toArgb())
        val t = Instant.ofEpochSecond(now).atZone(BERLIN)
        val next = (60 - t.minute).toFloat()
        if (next * perMinute > 12f) drawText("%02d".format(t.hour), axisStart - 2f, 15f, paint)
        if (next <= SPAN) "%02d".format((t.hour + 1) % 24).let { drawText(it, x(next) - paint.measureText(it) / 2, 15f, paint) }
    }

    fun lane(r: WidgetRow, now: Long, old: Boolean, p: Palette) = picture(ROW) {
        val mid = ROW - AxisFromBottom.value
        badge(r, mid, p)
        val name = text(13f, 550, p.ink.toArgb())
        drawText(TextUtils.ellipsize(r.direction, name, axisWidth, TextUtils.TruncateAt.END).toString(), axisStart + 6f, 13f, name)
        val hair = Paint().apply { color = p.hairline.toArgb() }
        drawRect(axisStart, mid - 0.5f, axisStart + axisWidth, mid + 0.5f, hair)
        val hour = 60 - Instant.ofEpochSecond(now).atZone(BERLIN).minute
        if (hour <= SPAN) drawRect(x(hour.toFloat()), 18f, x(hour.toFloat()) + 1f, ROW.toFloat(), hair)
        drawRect(axisStart - 2f, 0f, axisStart, ROW.toFloat(), Paint().apply { color = p.ink.toArgb() })

        val shown = r.times.filter { (it.time - now) / 60f <= SPAN }
        if (shown.none { it.time == r.lead && !it.cancelled }) {
            val t = text(17f, 550, p.inkMuted.toArgb())
            val label = clockText(r.lead)
            drawText(label, axisStart + axisWidth - t.measureText(label), mid + 6f, t.also { it.clearBehind(this, label, axisStart + axisWidth, mid, p) })
        }
        val bubbles = shown.map { t -> Bubble(t, t.time == r.lead && !t.cancelled, t.live && !old, x((t.time - now) / 60f)) }
        val next = bubbles.firstOrNull { it.lead }
        var edge = -100f
        for (b in bubbles) {
            // One without room for its figure becomes a dot, as in the app.
            if (b.lead || b.left >= edge - 4f && (next == null || b.right - 4f <= next.left || b.left >= next.right - 4f)) {
                edge = b.right
                if (!b.lead) bubble(b, r, mid, p)
            } else {
                drawCircle(b.middle, ROW - 3f, 2.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (b.t.cancelled) p.error.toArgb() else if (b.live) r.line.color else p.inkFaint.toArgb() })
            }
        }
        if (next != null) bubble(next, r, mid, p)
    }

    private fun TextPaint.clearBehind(c: Canvas, label: String, right: Float, mid: Float, p: Palette) =
        c.drawRect(right - measureText(label) - 6f, mid - 2f, right, mid + 2f, Paint().apply { color = p.ground.toArgb() })

    private inner class Bubble(val t: WidgetTime, val lead: Boolean, val live: Boolean, at: Float) {
        val w = if (lead) LEAD_WIDTH else 34f
        val left = (at - w / 2).coerceAtLeast(axisStart)
        val right = left + w
        val middle = left + w / 2
    }

    private fun Canvas.bubble(b: Bubble, r: WidgetRow, mid: Float, p: Palette) {
        val (t, lead, live) = Triple(b.t, b.lead, b.live)
        val label = clockText(t.time).substring(2)
        val h = if (lead) 34f else 30f
        val w = b.w
        val x = b.left
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        fill.color = p.ground.toArgb()
        drawRoundRect(x - 2f, mid - h / 2 - 2f, x + w + 2f, mid + h / 2 + 2f, h, h, fill)
        val ink = when {
            t.cancelled -> p.inkFaint.toArgb()
            live -> {
                fill.color = r.line.color
                drawRoundRect(x, mid - h / 2, x + w, mid + h / 2, h / 2, h / 2, fill)
                r.line.ink.toArgb()
            }
            else -> {
                fill.color = p.inkFaint.toArgb()
                fill.style = Paint.Style.STROKE
                fill.strokeWidth = 1.5f
                drawRoundRect(x + 0.75f, mid - h / 2 + 0.75f, x + w - 0.75f, mid + h / 2 - 0.75f, h / 2, h / 2, fill)
                p.inkMuted.toArgb()
            }
        }
        val paint = text(if (lead) 21f else 16f, if (lead) 750 else if (live) 650 else 550, ink).apply { isStrikeThruText = t.cancelled }
        drawText(label, x + (w - paint.measureText(label)) / 2, mid - (paint.ascent() + paint.descent()) / 2, paint)
        if (t.cancelled) icon(R.drawable.ic_cancel, x + w - 8f, mid - h / 2 - 5f, 14f, p.error.toArgb())
    }

    private fun Canvas.badge(r: WidgetRow, mid: Float, p: Palette) {
        val half = Sizes.badgeHeight.value / 2
        val radius = if (r.line.mode == Mode.SUBURBAN) half else 5f
        val right = 14f + Sizes.badgeWidth.value
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = r.line.color }
        drawRoundRect(14f, mid - half, right, mid + half, radius, radius, paint)
        if (p.badgeEdge.alpha > 0f) drawRoundRect(14.5f, mid - half + 0.5f, right - 0.5f, mid + half - 0.5f, radius, radius, paint.apply { color = p.badgeEdge.toArgb(); style = Paint.Style.STROKE; strokeWidth = 1f })
        val t = text(15f, 750, r.line.ink.toArgb())
        drawText(r.line.name, (14f + right - t.measureText(r.line.name)) / 2, mid - (t.ascent() + t.descent()) / 2, t)
        if (r.line.replacement) icon(R.drawable.ic_directions_bus, (14f + right) / 2 - 8f, 6f, 16f, p.ink.toArgb())
    }

    private fun Canvas.icon(id: Int, x: Float, y: Float, size: Float, tint: Int) {
        val drawable = context.getDrawable(id)!!.mutate()
        drawable.setTint(tint)
        drawable.setBounds(0, 0, 100, 100)
        save()
        translate(x, y)
        scale(size / 100f, size / 100f)
        drawable.draw(this)
        restore()
    }

    private fun text(size: Float, weight: Int, ink: Int) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = font(context)
        fontVariationSettings = "'wght' $weight"
        textSize = size
        color = ink
    }

    /** All drawing is in dp. */
    private fun picture(height: Int, draw: Canvas.() -> Unit): Bitmap = createBitmap((width * px).toInt(), (height * px).toInt()).also {
        Canvas(it).apply { scale(px, px) }.draw()
    }

    companion object {
        /** Heights in dp. */
        const val ROW = 64
        const val SCALE = 20
        private const val LEAD_WIDTH = 40f
        private var cached: Typeface? = null

        private fun font(context: Context): Typeface = cached ?: context.resources.getFont(R.font.sofia_sans).also { cached = it }
    }
}
