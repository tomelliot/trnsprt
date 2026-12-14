package app.abfahrt

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest
import androidx.core.content.edit
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.withTimeoutOrNull

/** [accuracy] is the radius in metres around the true position. [confirmed] is false for a position from an earlier time. */
data class Position(val lat: Double, val lon: Double, val accuracy: Float, val confirmed: Boolean) {
    /** Good enough to show distances as exact. */
    val exact get() = confirmed && accuracy <= 50f
}

/** Foreground location without Play Services. Emits the cached position, the last known one, then fixes that get more precise. */
class LocationSource(private val context: Context) {
    private val manager by lazy { context.getSystemService(LocationManager::class.java) }
    private val prefs by lazy { context.getSharedPreferences("location", Context.MODE_PRIVATE) }

    val permitted get() = PERMISSIONS.any { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    var asked: Boolean
        get() = prefs.getBoolean("asked", false)
        set(value) = prefs.edit { putBoolean("asked", value) }

    fun cached(): Position? = if (prefs.contains("lat")) Position(Double.fromBits(prefs.getLong("lat", 0)), Double.fromBits(prefs.getLong("lon", 0)), 0f, false) else null

    /** Ends when a fix is precise enough, or after [TIMEOUT]. */
    fun positions(): Flow<Position> = flow {
        lastKnown()?.let { emit(remember(it)) }
        withTimeoutOrNull(TIMEOUT) {
            var best = Float.MAX_VALUE
            updates().takeWhile { best > PRECISE }.collect {
                if (it.accuracy <= best) {
                    best = it.accuracy
                    emit(remember(it))
                }
            }
        }
    }

    /** Every fix, for as long as someone listens. */
    fun follow(): Flow<Position> = flow {
        lastKnown()?.let { emit(remember(it)) }
        updates().collect { emit(remember(it)) }
    }

    /** The newest position since the start of the app. */
    @Volatile var last: Position? = null
        private set

    private fun remember(l: Location): Position {
        prefs.edit {
            putLong("lat", l.latitude.toRawBits())
            putLong("lon", l.longitude.toRawBits())
        }
        return Position(l.latitude, l.longitude, l.accuracy, l.elapsedRealtimeAgeMillis < RECENT).also { last = it }
    }

    @SuppressLint("MissingPermission")
    private fun lastKnown(): Location? = runCatching { manager.getProviders(true).mapNotNull { manager.getLastKnownLocation(it) }.maxByOrNull { it.elapsedRealtimeNanos } }.getOrNull()

    @SuppressLint("MissingPermission")
    private fun updates(): Flow<Location> = callbackFlow {
        val listener = LocationListener { trySend(it) }
        runCatching {
            val provider = if (manager.hasProvider(LocationManager.FUSED_PROVIDER)) LocationManager.FUSED_PROVIDER else LocationManager.GPS_PROVIDER
            manager.requestLocationUpdates(provider, LocationRequest.Builder(1_000).setQuality(LocationRequest.QUALITY_HIGH_ACCURACY).build(), { it.run() }, listener)
        }.onFailure { close() }
        awaitClose { manager.removeUpdates(listener) }
    }

    companion object {
        const val TIMEOUT = 20_000L

        /** Metres. A fix this good ends the search. */
        const val PRECISE = 20f

        /** Milliseconds. A younger position counts as current. */
        private const val RECENT = 60_000L
        val PERMISSIONS = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
    }
}
