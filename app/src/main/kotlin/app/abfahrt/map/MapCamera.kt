package app.abfahrt.map

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.VectorConverter
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import app.abfahrt.ui.theme.Motion
import kotlin.math.exp
import kotlin.math.ln
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The part of the map on the screen. Only drawing reads it, so a moving map composes nothing.
 * [x], [y] is the place in the middle, in metres. [scale] is px per metre.
 */
@Stable
class MapCamera(private val density: Float) {
    var x by mutableFloatStateOf(0f)
        private set
    var y by mutableFloatStateOf(0f)
        private set
    var scale by mutableFloatStateOf(0f)
        private set
    var size by mutableStateOf(IntSize.Zero)
        private set

    /** True until a finger moves the map. The map follows the position until then. */
    var home by mutableStateOf(true)
        private set
    private var target: Triple<Float, Float, Float>? = null
    private var motion: Job? = null

    val zoom get() = scale / density * 1000
    val ready get() = scale > 0f

    /** The next [goHome] jumps. */
    fun reset() {
        stop()
        scale = 0f
        home = true
    }

    fun view() = View(x, y, scale, size.width.toFloat(), size.height.toFloat())

    fun toScreen(px: Float, py: Float) = Offset((px - x) * scale + size.width / 2f, (py - y) * scale + size.height / 2f)

    fun toMap(p: Offset) = Offset((p.x - size.width / 2f) / scale + x, (p.y - size.height / 2f) / scale + y)

    fun resize(to: IntSize) {
        // Keeps the width of the view when the phone turns.
        if (size.width > 0 && to.width > 0) scale *= to.width / size.width.toFloat()
        size = to
    }

    /** px per metre for a view with this radius. */
    private fun around(radius: Float) = size.width / (2 * radius)

    /** [place] is null without a position. The default view is then the inner city. */
    fun goHome(place: Pair<Float, Float>?, scope: CoroutineScope, jump: Boolean = false) {
        home = true
        val (tx, ty) = place ?: (0f to 0f)
        move(tx, ty, around(if (place == null) CITY else NEAR), scope, jump)
    }

    /** Brings a place into view. A far view comes closer, and a close one stays as it is. */
    fun show(px: Float, py: Float, below: Float, scope: CoroutineScope, jump: Boolean = false) {
        home = false
        val s = maxOf(scale, around(NEAR))
        move(px, py + below / 2 / s, s, scope, jump)
    }

    /** Moves the map as little as possible, so that a place is clear of the panel and the edges. */
    fun reveal(px: Float, py: Float, below: Float, scope: CoroutineScope) {
        val p = toScreen(px, py)
        val edge = 72 * density
        val dx = (p.x - p.x.coerceIn(edge, size.width - edge)) / scale
        val dy = (p.y - p.y.coerceIn(edge * 1.5f, (size.height - below - edge).coerceAtLeast(edge * 1.5f))) / scale
        if (dx != 0f || dy != 0f) {
            home = false
            move(x + dx, y + dy, scale, scope, false)
        }
    }

    private fun move(tx: Float, ty: Float, s: Float, scope: CoroutineScope, jump: Boolean) {
        if (target == Triple(tx, ty, s) && motion?.isActive == true) return
        motion?.cancel()
        if (jump || !ready) {
            set(tx, ty, s)
            return
        }
        target = Triple(tx, ty, s)
        val x0 = x
        val y0 = y
        val s0 = scale
        motion = scope.launch {
            animate(0f, 1f, animationSpec = tween(if (s0 == s) Motion.reorderMs else MOVE, easing = Motion.reorderEasing)) { t, _ ->
                val now = exp(ln(s0) + (ln(s) - ln(s0)) * t)
                // The target moves over the screen in a straight line while the zoom changes.
                val k = if (s0 == s) t else ((1 / now - 1 / s0) / (1 / s - 1 / s0))
                set(x0 + (tx - x0) * k, y0 + (ty - y0) * k, now)
            }
        }
    }

    fun stop() {
        motion?.cancel()
        target = null
    }

    /** One step of a gesture: the point under the fingers stays under them. */
    fun drag(pan: Offset, zoom: Float, centre: Offset) {
        home = false
        val before = toMap(centre - pan)
        val s = (scale * zoom).coerceIn(MapStyle.MIN_ZOOM * density / 1000, MapStyle.MAX_ZOOM * density / 1000)
        set(before.x - (centre.x - size.width / 2f) / s, before.y - (centre.y - size.height / 2f) / s, s)
    }

    fun fling(velocity: Offset, spec: DecayAnimationSpec<Offset>, scope: CoroutineScope) {
        stop()
        motion = scope.launch {
            var last = Offset.Zero
            AnimationState(Offset.VectorConverter, Offset.Zero, velocity).animateDecay(spec) {
                val step = value - last
                last = value
                set(x - step.x / scale, y - step.y / scale, scale)
            }
        }
    }

    /** One step closer around a point on the screen. */
    fun closer(at: Offset, scope: CoroutineScope) {
        val p = toMap(at)
        val s = (scale * 2).coerceAtMost(MapStyle.MAX_ZOOM * density / 1000)
        home = false
        move(p.x - (at.x - size.width / 2f) / s, p.y - (at.y - size.height / 2f) / s, s, scope, false)
    }

    private fun set(px: Float, py: Float, s: Float) {
        x = px.coerceIn(-EDGE, EDGE)
        y = py.coerceIn(-EDGE, EDGE)
        scale = s
    }

    companion object {
        /** Radius of the default view in metres: the width of the screen is 2 km. */
        const val NEAR = 1_000f
        private const val CITY = 7_500f
        private const val EDGE = 24_000f
        private const val MOVE = 450
    }
}
