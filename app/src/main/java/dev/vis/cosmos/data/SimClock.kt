package dev.vis.cosmos.data

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

/** The time machine's state: how fast simulated time runs and whether it is following the real clock. */
data class ClockState(
    /** Simulated seconds per real second. 1 = real time; negative runs backwards; 0 = paused. */
    val rate: Double = 1.0,
    /** True while simulated time equals the wall clock. */
    val live: Boolean = true,
)

/**
 * Simulated time for the whole app. Every view asks [now] for the instant to draw, so the sky, the globe
 * and the solar system always agree. Thread-safe: renderers call [now] from the GL thread.
 */
class SimClock {
    @Volatile private var anchorSim = System.currentTimeMillis()
    @Volatile private var anchorReal = SystemClock.elapsedRealtime()
    @Volatile private var rate = 1.0

    private val _state = MutableStateFlow(ClockState())
    val state: StateFlow<ClockState> = _state.asStateFlow()

    fun now(): Long {
        val real = SystemClock.elapsedRealtime()
        return anchorSim + ((real - anchorReal) * rate).toLong()
    }

    private fun reanchor() {
        anchorSim = now()
        anchorReal = SystemClock.elapsedRealtime()
    }

    @Synchronized
    fun setRate(newRate: Double) {
        reanchor()
        rate = newRate
        _state.value = ClockState(newRate, live = newRate == 1.0 && abs(anchorSim - System.currentTimeMillis()) < 2000)
    }

    @Synchronized
    fun shift(millis: Long) {
        reanchor()
        anchorSim += millis
        _state.value = ClockState(rate, live = false)
    }

    @Synchronized
    fun setTime(epochMillis: Long) {
        anchorSim = epochMillis
        anchorReal = SystemClock.elapsedRealtime()
        _state.value = ClockState(rate, live = rate == 1.0 && abs(epochMillis - System.currentTimeMillis()) < 2000)
    }

    @Synchronized
    fun resetToNow() {
        anchorSim = System.currentTimeMillis()
        anchorReal = SystemClock.elapsedRealtime()
        rate = 1.0
        _state.value = ClockState(1.0, live = true)
    }
}
