package app.abfahrt.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.LongState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.abfahrt.Block
import app.abfahrt.HomeState
import app.abfahrt.Locating
import app.abfahrt.R
import app.abfahrt.data.Favourite
import app.abfahrt.data.Line
import app.abfahrt.ui.theme.IconSize
import app.abfahrt.ui.theme.LocalPalette
import app.abfahrt.ui.theme.Motion
import app.abfahrt.ui.theme.Radius
import app.abfahrt.ui.theme.Sizes
import app.abfahrt.ui.theme.Space
import app.abfahrt.ui.theme.Type

@Composable
fun HomeScreen(
    state: HomeState,
    clock: LongState,
    onStation: (Int) -> Unit,
    onSearch: () -> Unit,
    onMap: () -> Unit,
    onAbout: () -> Unit,
    onLocation: () -> Unit,
    onForget: (Favourite) -> Unit,
    list: LazyListState = rememberLazyListState(),
    onRefresh: suspend () -> Unit = {},
) {
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    val tap: () -> Unit = remember(onRefresh) { { scope.launch { onRefresh() } } }
    val tools = rememberTimelineTools()
    // A better position can put another section first. Someone at the top of the list stays at the top.
    val first = (if (state.favouritesFirst) state.favourites.firstOrNull() else state.nearby.firstOrNull())?.key
    val atTop = !list.canScrollBackward
    // The first start draws everything at once. It has no other screen to fade from.
    val returning = remember { state.loaded }
    LaunchedEffect(first) { if (atTop && !list.isScrollInProgress) list.requestScrollToItem(0) }
    // Tells the test scripts when the list and the position have come to rest.
    val ready = state.loaded && state.locating != Locating.SEARCHING && state.locating != Locating.REFINING
    Column(Modifier.fillMaxSize().background(p.ground).testTag(if (ready) "homeReady" else "homeWaiting")) {
        val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        PullRefresh(onRefresh, Modifier.weight(1f).fillMaxWidth(), top) {
            LazyColumn(
                Modifier.fillMaxSize().unfold(Unit, on = returning).testTag("home"),
                list,
                PaddingValues(top = top + Space.s, bottom = Space.xl),
            ) {
                val favourites: LazyListScope.() -> Unit = {
                    if (state.favourites.isNotEmpty() || state.lost.isNotEmpty()) item("star", "section") { Section(R.drawable.ic_star, tools) }
                    items(state.favourites, { it.key }, { "block" }) { StationBlock(it, clock, tools, onStation, tap) }
                    items(state.lost, { "lost:${it.stationName}:${it.line}:${it.side}" }, { "lost" }) { LostFavourite(it, onForget) }
                }
                val nearby: LazyListScope.() -> Unit = {
                    val waiting = state.locating == Locating.SEARCHING && state.nearby.isEmpty()
                    if (waiting || state.nearby.isNotEmpty()) item("near", "section") { Section(R.drawable.ic_my_location, tools, pulse = state.locating == Locating.SEARCHING || state.locating == Locating.REFINING) }
                    if (waiting) items(3, { "wait$it" }, { "wait" }) { BlockSkeleton(it) }
                    items(state.nearby, { it.key }, { "block" }) { StationBlock(it, clock, tools, onStation, tap) }
                }
                if (state.favouritesFirst) {
                    favourites()
                    nearby()
                } else {
                    nearby()
                    favourites()
                }
                if (state.loaded && (state.locating == Locating.OFF || state.locating == Locating.FAILED)) item("location", "location") { LocationRow(onLocation) }
            }
        }
        BottomBar(state.timetableEnding, onSearch, onMap, onAbout)
    }
}

@Composable
private fun LazyItemScope.Section(icon: Int, tools: TimelineTools, pulse: Boolean = false) = Row(
    Modifier.animateItem(placementSpec = tween(Motion.reorderMs, easing = Motion.reorderEasing)).fillMaxWidth().padding(start = Space.l, end = Space.l, top = Space.l),
    Arrangement.spacedBy(Sizes.laneGap), Alignment.CenterVertically,
) {
    Box(Modifier.width(Sizes.badgeWidth)) { Symbol(icon, Modifier.pulse(pulse), tint = LocalPalette.current.inkFaint) }
    Scale(tools)
}

/** Stands in for a station while the first position is on its way. */
@Composable
private fun LazyItemScope.BlockSkeleton(index: Int) {
    val p = LocalPalette.current
    Column(Modifier.animateItem(tween(Motion.enterMs), null, tween(Motion.exitMs)).fillMaxWidth().shimmer(index).padding(start = Space.l, end = Space.l, top = Space.m, bottom = Space.xs)) {
        Box(Modifier.heightIn(min = 32.dp), Alignment.CenterStart) { Box(Modifier.size((150 - 24 * index).dp, 18.dp).background(p.skeleton, RoundedCornerShape(Radius.badge))) }
        repeat(2) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Sizes.laneGap), Alignment.CenterVertically) {
                Box(Modifier.size(Sizes.badgeWidth, Sizes.badgeHeight).background(p.skeleton, RoundedCornerShape(Radius.badge)))
                TimelineSkeleton()
            }
        }
    }
}

