package app.abfahrt.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.splineBasedDecay
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.VectorConverter
import androidx.compose.runtime.State
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.abfahrt.Block
import app.abfahrt.Locating
import app.abfahrt.MapState
import app.abfahrt.Place
import app.abfahrt.R
import app.abfahrt.data.Line
import androidx.compose.foundation.layout.heightIn
import kotlinx.collections.immutable.toImmutableList
import app.abfahrt.data.Mode
import app.abfahrt.map.Ink
import app.abfahrt.map.MapCamera
import app.abfahrt.map.MapStyle
import app.abfahrt.map.MapText
import app.abfahrt.map.Scene
import app.abfahrt.map.Mark
import app.abfahrt.map.Stage
import app.abfahrt.map.Tag
import app.abfahrt.map.left
import app.abfahrt.map.top
import app.abfahrt.ui.theme.IconSize
import app.abfahrt.ui.theme.LocalPalette
import app.abfahrt.ui.theme.Motion
import app.abfahrt.ui.theme.Palette
import app.abfahrt.ui.theme.Radius
import app.abfahrt.ui.theme.Sizes
import app.abfahrt.ui.theme.Space
import app.abfahrt.ui.theme.Type
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max

/** Height that the panel of a station takes away from the map. */
private val PanelHeight = 270.dp

/** Three lanes and a half. The cut lane shows that there are more. */
private val TableHeight = Sizes.lane * 3.5f

/**
 * The network around the user. A tap on a station shows its next departures and fades the lines that do not leave there. A tap
 * on a line badge leaves only that line, with its departures from the station along the route.
 */
@Composable
fun MapScreen(
    state: MapState,
    camera: MapCamera,
    clock: LongState,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    onStation: (Int) -> Unit,
    onSelect: (Int?) -> Unit,
    onMode: (Mode) -> Unit,
    onArrived: () -> Unit,
    onLine: (Line?) -> Unit,
    onLocation: () -> Unit,
    onRefresh: suspend () -> Unit = {},
    background: CoroutineContext = Dispatchers.Default,
) {
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    val panel = with(LocalDensity.current) { PanelHeight.toPx() }
    val measured = camera.size.width > 0

    // The default view follows the position. The first view of a visit is there at once.
    LaunchedEffect(state.place, measured, camera.home) {
        if (measured && camera.home && state.selected == null && (state.place != null || !camera.ready)) camera.goHome(state.place?.let { it.x to it.y }, scope, jump = !camera.ready)
    }
    // The station that the map went to. It is in view already.
    var reached by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(state.selected, state.travel, measured, state.scene != null) {
        val net = state.scene?.net
        val i = state.selected?.let { it - 1 }
        if (i == null) reached = null
        if (net == null || i == null || !measured) return@LaunchedEffect
        if (state.travel) {
            camera.show(net.x[i], net.y[i], panel, scope, jump = !camera.ready)
            reached = i
            onArrived()
        } else if (reached != i) {
            reached = null
            camera.reveal(net.x[i], net.y[i], panel, scope)
        }
    }

    Column(Modifier.fillMaxSize().background(p.ground).testTag("mapScreen")) {
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
            Network(state, camera, scope, background, clock, onSelect, onLine)
            // Keeps the icons of the status bar readable.
            Spacer(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(Brush.verticalGradient(0.6f to p.ground.copy(alpha = 0.85f), 1f to p.ground.copy(alpha = 0f))))
            Round(R.drawable.ic_arrow_back, "back", Modifier.statusBarsPadding().padding(start = Space.s, top = Space.xs), onClick = onBack)
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                val off = state.locating == Locating.OFF || state.locating == Locating.FAILED && state.place == null
                Round(
                    if (off) R.drawable.ic_location_off else R.drawable.ic_my_location, if (off) "location" else "here",
                    Modifier.align(Alignment.End).padding(Space.m),
                    pulse = state.locating == Locating.SEARCHING || state.locating == Locating.REFINING, quiet = camera.home && !off,
                ) {
                    if (off) onLocation()
                    if (!off || state.locating == Locating.FAILED) {
                        onSelect(null)
                        camera.goHome(state.place?.let { it.x to it.y }, scope)
                    }
                }
                Panel(state, clock, onStation, onLine) { scope.launch { onRefresh() } }
            }
        }
        Bar {
            SearchButton(Modifier.weight(1f), onSearch)
            Filter(state.modes, onMode)
        }
    }
}

