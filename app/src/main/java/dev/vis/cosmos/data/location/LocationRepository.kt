package dev.vis.cosmos.data.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import androidx.core.content.edit
import dev.vis.cosmos.R
import dev.vis.cosmos.astro.Observer
import dev.vis.cosmos.data.net.OpenDataClient
import dev.vis.cosmos.domain.net.NetworkPolicy
import dev.vis.cosmos.domain.net.OpenEndpoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.math.abs

enum class LocationSource { DEVICE, SAVED, DEFAULT }

data class ObserverLocation(
    val observer: Observer,
    val placeName: String?,
    val source: LocationSource,
    /** Horizontal accuracy in metres, when known. */
    val accuracyM: Float? = null,
    /** "gps", "network", "fused"… */
    val provider: String? = null,
    val fixTime: Long = 0L,
)

/**
 * Where the user is standing. Uses the platform [LocationManager] only (no Play Services), reads it only
 * while the app is open, and remembers the last fix so the sky is right immediately on the next launch.
 */
class LocationRepository(private val context: Context, private val scope: CoroutineScope) {
    private val prefs = context.getSharedPreferences("cosmos_location", Context.MODE_PRIVATE)
    private val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    private val _location = MutableStateFlow(loadSaved())
    val location: StateFlow<ObserverLocation> = _location.asStateFlow()

    private var listening = false
    private val listener = LocationListener { onFix(it) }

    private val _fixing = MutableStateFlow(false)
    /** True while a fresh GPS fix is being acquired. */
    val fixing: StateFlow<Boolean> = _fixing.asStateFlow()

    fun hasGps(): Boolean = runCatching { manager.allProviders.contains(LocationManager.GPS_PROVIDER) }.getOrDefault(false)

    fun gpsEnabled(): Boolean = runCatching { manager.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)

    /**
     * Asks for one fresh fix, GPS first (accurate to metres, works offline at a dark site), then the
     * network provider. Times out after [timeoutMs].
     */
    @SuppressLint("MissingPermission")
    fun requestFix(timeoutMs: Long = 45_000L) {
        if (!hasPermission() || _fixing.value) return
        val providers = manager.getProviders(true)
        val order = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).filter { it in providers }
        if (order.isEmpty()) return
        _fixing.value = true
        val handler = android.os.Handler(Looper.getMainLooper())
        var done = false
        val finish = Runnable { if (!done) { done = true; _fixing.value = false; runCatching { manager.removeUpdates(oneShot) } } }
        oneShot = LocationListener { l ->
            onFix(l)
            if (l.provider == LocationManager.GPS_PROVIDER || l.accuracy < 100f) finish.run()
        }
        for (p in order) runCatching { manager.requestLocationUpdates(p, 1000L, 0f, oneShot, Looper.getMainLooper()) }
        handler.postDelayed(finish, timeoutMs)
    }

    private var oneShot = LocationListener { }

    fun hasPermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun loadSaved(): ObserverLocation {
        if (!prefs.contains("lat")) {
            // Greenwich until we know better: a well-known reference point, not a guess about the user.
            return ObserverLocation(Observer(51.4779, -0.0015, 46.0), context.getString(R.string.loc_default_place), LocationSource.DEFAULT)
        }
        return ObserverLocation(
            Observer(prefs.getFloat("lat", 0f).toDouble(), prefs.getFloat("lon", 0f).toDouble(), prefs.getFloat("alt", 0f).toDouble()),
            prefs.getString("name", null),
            LocationSource.SAVED,
        )
    }

    /** Starts listening for fixes (call when a screen that needs the location is visible). */
    @SuppressLint("MissingPermission")
    fun start() {
        if (listening || !hasPermission()) return
        listening = true
        val providers = manager.getProviders(true)
        providers.mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
            ?.let(::onFix)
        // Cheap continuous updates from the network and from fixes other apps make; GPS on demand below.
        for (p in listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)) {
            if (p in providers) {
                runCatching { manager.requestLocationUpdates(p, 60_000L, 200f, listener, Looper.getMainLooper()) }
            }
        }
        // One GPS fix per session unless the last one is recent and good.
        val cur = _location.value
        if (cur.source != LocationSource.DEVICE || cur.provider != LocationManager.GPS_PROVIDER ||
            System.currentTimeMillis() - cur.fixTime > 30 * 60_000L
        ) requestFix()
        if (Build.VERSION.SDK_INT >= 31 && LocationManager.FUSED_PROVIDER in providers) {
            runCatching { manager.requestLocationUpdates(LocationManager.FUSED_PROVIDER, 60_000L, 200f, listener, Looper.getMainLooper()) }
        }
    }

    fun stop() {
        if (!listening) return
        listening = false
        runCatching { manager.removeUpdates(listener) }
    }

    private fun onFix(l: Location) {
        val current = _location.value
        // Do not let a coarse network fix replace a recent, better GPS fix.
        if (current.source == LocationSource.DEVICE && current.accuracyM != null && l.hasAccuracy() &&
            l.accuracy > current.accuracyM * 4 && System.currentTimeMillis() - current.fixTime < 10 * 60_000L
        ) return
        val moved = abs(current.observer.latitude - l.latitude) > 0.01 || abs(current.observer.longitude - l.longitude) > 0.01
        val observer = Observer(l.latitude, l.longitude, if (l.hasAltitude()) l.altitude else 0.0)
        val name = if (moved || current.source == LocationSource.DEFAULT) null else current.placeName
        _location.value = ObserverLocation(
            observer, name, LocationSource.DEVICE,
            accuracyM = if (l.hasAccuracy()) l.accuracy else null,
            provider = l.provider,
            fixTime = System.currentTimeMillis(),
        )
        prefs.edit {
            putFloat("lat", l.latitude.toFloat())
            putFloat("lon", l.longitude.toFloat())
            putFloat("alt", observer.heightM.toFloat())
            if (name == null) remove("name")
        }
        if (name == null) resolveName(observer)
    }

    /** Sets a location by hand (from the place picker or a map tap). */
    fun setManual(observer: Observer, name: String?) {
        _location.value = ObserverLocation(observer, name, LocationSource.SAVED)
        prefs.edit {
            putFloat("lat", observer.latitude.toFloat())
            putFloat("lon", observer.longitude.toFloat())
            putFloat("alt", observer.heightM.toFloat())
            if (name != null) putString("name", name) else remove("name")
        }
        if (name == null) resolveName(observer)
    }

    /** Reverse-geocodes with Nominatim at ~1 km precision, once per place. */
    private fun resolveName(o: Observer) {
        scope.launch {
            val lat = NetworkPolicy.coarsen(o.latitude)
            val lon = NetworkPolicy.coarsen(o.longitude)
            val cacheKey = "geo_${lat}_$lon"
            val cached = prefs.getString(cacheKey, null)
            val name = cached ?: runCatching {
                val json = JSONObject(OpenDataClient.get("${OpenEndpoint.NOMINATIM.baseUrl}?format=jsonv2&zoom=10&lat=$lat&lon=$lon"))
                val a = json.optJSONObject("address")
                val place = listOf("city", "town", "village", "municipality", "county", "state").firstNotNullOfOrNull { k ->
                    a?.optString(k)?.takeIf { it.isNotBlank() }
                }
                val country = a?.optString("country")?.takeIf { it.isNotBlank() }
                listOfNotNull(place, country).joinToString(", ").ifBlank { null }
            }.getOrNull()
            if (name != null) {
                prefs.edit {
                    putString(cacheKey, name)
                    putString("name", name)
                }
                val cur = _location.value
                if (cur.observer == o) _location.value = cur.copy(placeName = name)
            }
        }
    }
}
