package app.abfahrt.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LongState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.abfahrt.LineGroup
import app.abfahrt.R
import app.abfahrt.StationState
import app.abfahrt.ui.theme.LocalPalette
import app.abfahrt.ui.theme.Motion
import app.abfahrt.ui.theme.Radius
import app.abfahrt.ui.theme.Sizes
import app.abfahrt.ui.theme.Space
import app.abfahrt.ui.theme.Type
import kotlinx.coroutines.launch

/** Every line and direction of one station. A horizontal drag moves all lanes together, up to 60 minutes ahead. */
@Composable
fun StationScreen(state: StationState, clock: LongState, onBack: () -> Unit, onMap: () -> Unit, onFavourite: (Int) -> Unit, onRefresh: suspend () -> Unit = {}) {
    val p = LocalPalette.current
    val tools = rememberTimelineTools()
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var shift by remember { mutableFloatStateOf(0f) }
    var range by remember { mutableFloatStateOf(0f) }
    val drag = rememberScrollableState { delta ->
        val before = shift
        shift = (shift - delta).coerceIn(0f, range)
        before - shift
    }
    val scroll = remember { { shift } }
    Column(Modifier.fillMaxSize().background(p.ground).testTag("stationScreen")) {
        Row(Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = Space.xs), Arrangement.spacedBy(Space.s), Alignment.CenterVertically) {
            IconButton(R.drawable.ic_arrow_back, "back", onClick = onBack)
            Row(Modifier.weight(1f), Arrangement.spacedBy(Space.s), Alignment.CenterVertically) {
                // An empty text would load the system font.
                if (state.name.isNotEmpty()) Label(state.name, Type.title, p.ink, Modifier.weight(1f, fill = false), maxLines = 2)
                FreshnessIcon(state.freshness) { scope.launch { onRefresh() } }
            }
            IconButton(R.drawable.ic_map, "map", onClick = onMap)
        }
        Scale(
            tools,
            Modifier.padding(start = Space.l + Sizes.badgeWidth + Sizes.laneGap, end = Space.l).onSizeChanged { range = it.width.toFloat() },
            scroll,
        )
        PullRefresh(onRefresh, Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(Modifier.fillMaxSize().unfold(state.loaded).scrollable(drag, Orientation.Horizontal), list, PaddingValues(bottom = Space.xl)) {
                itemsIndexed(state.groups, { _, g -> g.line.id }) { _, g ->
                    LineSection(g, state, clock, tools, scroll, onFavourite, Modifier.animateItem())
                }
            }
        }
        if (state.groups.size > 5) {
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(p.hairline))
            LazyRow(Modifier.fillMaxWidth().background(p.surface).navigationBarsPadding(), contentPadding = PaddingValues(horizontal = Space.m, vertical = Space.xs)) {
                itemsIndexed(state.groups, { _, g -> g.line.id }) { i, g ->
                    Box(
                        Modifier.heightIn(min = Sizes.touch).clip(RoundedCornerShape(Radius.badge)).tap { scope.launch { list.animateScrollToItem(i) } }.padding(horizontal = 3.dp),
                        Alignment.Center,
                    ) { Badge(g.line) }
                }
            }
        }
    }
}

@Composable
private fun LineSection(g: LineGroup, state: StationState, clock: LongState, tools: TimelineTools, scroll: () -> Float, onFavourite: (Int) -> Unit, modifier: Modifier) {
    val p = LocalPalette.current
    var open by rememberSaveable(g.line.id) { mutableStateOf(false) }
    Column(modifier.fillMaxWidth()) {
        LineLanes(
            g.line, g.lanes, state.old, clock, tools, Modifier.padding(horizontal = Space.l, vertical = Space.xs), state.favouriteDirections, scroll,
            onAlert = if (g.alerts.isEmpty()) null else ({ open = !open }), onFavourite = onFavourite,
        )
        AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column(
                Modifier.padding(start = Space.l, end = Space.l, bottom = Space.s).fillMaxWidth().clip(RoundedCornerShape(Radius.control)).background(p.warnGround).padding(Space.m),
                Arrangement.spacedBy(Space.s),
            ) { for (text in g.alerts) Label(text, Type.body, p.ink, maxLines = 12) }
        }
        Spacer(Modifier.padding(start = Space.l).fillMaxWidth().height(1.dp).background(p.hairline))
    }
}