@Composable
private fun Round(icon: Int, name: String, modifier: Modifier, pulse: Boolean = false, quiet: Boolean = false, onClick: () -> Unit) {
    val p = LocalPalette.current
    Box(modifier.size(Sizes.touch).clip(CircleShape).background(p.surface).border(1.dp, p.hairline, CircleShape).tap(onClick).semantics { contentDescription = name }, Alignment.Center) {
        Symbol(icon, Modifier.pulse(pulse), IconSize.action, if (quiet) p.inkFaint else p.ink)
    }
}

/** One switch for each mode. A mode that is off loses its ground and gets a line through it. */
@Composable
private fun Filter(modes: Set<Mode>, onMode: (Mode) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.clip(RoundedCornerShape(Radius.surface)).background(p.surfaceSunk)) {
        for (mode in Mode.entries) {
            val on = mode in modes
            val strike by animateFloatAsState(if (on) 0f else 1f, tween(Motion.exitMs), label = "strike")
            Box(
                Modifier.size(Sizes.touch).toggleable(on, role = Role.Switch) { onMode(mode) }.semantics { contentDescription = mode.name.lowercase() }.drawBehind {
                    if (strike > 0f) {
                        val from = Offset(size.width * 0.3f, size.height * 0.3f)
                        val to = from + Offset(size.width * 0.4f, size.height * 0.4f) * strike
                        drawLine(p.inkFaint, from, to, 2.dp.toPx(), StrokeCap.Round)
                    }
                },
                Alignment.Center,
            ) {
                val tint = if (on) p.ink else p.inkFaint.copy(alpha = 0.6f)
                when (mode) {
                    Mode.SUBURBAN -> Label("S", Type.title, tint)
                    Mode.SUBWAY -> Label("U", Type.title, tint)
                    Mode.TRAM -> Symbol(R.drawable.ic_tram, size = IconSize.action, tint = tint)
                    Mode.BUS -> Symbol(R.drawable.ic_directions_bus, size = IconSize.action, tint = tint)
                }
            }
        }
    }
}

/** What is selected: a station, a line, or a line at a station. A tap opens the station. */
@Composable
private fun Panel(state: MapState, clock: LongState, onStation: (Int) -> Unit, onLine: (Line?) -> Unit, onRefresh: () -> Unit) {
    val p = LocalPalette.current
    val tools = rememberTimelineTools()
    val open = if (state.selected != null) state.panel != null && !state.choosing else state.line != null && state.termini.isNotEmpty()
    var last by remember { mutableStateOf(state) }
    if (open) last = state
    AnimatedVisibility(
        open,
        enter = slideInVertically(tween(Motion.enterMs, easing = Motion.enterEasing)) { it / 3 } + fadeIn(tween(Motion.exitMs)),
        exit = slideOutVertically(tween(Motion.exitMs, easing = Motion.exitEasing)) { it / 3 } + fadeOut(tween(Motion.exitMs)),
    ) {
        val s = last
        val b = s.panel
        // Stays where it was while a line is in focus.
        val table = remember(b?.stationId) { LazyListState() }
        Column(Modifier.fillMaxWidth().background(p.ground).then(if (b != null) Modifier.tap { onStation(b.stationId) } else Modifier).testTag("panel")) {
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(p.hairline))
            Column(Modifier.padding(start = Space.l, end = Space.l, top = Space.m, bottom = Space.xs)) {
                if (b == null) {
                    s.line?.let { LineRow(it, s.termini) }
                } else if (s.line == null) {
                    StationHead(b, onRefresh)
                    Table(b, s.modes, table, clock, tools, onLine)
                } else {
                    StationHead(b, onRefresh)
                    LineBar(s, onLine)
                }
            }
        }
    }
}

