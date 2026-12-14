package app.abfahrt.ui

import androidx.compose.ui.layout.layout
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.text.drawText
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.material3.ripple
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.abfahrt.Freshness
import app.abfahrt.R
import app.abfahrt.data.Line
import app.abfahrt.data.Mode
import app.abfahrt.ui.theme.IconSize
import app.abfahrt.ui.theme.LocalPalette
import app.abfahrt.ui.theme.Motion
import app.abfahrt.ui.theme.Opacity
import app.abfahrt.ui.theme.Radius
import app.abfahrt.ui.theme.Sizes
import app.abfahrt.ui.theme.Space

@Composable
fun Label(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier, maxLines: Int = 1, center: Boolean = false) =
    BasicText(text, modifier, style.copy(color = color, lineBreak = if (maxLines > 1) LineBreak.Heading else LineBreak.Unspecified, textAlign = if (center) TextAlign.Center else TextAlign.Unspecified), maxLines = maxLines, overflow = TextOverflow.Ellipsis)

@Composable
fun Symbol(@DrawableRes id: Int, modifier: Modifier = Modifier, size: Dp = IconSize.inline, tint: Color = LocalPalette.current.ink) =
    Icon(painterResource(id), null, modifier.size(size), tint)

@Composable
fun IconButton(@DrawableRes id: Int, name: String, modifier: Modifier = Modifier, tint: Color = LocalPalette.current.ink, onClick: () -> Unit) {
    Box(
        modifier.size(Sizes.touch).clip(RoundedCornerShape(Radius.pill)).clickable(onClick = onClick).semantics { contentDescription = name },
        Alignment.Center,
    ) { Symbol(id, size = IconSize.action, tint = tint) }
}

/** Official colours from the feed, except that white text gives way to black where its contrast is below 3:1. */
val Line.ink: Color
    get() = if (textColor and 0xFFFFFF == 0xFFFFFF && 1.05f / (Color(color).luminanceOf() + 0.05f) < 3f) Color.Black else Color(textColor)

private fun Color.luminanceOf(): Float {
    fun c(v: Float) = if (v <= 0.04045f) v / 12.92f else Math.pow((v + 0.055) / 1.055, 2.4).toFloat()
    return 0.2126f * c(red) + 0.7152f * c(green) + 0.0722f * c(blue)
}

/** S-Bahn badges are pills and all others are rectangles, as on the Berlin network map. A bus icon marks a replacement bus. */
@Composable
fun Badge(line: Line, modifier: Modifier = Modifier, height: Dp = Sizes.badgeHeight, minWidth: Dp = Sizes.badgeWidth, icon: Boolean = true) {
    val tools = rememberTimelineTools()
    val text = remember(tools, line.name) { tools.layout(line.name, if (line.name.length > 3) tools.badgeLong else tools.badge) }
    val bus = if (line.replacement && icon) painterResource(R.drawable.ic_directions_bus) else null
    val edge = LocalPalette.current.badgeEdge
    val content = with(LocalDensity.current) { text.size.width.toDp() } + if (bus == null) 0.dp else IconSize.cue + Space.xxs
    // Drawn in one piece, because a screen of search results holds dozens of badges.
    Box(
        modifier.defaultMinSize(minWidth = maxOf(minWidth, content + 10.dp)).height(height).semantics { contentDescription = line.name }.drawBehind {
            val corner = CornerRadius(if (line.mode == Mode.SUBURBAN) size.height / 2 else Radius.badge.toPx())
            val hair = 1.dp.toPx()
            drawRoundRect(Color(line.color), cornerRadius = corner)
            if (edge.alpha > 0f) drawRoundRect(edge, Offset(hair / 2, hair / 2), Size(size.width - hair, size.height - hair), corner, Stroke(hair))
            var x = (size.width - content.toPx()) / 2
            if (bus != null) {
                val side = IconSize.cue.toPx()
                translate(x, (size.height - side) / 2) { with(bus) { draw(Size(side, side), colorFilter = ColorFilter.tint(line.ink)) } }
                x += side + Space.xxs.toPx()
            }
            drawText(text, line.ink, Offset(x, (size.height - text.size.height) / 2f))
        },
    )
}

/**
 * Builds a full list over three frames, so that no single frame is late. The list gets a third of its height first, and
 * composes only what fits. The fade of the new screen covers these frames. Starts again when [content] changes.
 */
