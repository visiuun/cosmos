package dev.vis.cosmos.data.satellites

import android.os.SystemClock
import dev.vis.cosmos.astro.Body
import dev.vis.cosmos.astro.Ephemeris
import dev.vis.cosmos.data.SimClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Positions of all satellites at one instant, packed for the GPU: per satellite
 * x, y, z (km, TEME), vx, vy, vz (km/s), category ordinal, flags.
 * Renderers extrapolate linearly from [time], which is accurate to metres over a second.
 */
class SatelliteSnapshot(val time: Long, val count: Int, val data: FloatArray, val version: Int) {
    companion object {
        const val STRIDE = 8
        const val FLAG_SUNLIT = 1
        const val FLAG_VALID = 2
        const val FLAG_BRIGHT = 4
    }
}

/**
 * Propagates every satellite with SGP4 on a background thread. In real time a full pass runs once a
 * second; when the time machine runs fast, passes run back to back so the extrapolation interval stays short.
 */
class SatelliteTracker(
    private val scope: CoroutineScope,
    private val clock: SimClock,
    private val repository: SatelliteRepository,
) {
    private val _satellites = MutableStateFlow<List<Satellite>>(emptyList())
    val satellites: StateFlow<List<Satellite>> = _satellites.asStateFlow()

    @Volatile var snapshot: SatelliteSnapshot? = null
        private set

    private var job: Job? = null
    private var version = 0

    fun start() {
        if (job != null) return
        job = scope.launch(Dispatchers.Default) {
            _satellites.value = repository.load()
            launch(Dispatchers.IO) {
                if (repository.refreshIfStale()) _satellites.value = repository.load()
            }
            val buf = DoubleArray(6)
            while (isActive) {
                val list = _satellites.value
                val started = SystemClock.elapsedRealtime()
                val t = clock.now()
                val sun = Ephemeris.geocentricEquatorialDate(Body.SUN, t).normalized()
                val sx = sun.x
                val sy = sun.y
                val sz = sun.z
                val data = FloatArray(list.size * SatelliteSnapshot.STRIDE)
                for (i in list.indices) {
                    val s = list[i]
                    val o = i * SatelliteSnapshot.STRIDE
                    var flags = if (s.bright) SatelliteSnapshot.FLAG_BRIGHT else 0
                    if (s.sgp4.valid && s.sgp4.propagateAt(t, buf)) {
                        flags = flags or SatelliteSnapshot.FLAG_VALID
                        val d = buf[0] * sx + buf[1] * sy + buf[2] * sz
                        if (d > 0) {
                            flags = flags or SatelliteSnapshot.FLAG_SUNLIT
                        } else {
                            val px = buf[0] - sx * d
                            val py = buf[1] - sy * d
                            val pz = buf[2] - sz * d
                            if (px * px + py * py + pz * pz > 6378.137 * 6378.137) flags = flags or SatelliteSnapshot.FLAG_SUNLIT
                        }
                        for (k in 0..5) data[o + k] = buf[k].toFloat()
                    }
                    data[o + 6] = s.category.ordinal.toFloat()
                    data[o + 7] = flags.toFloat()
                }
                snapshot = SatelliteSnapshot(t, list.size, data, ++version)
                val elapsed = SystemClock.elapsedRealtime() - started
                val rate = abs(clock.state.value.rate)
                val interval = when {
                    rate <= 2.0 -> 1000L
                    rate <= 60.0 -> 250L
                    else -> 16L
                }
                delay((interval - elapsed).coerceAtLeast(8L))
            }
        }
    }

    fun byId(id: Int): Satellite? = _satellites.value.firstOrNull { it.id == id }

    suspend fun forceRefresh(): Boolean {
        val ok = repository.refreshIfStale(force = true)
        if (ok) _satellites.value = repository.load()
        return ok
    }
}