/** All lines that leave the station, as far as the filter shows them. A tap on a badge leaves only that line. */
@Composable
private fun Table(b: Block, modes: Set<Mode>, list: LazyListState, clock: LongState, tools: TimelineTools, onLine: (Line?) -> Unit) {
    val groups = remember(b.lanes, modes) { b.lanes.filter { it.direction.line.mode in modes }.groupBy { it.direction.line }.toList() }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = TableHeight).testTag("table"), list) {
        items(groups, { it.first.id }) { (line, lanes) -> LineLanes(line, lanes, b.old, clock, tools, onLine = onLine) }
    }
}

@Composable
private fun LineRow(line: Line, termini: List<String>) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().heightIn(min = 32.dp).padding(bottom = Space.s), Arrangement.spacedBy(Sizes.laneGap), Alignment.CenterVertically) {
        Badge(line)
        Label(termini.joinToString(" – "), Type.title, p.ink, Modifier.weight(1f), maxLines = 2)
    }
}

/** The lines of the station. A tap on another line goes to it, and a tap on the one in focus brings all of them back. */
@Composable
private fun LineBar(state: MapState, onLine: (Line?) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        for (line in state.lanes.map { it.direction.line }.distinct()) if (line.mode in state.modes) {
            val on = state.line == line
            val view = remember { BringIntoViewRequester() }
            if (on) LaunchedEffect(Unit) { view.bringIntoView() }
            Box(Modifier.bringIntoViewRequester(view).height(Sizes.touch).toggleable(on, role = Role.Switch) { onLine(line) }.padding(end = Space.s), Alignment.Center) { Badge(line, Modifier.alpha(if (on) 1f else 0.3f)) }
        }
    }
}

// --- the map ---------------------------------------------------------------------------------

@Composable
private fun Network(state: MapState, camera: MapCamera, scope: CoroutineScope, background: CoroutineContext, clock: LongState, onSelect: (Int?) -> Unit, onLine: (Line?) -> Unit) {
    val p = LocalPalette.current
    val density = LocalDensity.current
    val context = LocalContext.current
    val text = remember(context, density) { MapText(context, density) }
    val ink = remember(p) { Ink(p.ground.toArgb(), p.ink.toArgb(), p.inkMuted.toArgb()) }
    var stage by remember { mutableStateOf<Stage?>(null) }
    var before by remember { mutableStateOf<Stage?>(null) }
    val fade = remember { Animatable(1f) }
    val scene = state.scene

    // Keeps a stage ready that is larger than the screen. Frames in between only move it.
    LaunchedEffect(scene, ink) {
        if (scene == null) return@LaunchedEffect
        var built = false
        snapshotFlow { if (camera.ready) camera.view() else null }.conflate().collect { v ->
            if (v == null || v.width == 0f || built && stage?.fits(v) == true) return@collect
            val next = withContext(background) { Stage.build(scene, v, density.density, ink) }
            if (!built && stage != null) {
                before = stage
                fade.snapTo(0f)
                scope.launch {
                    fade.animateTo(1f, tween(Motion.enterMs))
                    before = null
                }
            }
            stage = next
            built = true
        }
    }

    val here by rememberPlace(state.place)
    Box(
        Modifier.fillMaxSize().onSizeChanged(camera::resize).semantics { contentDescription = "network map" }.testTag("map")
            .mapGestures(camera, scope) { at ->
                val badge = stage?.let { badgeAt(at, it, camera) }
                if (badge != null) return@mapGestures onLine(scene?.net?.lines?.get(badge))
                val s = camera.toMap(at)
                val hit = scene?.hit(s.x, s.y, 26 * density.density / camera.scale, camera.zoom)?.let { it + 1 }
                if (hit == null) onLine(null)
                onSelect(hit)
            },
    ) {
        before?.let { Lines(it, camera, p) { 1 - fade.value } }
        stage?.let { s ->
            Lines(s, camera, p) { fade.value }
            Spacer(Modifier.fillMaxSize().drawBehind { drawIntoCanvas { tags(it.nativeCanvas, s, camera, text, p, fade.value) } })
        }
        val tools = rememberTimelineTools()
        if (state.selected != null && state.line != null) {
            Spacer(Modifier.fillMaxSize().drawBehind { if (camera.ready) alongRoute(state.lanes, state.routes, camera, clock.longValue, state.panel?.old == true, tools, p) })
        }
        here?.let { place -> Spacer(Modifier.fillMaxSize().drawBehind { place().let { position(camera.toScreen(it.x, it.y), it.accuracy * camera.scale, p) } }) }
        if (scene != null && stage != null) Stops(scene, camera)
    }
}

