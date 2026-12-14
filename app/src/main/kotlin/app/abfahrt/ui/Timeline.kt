package app.abfahrt.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.abfahrt.Lane
import app.abfahrt.R
import app.abfahrt.data.BERLIN
import app.abfahrt.realtime.Departure
import app.abfahrt.ui.theme.LocalPalette
import app.abfahrt.ui.theme.Motion
import app.abfahrt.ui.theme.Palette
import app.abfahrt.ui.theme.Sizes
import app.abfahrt.ui.theme.Type
import java.time.Instant
import kotlin.math.abs

/** Minutes on one screen width. */
const val SPAN = 30

/** Pips sit in the lower part of a lane. The name of the direction has the strip above. */
val AxisFromBottom = 27.dp
private val NameStrip = 18.dp
private val DrawScope.axisY get() = size.height - AxisFromBottom.toPx()

/** The measurer and icons that all lanes and badges share, so each number is laid out once. */
@Stable
class TimelineTools(val measure: TextMeasurer, val cancel: Painter, val gone: Painter) {
    val lead = Type.title.copy(fontSize = 23.sp, lineHeight = 26.sp, fontWeight = FontWeight(750), fontFeatureSettings = null)
    val next = Type.label.copy(fontSize = 17.sp, lineHeight = 20.sp, fontFeatureSettings = null)
    val quiet = next.copy(fontWeight = FontWeight(550))
    val struck = next.copy(fontWeight = FontWeight(450), textDecoration = TextDecoration.LineThrough)
    val delta = Type.micro.copy(fontWeight = FontWeight(750), lineHeight = 14.sp)
    val badge = Type.label.copy(fontWeight = FontWeight(750))
    val badgeLong = Type.micro.copy(fontWeight = FontWeight(750))
    val terminus = Type.micro.copy(fontSize = 11.sp, lineHeight = 11.sp)

    fun layout(text: String, style: TextStyle): TextLayoutResult = measure.measure(text, style, maxLines = 1, softWrap = false)
}

/** Set once above all screens. A new screen then finds the numbers of the last one ready. */
val LocalTimelineTools = staticCompositionLocalOf<TimelineTools?> { null }

@Composable
fun rememberTimelineTools(): TimelineTools = LocalTimelineTools.current ?: newTimelineTools()

@Composable
fun newTimelineTools(): TimelineTools {
    val measure = rememberTextMeasurer(cacheSize = 512)
    val cancel = painterResource(R.drawable.ic_cancel)
    val gone = painterResource(R.drawable.ic_arrow_outward)
    return remember(measure, cancel, gone) { TimelineTools(measure, cancel, gone) }
}

/** HH:mm in Berlin. */
fun clockText(epoch: Long): String = Instant.ofEpochSecond(epoch).atZone(BERLIN).let { "%02d:%02d".format(it.hour, it.minute) }

/** "4" up to an hour ahead, then "22:41". */
fun figure(time: Long, now: Long): String = ((time - now) / 60).let { if (it < 60) "${it.coerceAtLeast(0)}" else clockText(time) }

/**
 * One line-direction on a time axis. The left edge is now, and the distance of a pip from it is the time left.
 *
 * Filled pip: live. Outlined pip: timetable only. Large pip: the next service that still runs. Black pip: leaving now.
 * Signed number: delay, in a filled chip when early. Struck figure with a cross: cancelled. Arrow on the axis: just left.
 * Name below a pip: the trip ends there. Dot below the axis: a service without room for its figure, red when cancelled.
 *
 * [old] draws every pip as timetable only. [scroll] moves the axis, in pixels. Clock and scroll are read while drawing.
 * [alone] leaves the axis out and puts the first service in the middle, for the samples on the symbols page.
 */
