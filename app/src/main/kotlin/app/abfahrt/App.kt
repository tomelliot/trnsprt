package app.abfahrt

import android.app.Application
import app.abfahrt.data.FavouriteStore
import app.abfahrt.data.NetworkMap
import app.abfahrt.data.SearchIndex
import app.abfahrt.data.TransitDb
import app.abfahrt.realtime.FakeRealtimeProvider
import app.abfahrt.realtime.RealtimeProvider
import app.abfahrt.realtime.RealtimeRepository
import app.abfahrt.realtime.RequestLog
import app.abfahrt.realtime.Schedule
import app.abfahrt.realtime.VbbRestProvider
import app.abfahrt.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import java.io.File

/** Everything the process shares. The database opens in the background as soon as the process starts. */
class AppGraph(app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val location = LocationSource(app)
    val favourites = FavouriteStore(app)

    /** True while the permission prompt is open. */
    @Volatile var asking = false
    private val requests = RequestLog(File(app.filesDir, "requests.csv"), scope)
    val ready: Deferred<Core> = scope.async(Dispatchers.IO) {
        val db = TransitDb.open(app)
        favourites.load(db)
        Core(db, favourites, RealtimeRepository(provider { s, from, to -> db.departures(s, from, to) }, File(app.cacheDir, "realtime-${db.feed.version}"), scope, log = requests), requests)
    }
    val widgets = WidgetUpdater(app, this)
    val search: Deferred<SearchIndex> = scope.async(Dispatchers.IO, CoroutineStart.LAZY) { ready.await().db.searchIndex() }

    val network: Deferred<NetworkMap> = scope.async(Dispatchers.IO, CoroutineStart.LAZY) { ready.await().db.networkMap() }

    private fun provider(schedule: Schedule): RealtimeProvider = when (BuildConfig.REALTIME) {
        "fake" -> FakeRealtimeProvider(schedule)
        else -> VbbRestProvider(schedule, "Abfahrt/${BuildConfig.VERSION_NAME} (Android; personal departures app)", requests)
    }
}

class Core(val db: TransitDb, val favourites: FavouriteStore, val realtime: RealtimeRepository, val requests: RequestLog) {
    val boards = Boards(db, realtime)
}

class App : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
    }
}
