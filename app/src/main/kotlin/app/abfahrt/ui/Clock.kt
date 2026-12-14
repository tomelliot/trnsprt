package app.abfahrt.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.lifecycle.coroutineScope

/** Epoch seconds. Ticks on the second while the screen is visible. Read it only while drawing, so a tick never recomposes. */
@Composable
fun rememberClock(): LongState {
    val clock = remember { mutableLongStateOf(System.currentTimeMillis() / 1000) }
    LifecycleResumeEffect(Unit) {
        val job = lifecycle.coroutineScope.launch {
            while (true) {
                val ms = System.currentTimeMillis()
                clock.longValue = ms / 1000
                delay(1000 - ms % 1000)
            }
        }
        onPauseOrDispose { job.cancel() }
    }
    return clock
}