@Composable
fun Timeline(lane: Lane, clock: LongState, tools: TimelineTools, modifier: Modifier = Modifier, old: Boolean = false, height: Dp = Sizes.lane, scroll: (() -> Float)? = null, alone: Boolean = false) {
    val palette = LocalPalette.current
    val departures = lane.departures

    // A changed prediction slides its pip to the new place.
    val memory = remember { Memory() }
    val move = remember { Animatable(1f) }
    LaunchedEffect(departures) {
        if (memory.update(departures)) {
            move.snapTo(0f)
            move.animateTo(1f, tween(Motion.reorderMs, easing = Motion.reorderEasing))
        }
    }
    // Sixty seconds after a service has left, its mark fades.
    val leaving by remember(departures) { derivedStateOf { departures.firstOrNull { clock.longValue - it.time == Departure.LINGER }?.key } }
    val fade = remember { Animatable(1f) }
    LaunchedEffect(leaving) {
        if (leaving != null) {
            fade.animateTo(0f, tween(Motion.departedMs, easing = Motion.exitEasing))
        } else {
            fade.snapTo(1f)
        }
    }

    val line = lane.direction.line
    val bg = Color(line.color)
    val fg = line.ink
    Spacer(
        modifier.fillMaxWidth().height(height)
            .semantics { contentDescription = "${line.name} ${lane.direction.terminus}" }
            .drawWithCache {
                val axis = Axis(if (alone) 300.dp.toPx() else size.width, Sizes.pip.toPx())
                onDrawBehind {
                    val now = clock.longValue
                    val shift = if (alone) axis.middle(departures.first(), now) - size.width / 2 else scroll?.invoke() ?: 0f
                    if (!alone) grid(axis, palette, shift)
                    val lead = lane.lead(now)
                    if (lead != null && lead.time - now >= (if (scroll != null) 60 else SPAN + 1) * 60 && shift == 0f) {
                        beyond(tools, figure(lead.time, now), palette)
                        return@onDrawBehind
                    }
                    clipRect(left = if (shift > 0f && !alone) 0f else -12.dp.toPx(), right = size.width + (if (scroll != null) 4 else 12).dp.toPx()) {
                        val pips = ArrayList<Pip>(departures.size)
                        for (d in departures) {
                            if (now - d.time > Departure.LINGER) continue
                            if (d.hasLeft(now)) gone(tools.gone, shift, palette, if (d.key == leaving) fade.value else 1f)
                            else pips += place(d, d === lead, now, axis, shift, tools, live = d.live && !old, memory.at(d, move.value))
                        }
                        val shown = fit(pips, if (scroll != null) Float.MAX_VALUE else size.width + 12.dp.toPx())
                        for (p in pips) if (p !in shown) dot(p, if (p.d.cancelled) palette.error else if (p.live) bg else palette.inkFaint)
                        for (p in shown) if (!p.lead) body(p, palette, bg, fg, leaving = false)
                        shown.firstOrNull { it.lead }?.let { body(it, palette, bg, fg, leaving = it.d.time - now < 60) }
                        for (p in shown) tag(p, tools, palette, old)
                        termini(shown, tools, palette)
                    }
                }
            },
    )
}

/** Where each departure was before the last change. */
private class Memory {
    private var before = emptyMap<Long, Long>()
    private var current = emptyMap<Long, Long>()

    fun update(departures: List<Departure>): Boolean {
        val next = departures.associate { it.key to it.time }
        before = current
        current = next
        return next.any { (k, t) -> before[k]?.let { it != t } == true }
    }

    fun at(d: Departure, progress: Float): Float {
        val from = before[d.key] ?: return 0f
        return if (progress >= 1f) 0f else (from - d.time) * (1f - progress)
    }
}

/** Pips are centred on their time, so a pip with a 10 sits on the 10-minute line. The first one touches the now line. */
private class Axis(width: Float, private val pip: Float) {
    private val perMinute = (width - pip) / SPAN

    fun x(seconds: Float) = pip / 2 + seconds / 60f * perMinute

    fun middle(d: Departure, now: Long) = if (d.hasLeft(now)) 0f else x((d.time - now).toFloat())
}

/** Pixels from 30 to 60 minutes: how far a station screen scrolls. */
fun scrollRange(width: Float, pip: Float): Float = (width - pip)

private fun DrawScope.grid(axis: Axis, p: Palette, shift: Float, start: Color = p.ink) {
    val hair = 1.dp.toPx()
    drawRect(p.hairline, Offset(0f, axisY), Size(size.width, hair))
    for (m in 10..60 step 10) {
        val x = axis.x(m * 60f) - shift
        if (x > 0f && x <= size.width) drawRect(p.hairline, Offset(x, NameStrip.toPx()), Size(hair, size.height - NameStrip.toPx()))
    }
    drawRect(start, Offset(-2.dp.toPx(), 0f), Size(2.dp.toPx(), size.height))
}