@Composable
private fun LazyItemScope.StationBlock(b: Block, clock: LongState, tools: TimelineTools, onStation: (Int) -> Unit, onRefresh: () -> Unit) {
    Column(
        Modifier.animateItem(tween(Motion.enterMs), tween(Motion.reorderMs, easing = Motion.reorderEasing), tween(Motion.enterMs))
            .fillMaxWidth().tap { onStation(b.stationId) }.padding(start = Space.l, end = Space.l, top = Space.m, bottom = Space.xs).testTag("station"),
    ) {
        StationHead(b, onRefresh)
        for ((line, lanes) in b.lanes.groupBy { it.direction.line }) androidx.compose.runtime.key(line.id) { LineLanes(line, lanes, b.old, clock, tools) }
        if (b.hidden > 0) Label("+${b.hidden}", Type.label, LocalPalette.current.inkMuted, Modifier.width(Sizes.badgeWidth).padding(bottom = Space.xs), center = true)
    }
}

/** Name, state of the data and distance. Home and the map show the same. A tap on the state of the data calls [onRefresh]. */
@Composable
fun StationHead(b: Block, onRefresh: (() -> Unit)? = null) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().heightIn(min = 32.dp), Arrangement.spacedBy(Space.s), Alignment.CenterVertically) {
        Row(Modifier.weight(1f), Arrangement.spacedBy(Space.s), Alignment.CenterVertically) {
            Label(b.name, Type.title, p.ink, Modifier.weight(1f, fill = false), maxLines = 2)
            FreshnessIcon(b.freshness, onRefresh = onRefresh)
        }
        if (b.distance != null) Label(b.distance, Type.label, p.inkMuted)
    }
}

/** A favourite that the current timetable does not contain. A tap on the cross removes it. */
@Composable
private fun LostFavourite(f: Favourite, onForget: (Favourite) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().heightIn(min = Sizes.touch).padding(start = Space.l, end = Space.s), Arrangement.spacedBy(Space.s), Alignment.CenterVertically) {
        Symbol(R.drawable.ic_warning, tint = p.warn)
        Label(listOfNotNull(f.stationName, f.line).joinToString("  "), Type.body, p.inkMuted, Modifier.weight(1f))
        IconButton(R.drawable.ic_close, "remove", tint = p.inkMuted) { onForget(f) }
    }
}

@Composable
private fun LocationRow(onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.padding(Space.l).fillMaxWidth().clip(RoundedCornerShape(Radius.surface)).background(p.surface).tap(onClick)
            .semantics { contentDescription = "location" }.padding(horizontal = Space.l, vertical = 20.dp),
        Arrangement.SpaceBetween,
        Alignment.CenterVertically,
    ) {
        Symbol(R.drawable.ic_location_off, size = IconSize.action, tint = p.inkMuted)
        Symbol(R.drawable.ic_chevron_right, size = IconSize.action)
    }
}

/** Search is in reach of the thumb. The info icon turns into a warning when the timetable is about to end. */
@Composable
private fun BottomBar(ending: Boolean, onSearch: () -> Unit, onMap: () -> Unit, onAbout: () -> Unit) {
    val p = LocalPalette.current
    Bar {
        SearchButton(Modifier.weight(1f), onSearch)
        Row {
            IconButton(R.drawable.ic_map, "map", onClick = onMap)
            IconButton(if (ending) R.drawable.ic_warning else R.drawable.ic_info, "about", tint = if (ending) p.warn else p.ink, onClick = onAbout)
        }
    }
}

/** The bar at the bottom edge of Home and the map. */
@Composable
fun Bar(content: @Composable RowScope.() -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.background(p.surface)) {
        Spacer(Modifier.fillMaxWidth().heightIn(1.dp, 1.dp).background(p.hairline))
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Space.l, vertical = Space.s), Arrangement.spacedBy(Space.s), Alignment.CenterVertically, content)
    }
}

/** Looks like the field that it opens. */
@Composable
fun SearchButton(modifier: Modifier, onClick: () -> Unit) = Box(
    modifier.heightIn(min = Sizes.touch).clip(RoundedCornerShape(Radius.surface)).background(LocalPalette.current.surfaceSunk).tap(onClick).testTag("search")
        .semantics { contentDescription = "search" }.padding(horizontal = 14.dp),
    Alignment.CenterStart,
) { Symbol(R.drawable.ic_search, size = IconSize.action) }