@Composable
fun Modifier.unfold(content: Any?, on: Boolean = true): Modifier {
    val part = remember(content) { mutableIntStateOf(if (on) 1 else PARTS) }
    LaunchedEffect(part) { while (part.intValue < PARTS) withFrameNanos { part.intValue++ } }
    return layout { list, space ->
        val height = space.maxHeight * part.intValue / PARTS
        val placed = list.measure(space.copy(minHeight = height, maxHeight = height))
        layout(placed.width, space.maxHeight) { placed.place(0, 0) }
    }
}

private const val PARTS = 3

/** Work in progress on this element. The alpha changes while drawing only. */
@Composable
fun Modifier.pulse(on: Boolean): Modifier {
    if (!on) return this
    val pulse = rememberInfiniteTransition(label = "pulse").animateFloat(1f, Opacity.pulseMin, infiniteRepeatable(tween(Motion.pulseMs / 2), RepeatMode.Reverse), label = "pulse")
    return graphicsLayer { alpha = pulse.value }
}

/** One turn after another, in the direction of the arrows. */
@Composable
private fun Modifier.spin(): Modifier {
    val turn = rememberInfiniteTransition(label = "spin").animateFloat(360f, 0f, infiniteRepeatable(tween(Motion.spinMs, easing = LinearEasing)), label = "turn")
    return graphicsLayer { rotationZ = turn.value }
}

/**
 * A slanted band of light that sweeps over placeholders, so the wait does not look like a standstill. Each [item] on a
 * screen starts at its own point. The golden ratio scatters these points and never puts two close together.
 */
@Composable
fun Modifier.shimmer(item: Int): Modifier {
    val light = LocalPalette.current.shimmer
    val sweep = rememberInfiniteTransition(label = "shimmer").animateFloat(0f, 1f, infiniteRepeatable(tween(Motion.shimmerMs, easing = LinearEasing)), label = "sweep")
    return graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
        val band = size.width * 0.6f
        val brush = Brush.linearGradient(listOf(light.copy(alpha = 0f), light, light.copy(alpha = 0f)), Offset.Zero, Offset(band, band * SLANT))
        val before = -band * (1 + SLANT * SLANT)
        val after = size.width + size.height * SLANT
        onDrawWithContent {
            drawContent()
            val x = before + (sweep.value + item * 0.618f + 0.2f) % 1f * (after - before)
            translate(left = x) { drawRect(brush, Offset(-x, 0f), size, blendMode = BlendMode.SrcAtop) }
        }
    }
}

/** Sideways shift of the band for each unit of height. */
private const val SLANT = 0.35f

/**
 * State of the data on one element. Nothing is shown when it is fresh. With [onRefresh], a tap on the icon asks for new
 * data. The icon stays small: Compose widens the touch area of a small target to the minimum size by itself.
 */
@Composable
fun FreshnessIcon(state: Freshness, modifier: Modifier = Modifier, onRefresh: (() -> Unit)? = null) {
    val p = LocalPalette.current
    val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val target = if (onRefresh == null || state == Freshness.FRESH) modifier else modifier
        .clickable(press, ripple(bounded = false), onClick = onRefresh)
        .semantics { contentDescription = "refresh" }
    when (state) {
        Freshness.FRESH -> Unit
        Freshness.REFRESHING -> {
            Symbol(R.drawable.ic_sync, target.spin(), tint = p.inkMuted)
        }
        Freshness.STALE -> Symbol(R.drawable.ic_history, target, tint = p.ink)
        Freshness.FAILED -> Symbol(R.drawable.ic_cloud_off, target, tint = p.error)
    }
}

/**
 * Pulling the [content] down past its top asks for new data with [onRefresh]. The indicator turns until [onRefresh]
 * returns. [top] keeps the indicator clear of the status bar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PullRefresh(onRefresh: suspend () -> Unit, modifier: Modifier = Modifier, top: Dp = 0.dp, content: @Composable BoxScope.() -> Unit) {
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    val state = rememberPullToRefreshState()
    PullToRefreshBox(
        refreshing,
        {
            if (!refreshing) scope.launch {
                refreshing = true
                try {
                    coroutineScope {
                        launch { delay(Motion.refreshMinMs) }
                        onRefresh()
                    }
                } finally {
                    refreshing = false
                }
            }
        },
        modifier,
        state,
        indicator = {
            PullToRefreshDefaults.Indicator(state, refreshing, Modifier.align(Alignment.TopCenter).padding(top = top), containerColor = p.surface, color = p.ink)
        },
        content = content,
    )
}

/** A row target with a ripple that stays inside the element. */
@Composable
fun Modifier.tap(onClick: () -> Unit): Modifier = clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, ripple(), onClick = onClick)