private fun DrawScope.beyond(tools: TimelineTools, text: String, p: Palette) {
    val t = tools.layout(text, Type.title.copy(fontWeight = FontWeight(550)))
    val x = size.width - t.size.width
    drawRect(p.ground, Offset(x - 6.dp.toPx(), axisY - 2.dp.toPx()), Size(t.size.width + 6.dp.toPx(), 4.dp.toPx()))
    drawText(t, p.inkMuted, Offset(x, axisY - t.size.height / 2))
}

/** One service, laid out but not drawn. [y] is its middle. */
internal class Pip(val d: Departure, val lead: Boolean, val live: Boolean, val text: TextLayoutResult, val x: Float, val y: Float, val w: Float, val h: Float) {
    val right get() = x + w
    val middle get() = x + w / 2
}

private fun DrawScope.place(d: Departure, lead: Boolean, now: Long, axis: Axis, shift: Float, tools: TimelineTools, live: Boolean, offsetSeconds: Float): Pip {
    return pip(d, lead, now, tools, live) { w -> Offset((axis.x((d.time - now + offsetSeconds).coerceAtLeast(0f)) - w / 2).coerceAtLeast(0f) - shift + w / 2, axisY) }
}

/** [at] gets the width and returns the middle. */
internal inline fun DrawScope.pip(d: Departure, lead: Boolean, now: Long, tools: TimelineTools, live: Boolean, at: (Float) -> Offset): Pip {
    val h = (if (lead) Sizes.pipLead else Sizes.pip).toPx()
    val text = tools.layout(if (d.time < now) "0" else figure(d.time, now), if (d.cancelled) tools.struck else if (lead) tools.lead else if (live) tools.next else tools.quiet)
    val w = if (d.cancelled) text.size.width + 6.dp.toPx() else maxOf(h, text.size.width + 12.dp.toPx())
    val c = at(w)
    return Pip(d, lead, live, text, c.x - w / 2, c.y, w, h)
}

/**
 * The pips that have room for their figure. The lead always has. At a busy stop the others take turns in time order, and
 * one that would cover its neighbour becomes a dot.
 */
private fun DrawScope.fit(pips: List<Pip>, limit: Float): List<Pip> {
    val overlap = 5.dp.toPx()
    val lead = pips.firstOrNull { it.lead }
    var edge = -Float.MAX_VALUE
    return pips.filter { p ->
        val ok = p.lead || p.x >= edge - overlap && p.right <= limit && (lead == null || p.right - overlap <= lead.x || p.x >= lead.right - overlap)
        if (ok) edge = p.right
        ok
    }
}

private fun DrawScope.dot(p: Pip, color: Color) {
    if (p.middle in 0f..size.width) drawCircle(color, 2.5.dp.toPx(), Offset(p.middle, size.height - 3.dp.toPx()))
}

private fun DrawScope.gone(icon: Painter, shift: Float, p: Palette, alpha: Float) {
    val r = 10.dp.toPx()
    val c = Offset(-1.dp.toPx() - shift, axisY)
    drawCircle(p.ground, r + 2.dp.toPx(), c, alpha)
    drawCircle(p.surfaceSunk, r, c, alpha)
    icon(icon, c, 14.dp.toPx(), p.inkMuted, alpha)
}

internal fun DrawScope.body(pip: Pip, p: Palette, bg: Color, fg: Color, leaving: Boolean) {
    val (x, w, h) = Triple(pip.x, pip.w, pip.h)
    if (x > size.width + 12.dp.toPx() || pip.right < 0f) return
    val cy = pip.y
    val ring = 2.dp.toPx()
    val at = Offset(x, cy - h / 2)
    val box = Size(w, h)
    val corner = CornerRadius(h / 2)
    // A ring in the ground colour keeps neighbours apart.
    drawRoundRect(p.ground, at - Offset(ring, ring), Size(w + 2 * ring, h + 2 * ring), CornerRadius(h / 2 + ring))
    val ink = when {
        pip.d.cancelled -> p.inkFaint
        leaving && pip.live -> {
            drawRoundRect(p.ink, at, box, corner)
            p.ground
        }
        pip.live -> {
            drawRoundRect(bg, at, box, corner)
            if (p.badgeEdge.alpha > 0f) drawRoundRect(p.badgeEdge, at, box, corner, Stroke(1.dp.toPx()))
            fg
        }
        else -> {
            val s = 1.5.dp.toPx()
            drawRoundRect(p.inkFaint, at + Offset(s / 2, s / 2), Size(w - s, h - s), corner, Stroke(s))
            p.inkMuted
        }
    }
    drawText(pip.text, ink, Offset(x + (w - pip.text.size.width) / 2, cy - pip.text.size.height / 2f))
}