private class Stop(val name: String, val at: Offset)

/**
 * Gives the test scripts the stations on the screen by name, because to them the map is one picture. "mapReady" is there
 * while the map stands still. Does nothing until a script or another accessibility service is connected.
 */
@Composable
private fun Stops(scene: Scene, camera: MapCamera) {
    val access = LocalContext.current.getSystemService(AccessibilityManager::class.java)
    var stops by remember(scene) { mutableStateOf<List<Stop>?>(null) }
    LaunchedEffect(scene) {
        snapshotFlow { camera.view() }.collectLatest {
            stops = null
            if (!access.isEnabled) return@collectLatest
            delay(REST_MS)
            val zoom = camera.zoom
            stops = scene.marks.filter { !it.faded && zoom >= MapStyle.markFrom(it.kind) }
                .map { Stop(scene.net.names[it.station], camera.toScreen(scene.net.x[it.station], scene.net.y[it.station])) to it.kind }
                .filter { (s, _) -> s.at.x > 0 && s.at.y > 0 && s.at.x < camera.size.width && s.at.y < camera.size.height }
                .sortedBy { it.second }.take(MAX_STOPS).map { it.first }
        }
    }
    val list = stops ?: return
    val half = with(LocalDensity.current) { 12.dp.roundToPx() }
    Box(Modifier.fillMaxSize().testTag("mapReady")) {
        for (s in list) Spacer(Modifier.offset { IntOffset(s.at.x.toInt() - half, s.at.y.toInt() - half) }.size(24.dp).testTag("stop").semantics { contentDescription = s.name })
    }
}

private const val REST_MS = 250L
private const val MAX_STOPS = 60

/** Moves the point from fix to fix. Only drawing reads the result. */
@Composable
private fun rememberPlace(place: Place?): State<(() -> Place)?> {
    val at = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val accuracy = remember { Animatable(0f) }
    val shown = remember { mutableStateOf<(() -> Place)?>(null) }
    LaunchedEffect(place) {
        if (place == null) {
            shown.value = null
            return@LaunchedEffect
        }
        val to = Offset(place.x, place.y)
        if (shown.value == null) {
            at.snapTo(to)
            accuracy.snapTo(place.accuracy)
            shown.value = { Place(at.value.x, at.value.y, accuracy.value) }
        } else {
            launch { at.animateTo(to, tween(MOVE_MS)) }
            launch { accuracy.animateTo(place.accuracy, tween(MOVE_MS)) }
        }
    }
    return shown
}

private const val MOVE_MS = 400

/** Draws a stage once. The layer moves and stretches it without drawing again. */
@Composable
private fun Lines(stage: Stage, camera: MapCamera, p: Palette, alpha: () -> Float) {
    val paint = remember { Paint() }
    Spacer(
        Modifier.fillMaxSize().graphicsLayer {
            val k = camera.scale / stage.scale
            transformOrigin = TransformOrigin(0f, 0f)
            compositingStrategy = CompositingStrategy.ModulateAlpha
            scaleX = k
            scaleY = k
            translationX = (stage.x - camera.x) * camera.scale + camera.size.width / 2f
            translationY = (stage.y - camera.y) * camera.scale + camera.size.height / 2f
            this.alpha = alpha()
        }.drawBehind {
            drawIntoCanvas { c ->
                for (t in stage.parts) c.nativeCanvas.drawVertices(Canvas.VertexMode.TRIANGLES, t.points.size, t.points, 0, null, 0, t.colors, 0, t.indices, 0, t.indices.size, paint)
            }
            for (m in stage.marks) mark(m, stage, p)
        },
    )
}

