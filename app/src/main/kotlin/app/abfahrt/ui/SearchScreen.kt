package app.abfahrt.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.abfahrt.R
import app.abfahrt.data.Line
import app.abfahrt.ui.theme.IconSize
import app.abfahrt.ui.theme.LocalPalette
import app.abfahrt.ui.theme.Radius
import app.abfahrt.ui.theme.Sizes
import app.abfahrt.ui.theme.Space
import app.abfahrt.ui.theme.Type
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

@Immutable
data class Hit(val id: Int, val name: String, val lines: ImmutableList<Line>, val favourite: Boolean = false)

/** [hits] is in order of relevance, for [query]. */
@Immutable
data class SearchState(val query: String = "", val hits: ImmutableList<Hit> = persistentListOf())

/** The field sits on the keyboard and the best match sits on the field. */
@Composable
fun SearchScreen(text: TextFieldValue, state: SearchState, onText: (TextFieldValue) -> Unit, onStation: (Int) -> Unit, onBack: () -> Unit, autoFocus: Boolean = true) {
    val p = LocalPalette.current
    val focus = remember { FocusRequester() }
    val list = rememberLazyListState()
    LaunchedEffect(Unit) { if (autoFocus) focus.requestFocus() }
    LaunchedEffect(state) { list.scrollToItem(0) }
    Column(Modifier.fillMaxSize().background(p.ground).statusBarsPadding().windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("results"), list, PaddingValues(vertical = Space.s), reverseLayout = true) {
            items(state.hits, { it.id }) { Result(it, state.query, onStation) }
            if (state.hits.isEmpty() && state.query.isNotBlank()) {
                item { Box(Modifier.fillMaxWidth().padding(Space.xl), Alignment.Center) { Symbol(R.drawable.ic_search_off, size = IconSize.action, tint = p.inkMuted) } }
            }
        }
        Row(
            Modifier.padding(horizontal = Space.m, vertical = Space.s).fillMaxWidth().heightIn(min = 56.dp).background(p.surface, RoundedCornerShape(Radius.surface)).border(2.dp, p.ink, RoundedCornerShape(Radius.surface)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(R.drawable.ic_arrow_back, "back", onClick = onBack)
            BasicTextField(
                text, onText,
                Modifier.weight(1f).focusRequester(focus).testTag("field"),
                textStyle = Type.title.copy(color = p.ink),
                singleLine = true,
                cursorBrush = SolidColor(p.ink),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { state.hits.firstOrNull()?.let { onStation(it.id) } }),
            )
            if (text.text.isNotEmpty()) IconButton(R.drawable.ic_close, "clear") { onText(TextFieldValue()) }
        }
    }
}

@Composable
private fun Result(hit: Hit, query: String, onStation: (Int) -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth().tap { onStation(hit.id) }.padding(horizontal = Space.l, vertical = Space.s).testTag("hit"), Arrangement.spacedBy(6.dp)) {
        Row(Modifier.heightIn(min = 26.dp), Arrangement.spacedBy(Space.xs), Alignment.CenterVertically) {
            if (hit.favourite) Symbol(R.drawable.ic_star)
            val name = remember(hit.name, query) {
                buildAnnotatedString {
                    append(hit.name)
                    val at = if (query.isBlank()) -1 else hit.name.indexOf(query.trim(), ignoreCase = true)
                    if (at >= 0) addStyle(SpanStyle(fontWeight = FontWeight(750)), at, at + query.trim().length)
                }
            }
            BasicText(name, style = Type.title.copy(color = p.ink, fontWeight = FontWeight(550)), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.heightIn(min = Sizes.badgeHeight), Arrangement.spacedBy(Space.xs), Alignment.CenterVertically) {
            for (line in hit.lines.take(MAX_BADGES)) Badge(line, minWidth = 34.dp)
            if (hit.lines.size > MAX_BADGES) Label("+${hit.lines.size - MAX_BADGES}", Type.label, p.inkMuted)
        }
    }
}

private const val MAX_BADGES = 7