/** The mark at the top right corner of a pip: cancelled, late or early. */
internal fun DrawScope.tag(pip: Pip, tools: TimelineTools, p: Palette, old: Boolean) {
    val d = pip.d
    val corner = Offset(pip.right, pip.y - pip.h / 2)
    if (pip.right < 0f || pip.x > size.width) return
    if (d.cancelled) {
        icon(tools.cancel, corner + Offset(1.dp.toPx(), 2.dp.toPx()), 14.dp.toPx(), p.error, 1f)
        return
    }
    if (d.delay == 0 || old) return
    val early = d.delay < 0
    val t = tools.layout("${if (early) "−" else "+"}${abs(d.delay)}", tools.delta)
    val pad = (if (early) 4 else 2).dp.toPx()
    val at = Offset(corner.x + 9.dp.toPx() - t.size.width - pad * 2, corner.y - 4.dp.toPx())
    drawRoundRect(if (early) p.warn else p.ground, at, Size(t.size.width + pad * 2, t.size.height.toFloat()), CornerRadius(7.dp.toPx()))
    drawText(t, if (early) p.ground else p.warn, at + Offset(pad, 0f))
}

/** Names the terminus under each short working. Neighbours share the room between them. */
private fun DrawScope.termini(shown: List<Pip>, tools: TimelineTools, p: Palette) {
    val named = shown.filter { it.d.otherTerminus != null && !it.d.cancelled && it.middle in 0f..size.width }
    named.forEachIndexed { i, pip ->
        val gap = minOf(
            named.getOrNull(i - 1)?.let { pip.middle - it.middle } ?: Float.MAX_VALUE,
            named.getOrNull(i + 1)?.let { it.middle - pip.middle } ?: Float.MAX_VALUE,
            size.width,
        ) - 6.dp.toPx()
        val t = tools.measure.measure(pip.d.otherTerminus!!, tools.terminus, TextOverflow.Ellipsis, maxLines = 1, softWrap = false, constraints = Constraints(maxWidth = gap.toInt().coerceAtLeast(1)))
        val x = (pip.middle - t.size.width / 2f).coerceIn(0f, maxOf(0f, size.width - t.size.width))
        val y = minOf(axisY + pip.h / 2 - 2.dp.toPx(), size.height - t.size.height)
        drawRect(p.ground, Offset(x - 2.dp.toPx(), y), Size(t.size.width + 4.dp.toPx(), t.size.height.toFloat()))
        drawText(t, p.inkMuted, Offset(x, y))
    }
}

private fun DrawScope.icon(painter: Painter, center: Offset, side: Float, tint: Color, alpha: Float) =
    translate(center.x - side / 2, center.y - side / 2) { with(painter) { draw(Size(side, side), alpha, ColorFilter.tint(tint)) } }

/** Minute labels above the lanes. */
@Composable
fun Scale(tools: TimelineTools, modifier: Modifier = Modifier, scroll: () -> Float = { 0f }) {
    val p = LocalPalette.current
    Spacer(
        modifier.fillMaxWidth().height(20.dp).drawWithCache {
            val axis = Axis(size.width, Sizes.pip.toPx())
            onDrawBehind {
                for (m in 10..60 step 10) {
                    val x = axis.x(m * 60f) - scroll()
                    if (x < -2.dp.toPx() || x > size.width + 8.dp.toPx()) continue
                    val t = tools.layout("$m", Type.micro)
                    drawText(t, p.inkFaint, Offset(x - t.size.width / 2f, 0f))
                }
            }
        },
    )
}

/** Placeholder with the shape of a lane, for directions that have nothing to show yet. */
@Composable
fun TimelineSkeleton(modifier: Modifier = Modifier, height: Dp = Sizes.lane) {
    val p = LocalPalette.current
    Spacer(
        modifier.fillMaxWidth().height(height).drawWithCache {
            val axis = Axis(size.width, Sizes.pip.toPx())
            onDrawBehind {
                grid(axis, p, 0f, p.skeleton)
                for (m in listOf(5, 15, 25)) drawCircle(p.skeleton, Sizes.pip.toPx() / 2, Offset(axis.x(m * 60f), axisY))
            }
        },
    )
}
