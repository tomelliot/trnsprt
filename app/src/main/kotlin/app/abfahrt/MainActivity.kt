package app.abfahrt

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.ReportDrawnWhen
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Density
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.abfahrt.data.BERLIN
import app.abfahrt.realtime.RequestSummary
import app.abfahrt.ui.AboutScreen
import app.abfahrt.ui.AboutState
import app.abfahrt.ui.Hit
import app.abfahrt.ui.requestFacts
import app.abfahrt.ui.HomeScreen
import app.abfahrt.ui.LocalTimelineTools
import app.abfahrt.ui.newTimelineTools
import app.abfahrt.ui.LegendScreen
import app.abfahrt.ui.MapScreen
import app.abfahrt.ui.SearchScreen
import app.abfahrt.ui.SearchState
import app.abfahrt.ui.StationScreen
import app.abfahrt.ui.clockText
import app.abfahrt.ui.rememberClock
import app.abfahrt.ui.theme.AppTheme
import app.abfahrt.ui.theme.Motion
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private const val HOME = "home"
private const val SEARCH = "search"
private const val MAP = "map"
private const val ABOUT = "about"
private const val LEGEND = "legend"
private const val STATION = "station:"

class MainActivity : ComponentActivity() {
    private val graph get() = (application as App).graph
    private val home: HomeModel by viewModels { viewModelFactory { initializer { HomeModel(graph) } } }
    private val map: MapModel by viewModels { viewModelFactory { initializer { MapModel(graph, applicationContext, Density(this@MainActivity)) } } }
    private val stack = mutableStateListOf(HOME)