private fun DrawScope.mark(m: Mark, s: Stage, p: Palette) {
    val net = s.scene.net
    val across = Offset(m.acrossX, m.acrossY)
    val at = Offset((net.x[m.station] - s.x) * s.scale, (net.y[m.station] - s.y) * s.scale) + across * (m.shift * s.unit)
    station(m.kind, at, across, m.half, m.thick, s.unit, m.station == s.scene.selected, p)
}

/** A station: light inside, with an edge in ink. It reaches over all of its lines. The selected one is dark inside. */
internal fun DrawScope.station(kind: Mode, at: Offset, across: Offset, half: Float, thick: Float, unit: Float, chosen: Boolean, p: Palette) {
    val edge = max(1.dp.toPx(), 0.24f * unit)
    val r = when (kind) {
        Mode.BUS -> max(1.6.dp.toPx(), 0.42f * unit)
        Mode.TRAM -> max(1.5.dp.toPx(), thick * unit * 0.95f)
        else -> max(1.5.dp.toPx(), thick * unit * 1.05f)
    }
    val reach = across * max(0f, (half - thick) * unit)
    fun pill(color: Color, radius: Float) = if (reach == Offset.Zero) drawCircle(color, radius, at) else drawLine(color, at - reach, at + reach, radius * 2, StrokeCap.Round)
    if (chosen) {
        pill(p.ink, r + 3.2f * edge)
        pill(p.ground, r + 2 * edge)
        pill(p.ink, r + edge)
    } else {
        pill(if (kind == Mode.BUS) p.inkMuted else p.ink, r + edge)
        pill(if (kind == Mode.BUS) p.ground else p.surface, r)
    }
}

/** Names and line badges. They keep their size, so they are drawn for each frame. */
private fun DrawScope.tags(c: Canvas, s: Stage, camera: MapCamera, text: MapText, p: Palette, alpha: Float) {
    val d = density
    val zoom = camera.zoom
    val metre = zoom / 1000
    val unit = s.unit * (camera.scale / s.scale) / d
    val x0 = size.width / 2 / d - camera.x * metre
    val y0 = size.height / 2 / d - camera.y * metre
    val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    for (pass in 0..1) for (t in s.tags) {
        if ((t.line != 0) != (pass == 0)) continue
        // A name fades in over the first few percent above its zoom.
        val show = (ln(zoom / t.from) / FADE).coerceIn(0f, 1f) * alpha
        if (show <= 0f) continue
        if (t.line != 0) {
            val l = (x0 + t.left(metre, unit)) * d
            val top = (y0 + t.top(metre, unit, 16f)) * d
            if (l > size.width || top > size.height || l + t.width * d < 0 || top + 16 * d < 0) continue
            badge(c, s, t, l, top, show, text, fill, p)
        } else {
            val paint = text.paint(if (t.strong) Mode.SUBWAY else t.kind)
            val l = (x0 + t.left(metre, unit)) * d
            val top = (y0 + t.top(metre, unit, 16f)) * d
            if (l > size.width || top > size.height || l + t.width * d < 0 || top + 16 * d < 0) continue
            val base = top + 8 * d - (paint.ascent() + paint.descent()) / 2
            paint.style = Paint.Style.STROKE
            paint.color = p.ground.toArgb()
            paint.alpha = (show * 235).toInt()
            c.drawText(t.text, l, base, paint)
            paint.style = Paint.Style.FILL
            paint.color = (if (t.strong || t.kind == Mode.TRAM) p.ink else p.inkMuted).toArgb()
            paint.alpha = (show * 255).toInt()
            c.drawText(t.text, l, base, paint)
        }
    }
}

private val FADE = ln(1.1f)

/** The line whose badge is at this place. */
private fun badgeAt(at: Offset, s: Stage, camera: MapCamera): Int? {
    val d = s.unit / MapStyle.unit(s.scale / camera.scale * camera.zoom)
    val metre = camera.zoom / 1000
    val unit = s.unit * (camera.scale / s.scale) / d
    val slop = 5f
    return s.tags.firstOrNull { t ->
        if (t.line == 0 || camera.zoom < t.from) return@firstOrNull false
        val l = camera.size.width / 2 / d - camera.x * metre + t.left(metre, unit)
        val top = camera.size.height / 2 / d - camera.y * metre + t.top(metre, unit, 16f)
        at.x / d in l - slop..l + t.width + slop && at.y / d in top - slop..top + 16 + slop
    }?.line
}

