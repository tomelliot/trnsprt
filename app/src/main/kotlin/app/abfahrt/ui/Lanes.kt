package app.abfahrt.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LongState
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.abfahrt.Lane
import app.abfahrt.R
import app.abfahrt.data.Line
import app.abfahrt.ui.theme.IconSize
import app.abfahrt.ui.theme.LocalPalette
import app.abfahrt.ui.theme.Radius
import app.abfahrt.ui.theme.Sizes
import app.abfahrt.ui.theme.Space
import app.abfahrt.ui.theme.Type
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentSetOf

/**
 * One line with a lane per direction. Every screen uses this: badge on the left, then the axis, with the name of the
 * direction above it. With [onFavourite], each direction has a star and the name is its button. So the axis begins at the same place everywhere and takes the rest of the width.
 */
@Composable
fun LineLanes(
    line: Line, lanes: List<Lane>, old: Boolean, clock: LongState, tools: TimelineTools, modifier: Modifier = Modifier,
    favourites: ImmutableSet<Int> = persistentSetOf(), scroll: (() -> Float)? = null, onAlert: (() -> Unit)? = null, onFavourite: ((Int) -> Unit)? = null, onLine: ((Line) -> Unit)? = null,
) {
    val p = LocalPalette.current
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(Sizes.laneGap)) {
        val alert = when {
            onAlert != null -> Modifier.clip(RoundedCornerShape(Radius.badge)).tap(onAlert).semantics { contentDescription = "alert ${line.name}" }
            onLine != null -> Modifier.height(Sizes.lane).clip(RoundedCornerShape(Radius.badge)).tap { onLine(line) }.semantics { contentDescription = "only ${line.name}" }
            else -> Modifier
        }
        Column(Modifier.width(Sizes.badgeWidth).then(alert).padding(bottom = Space.xs), Arrangement.spacedBy(Space.xs), Alignment.CenterHorizontally) {
            Box(Modifier.height(BadgeTop - Space.xs), Alignment.BottomCenter) { if (line.replacement) Symbol(R.drawable.ic_directions_bus, size = IconSize.inline) }
            Badge(line, Modifier.fillMaxWidth(), icon = false)
            if (onAlert != null) Symbol(R.drawable.ic_warning, size = IconSize.inline, tint = p.warn)
        }
        Column(Modifier.weight(1f)) {
            for (lane in lanes) key(lane.key) {
                Box(Modifier.fillMaxWidth().height(Sizes.lane)) {
                    Timeline(lane, clock, tools, old = old, scroll = scroll)
                    val tap = if (onFavourite == null) Modifier else {
                        Modifier.height(Sizes.lane).widthIn(min = Sizes.touch).clip(RoundedCornerShape(Radius.badge)).tap { onFavourite(lane.key) }.semantics { contentDescription = "favourite ${line.name} ${lane.direction.terminus}" }
                    }
                    Row(tap.padding(start = 6.dp, end = Space.s), Arrangement.spacedBy(Space.xs)) {
                        val set = lane.key in favourites
                        if (onFavourite != null) Symbol(if (set) R.drawable.ic_star else R.drawable.ic_star_outline, size = 16.dp, tint = if (set) p.ink else p.inkFaint)
                        Label(lane.label, Type.micro, p.ink)
                    }
                }
            }
        }
    }
}

/** Puts the middle of the badge on the axis of the first lane. */
private val BadgeTop = Sizes.lane - AxisFromBottom - Sizes.badgeHeight / 2