    private val saveLog = registerForActivityResult(CreateDocument("text/csv")) { it?.let(::save) }
    private val askLocation = registerForActivityResult(RequestMultiplePermissions()) { granted ->
        graph.asking = false
        if (granted.values.any { it }) home.locate() else home.refused()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setOnExitAnimationListener { it.remove() }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        savedInstanceState?.getStringArrayList("stack")?.let { stack.clear(); stack.addAll(it) }
        if (savedInstanceState == null) open(intent) else if (!map.opened && MAP in stack) map.open()
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { home.run() } }
        setContent { AppTheme { CompositionLocalProvider(LocalTimelineTools provides newTimelineTools()) { Root() } } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        open(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArrayList("stack", ArrayList(stack))
    }

    override fun onStart() {
        super.onStart()
        if (graph.location.permitted) {
            home.locate()
        } else if (!graph.location.asked) {
            graph.location.asked = true
            graph.asking = true
            askLocation.launch(LocationSource.PERMISSIONS)
        } else if (!graph.asking) {
            home.refused()
        }
    }

    override fun onStop() {
        super.onStop()
        graph.widgets.redraw()
    }

    private fun open(intent: Intent) {
        val station = intent.getIntExtra(EXTRA_STATION, -1)
        if (station < 0) return
        stack.clear()
        stack.add(HOME)
        stack.add("$STATION$station")
    }

    private fun push(screen: String) {
        if (stack.last() != screen) stack.add(screen)
    }

    private fun back() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    @Composable
    private fun Root() {
        BackHandler(stack.size > 1) { back() }
        // Home keeps its scroll position while another screen is on top.
        val list = rememberLazyListState()
        AnimatedContent(
            stack.last() to stack.size,
            Modifier.semantics { testTagsAsResourceId = true },
            transitionSpec = {
                val forward = targetState.second > initialState.second
                val sign = if (forward) 1 else -1
                (slideInHorizontally(tween(Motion.enterMs, easing = Motion.enterEasing)) { sign * it / 12 } + fadeIn(tween(Motion.exitMs))) togetherWith
                    fadeOut(tween(Motion.exitMs)) + slideOutHorizontally(tween(Motion.exitMs, easing = Motion.exitEasing)) { -sign * it / 24 } using SizeTransform(clip = false)
            },
            contentKey = { it.first },
            label = "screen",
        ) { (screen, _) ->
            when {
                screen == HOME -> Home(list)
                screen == SEARCH -> Search()
                screen == MAP -> Map()
                screen == ABOUT -> About()
                screen == LEGEND -> LegendScreen(::back)
                else -> Station(screen.removePrefix(STATION).toInt())
            }
        }
    }

    @Composable
    private fun WhileVisible(vararg keys: Any?, state: Lifecycle.State = Lifecycle.State.RESUMED, block: suspend CoroutineScope.() -> Unit) {
        val owner = LocalLifecycleOwner.current
        LaunchedEffect(owner, *keys) { owner.repeatOnLifecycle(state, block) }
    }

    @Composable
    private fun Home(list: androidx.compose.foundation.lazy.LazyListState) {
        val state by home.state.collectAsStateWithLifecycle()
        val clock = rememberClock()
        ReportDrawnWhen { state.loaded }
        WhileVisible { home.poll() }
        LaunchedEffect(list) {
            snapshotFlow {
                list.layoutInfo.visibleItemsInfo.mapNotNull { (it.key as? String)?.drop(1)?.toIntOrNull() }.toSet() to (list.firstVisibleItemIndex == 0)
            }.distinctUntilChanged().collect { (ids, top) -> home.onVisible(ids, top) }
        }
        HomeScreen(
            state, clock, { push("$STATION$it") }, { push(SEARCH) }, { openMap() }, { push(ABOUT) },
            onLocation = ::requestLocation, onForget = { home.forget(it) }, list = list, onRefresh = home::refresh,
        )
    }

    /** Asks again while Android still shows the prompt, and opens the app settings after that. */
    private fun requestLocation() {
        if (graph.location.permitted) home.locate()
        else if (shouldShowRequestPermissionRationale(LocationSource.PERMISSIONS[0])) askLocation.launch(LocationSource.PERMISSIONS)
        else startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    }

    @Composable
    private fun Station(id: Int) {
        val model = remember(id) { StationModel(graph, id) }
        val state by model.state.collectAsStateWithLifecycle()
        WhileVisible(model, state = Lifecycle.State.STARTED) { model.run() }
        WhileVisible(model) { model.poll() }
        StationScreen(state, rememberClock(), ::back, { openMap(id) }, model::toggle, model::refresh)
    }

    @Composable
    private fun Search() {
        var text by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
        var state by remember { mutableStateOf(SearchState()) }
        LaunchedEffect(text.text) {
            val query = text.text
            state = withContext(Dispatchers.Default) {
                val db = graph.ready.await().db
                val marked = graph.favourites.list.value.items.mapNotNull { it.stationId }.distinct()
                val stations = if (query.isBlank()) marked.mapNotNull(db::station) else graph.search.await().search(query)
                SearchState(query, stations.map { s -> Hit(s.id, s.name, db.lines(s.id).toImmutableList(), s.id in marked) }.toImmutableList())
            }
        }
        SearchScreen(text, state, { text = it }, { id ->
            // Back from the station leads to where the search began.
            if (stack.last() == SEARCH) stack.removeAt(stack.lastIndex)
            if (stack.last() == MAP) map.show(id) else push("$STATION$id")
        }, ::back)
    }

    /** From a station, the map shows this station. A map that is already open below comes back. */
    private fun openMap(station: Int? = null) {
        val open = stack.indexOf(MAP)
        if (open < 0) {
            map.open(station)
            push(MAP)
        } else {
            station?.let(map::show)
            while (stack.lastIndex > open) stack.removeAt(stack.lastIndex)
        }
    }

    @Composable
    private fun Map() {
        val state by map.state.collectAsStateWithLifecycle()
        BackHandler(state.selected != null || state.line != null) { map.undo() }
        WhileVisible(state = Lifecycle.State.STARTED) { map.run() }
        WhileVisible(graph.location.permitted) { map.follow() }
        WhileVisible { map.board() }
        MapScreen(
            state, map.camera, rememberClock(), ::back, { push(SEARCH) }, { push("$STATION$it") }, map::select, map::toggle, map::arrived, map::focus,
            onLocation = ::requestLocation, onRefresh = map::refresh,
        )
    }

    @Composable
    private fun About() {
        var state by remember { mutableStateOf<AboutState?>(null) }
        WhileVisible { withContext(Dispatchers.Default) { graph.ready.await().let { core -> core.realtime.health.collect { state = about(core, it, core.requests.summary()) } } } }
        state?.let { AboutScreen(it, ::back, { push(LEGEND) }, { saveLog.launch("abfahrt-requests.csv") }) { url -> startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
    }

    private fun about(core: Core, h: app.abfahrt.realtime.Health, r: RequestSummary?): AboutState {
        val feed = core.db.feed
        val today = LocalDate.now(BERLIN)
        val date = DateTimeFormatter.ofPattern("dd.MM.yyyy")
        return AboutState(
            h.provider, h.lastSuccess?.let(::clockText), h.lastError, h.lastErrorAt?.let(::clockText), feed.validTo.format(date),
            ChronoUnit.DAYS.between(today, feed.validTo).toInt().takeIf { feed.expiresSoon(today) }, feed.validFrom.format(date), feed.version.substringAfterLast('-'),
            r?.let(::requestFacts),
        )
    }

    private fun save(target: Uri) {
        val context = applicationContext
        graph.scope.launch(Dispatchers.IO) {
            runCatching { context.contentResolver.openOutputStream(target, "wt")?.use { it.write(graph.ready.await().requests.csv().encodeToByteArray()) } }
                .onFailure { Log.w("About", "The log was not saved", it) }
        }
    }

    companion object {
        private const val EXTRA_STATION = "station"

        fun stationIntent(context: Context, station: Int): Intent = Intent(context, MainActivity::class.java)
            .setAction("$STATION$station").putExtra(EXTRA_STATION, station).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
}