private fun DrawScope.badge(c: Canvas, s: Stage, t: Tag, l: Float, top: Float, show: Float, text: MapText, fill: Paint, p: Palette) {
    val line = s.scene.net.lines.getValue(t.line)
    val d = density
    val r = if (line.mode == Mode.SUBURBAN) 8 * d else 4 * d
    val edge = 1.5f * d
    fill.color = p.ground.toArgb()
    fill.alpha = (show * 255).toInt()
    c.drawRoundRect(l - edge, top - edge, l + t.width * d + edge, top + 16 * d + edge, r + edge, r + edge, fill)
    fill.color = line.color
    fill.alpha = (show * 255).toInt()
    c.drawRoundRect(l, top, l + t.width * d, top + 16 * d, r, r, fill)
    val paint = text.badge
    paint.color = line.ink.toArgb()
    paint.alpha = (show * 255).toInt()
    c.drawText(t.text, l + 4 * d, top + 8 * d - (paint.ascent() + paint.descent()) / 2, paint)
}

/** The position in ink, because colours belong to the lines. The disc is the area in which the user is. Without a [radius], the position is old and the point is hollow. */
internal fun DrawScope.position(at: Offset, radius: Float, p: Palette) {
    val dot = 7.dp.toPx()
    if (radius > dot * 1.6f) {
        drawCircle(p.ink.copy(alpha = 0.10f), radius, at)
        drawCircle(p.ink.copy(alpha = 0.45f), radius, at, style = Stroke(1.dp.toPx()))
    }
    drawCircle(p.ground, dot + 3.dp.toPx(), at)
    if (radius > 0f) drawCircle(p.ink, dot, at) else drawCircle(p.ink, dot - 1.25.dp.toPx(), at, style = Stroke(2.5.dp.toPx()))
}

/** Drag, pinch, fling, double tap, and double tap with a drag for one thumb. */
@Composable
private fun Modifier.mapGestures(camera: MapCamera, scope: CoroutineScope, onTap: (Offset) -> Unit): Modifier {
    val tap by rememberUpdatedState(onTap)
    return pointerInput(camera) {
        val decay = splineBasedDecay<Offset>(this)
        var lastTap = 0L
        var lastAt = Offset.Zero
        awaitEachGesture {
            val down = awaitFirstDown()
            camera.stop()
            val second = down.uptimeMillis - lastTap < viewConfiguration.doubleTapTimeoutMillis && (down.position - lastAt).getDistance() < 48.dp.toPx()
            val velocity = VelocityTracker()
            velocity.addPosition(down.uptimeMillis, down.position)
            var moved = false
            var way = Offset.Zero
            var up = down.uptimeMillis
            while (true) {
                val event = awaitPointerEvent()
                val fingers = event.changes.filter { it.pressed }
                up = event.changes.first().uptimeMillis
                if (fingers.isEmpty()) break
                val pan = event.calculatePan()
                way += pan
                if (!moved && (fingers.size > 1 || way.getDistance() > viewConfiguration.touchSlop)) moved = true
                if (moved) {
                    if (second && fingers.size == 1) camera.drag(Offset.Zero, exp(pan.y / 140.dp.toPx()), down.position)
                    else event.calculateCentroid().let { if (it != Offset.Unspecified) camera.drag(pan, event.calculateZoom(), it) }
                    event.changes.forEach { it.consume() }
                }
                if (fingers.size == 1) velocity.addPosition(up, fingers[0].position) else velocity.resetTracking()
            }
            if (moved) {
                lastTap = 0
                val v = velocity.calculateVelocity()
                if (!second && v.x * v.x + v.y * v.y > 300.dp.toPx() * 300.dp.toPx()) camera.fling(Offset(v.x, v.y), decay, scope)
            } else if (second) {
                lastTap = 0
                camera.closer(down.position, scope)
            } else if (up - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis) {
                lastTap = up
                lastAt = down.position
                tap(down.position)
            }
        }
    }
}
