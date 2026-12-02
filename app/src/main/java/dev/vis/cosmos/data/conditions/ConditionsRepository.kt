package dev.vis.cosmos.data.conditions

import android.content.Context
import androidx.core.content.edit
import dev.vis.cosmos.astro.Observer
import dev.vis.cosmos.data.net.OpenDataClient
import dev.vis.cosmos.domain.net.NetworkPolicy
import dev.vis.cosmos.domain.net.OpenEndpoint
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.ZoneOffset

/** One hour of observing weather. Cloud cover in percent, visibility in metres, wind in km/h. */
data class HourConditions(
    val epochMillis: Long,
    val cloudCover: Int,
    val cloudLow: Int,
    val cloudMid: Int,
    val cloudHigh: Int,
    val visibilityM: Double,
    val humidity: Int,
    val windKmh: Double,
    val temperatureC: Double,
)

data class SkyConditions(
    val hours: List<HourConditions>,
    /** Planetary K index, 0–9, latest estimate; null if unknown. */
    val kp: Double?,
    val fetchedAt: Long,
)

/**
 * Observing weather from Open-Meteo (coordinates rounded to ~1 km) and the planetary K index from NOAA's
 * Space Weather Prediction Center. Responses are cached so the Tonight screen works offline.
 */
class ConditionsRepository(context: Context) {
    private val prefs = context.getSharedPreferences("cosmos_conditions", Context.MODE_PRIVATE)

    fun cached(): SkyConditions? {
        val w = prefs.getString("weather", null) ?: return null
        return runCatching {
            SkyConditions(parseWeather(w), prefs.getString("kp", null)?.let(::parseKp), prefs.getLong("time", 0L))
        }.getOrNull()
    }

    suspend fun refresh(observer: Observer, force: Boolean = false): SkyConditions? {
        val lat = NetworkPolicy.coarsen(observer.latitude)
        val lon = NetworkPolicy.coarsen(observer.longitude)
        val key = "$lat,$lon"
        val age = System.currentTimeMillis() - prefs.getLong("time", 0L)
        if (!force && age < OpenEndpoint.OPEN_METEO.minRefreshMinutes * 60_000L && prefs.getString("key", null) == key) return cached()
        val weather = runCatching {
            OpenDataClient.get(
                OpenEndpoint.OPEN_METEO.baseUrl + "forecast?latitude=$lat&longitude=$lon" +
                    "&hourly=cloud_cover,cloud_cover_low,cloud_cover_mid,cloud_cover_high,visibility,relative_humidity_2m,wind_speed_10m,temperature_2m" +
                    "&forecast_days=3&timezone=GMT"
            )
        }.getOrNull()
        val kp = runCatching { OpenDataClient.get(OpenEndpoint.NOAA_SWPC.baseUrl + "json/planetary_k_index_1m.json") }.getOrNull()
        prefs.edit {
            if (weather != null) {
                putString("weather", weather)
                putString("key", key)
                putLong("time", System.currentTimeMillis())
            }
            if (kp != null) putString("kp", kp)
        }
        return cached()
    }

    private fun parseWeather(json: String): List<HourConditions> {
        val h = JSONObject(json).getJSONObject("hourly")
        val time = h.getJSONArray("time")
        fun ints(name: String): JSONArray = h.getJSONArray(name)
        val out = ArrayList<HourConditions>(time.length())
        for (i in 0 until time.length()) {
            val t = LocalDateTime.parse(time.getString(i)).toInstant(ZoneOffset.UTC).toEpochMilli()
            out += HourConditions(
                t,
                ints("cloud_cover").optInt(i),
                ints("cloud_cover_low").optInt(i),
                ints("cloud_cover_mid").optInt(i),
                ints("cloud_cover_high").optInt(i),
                ints("visibility").optDouble(i, 24_000.0),
                ints("relative_humidity_2m").optInt(i),
                ints("wind_speed_10m").optDouble(i, 0.0),
                ints("temperature_2m").optDouble(i, 0.0),
            )
        }
        return out
    }

    private fun parseKp(json: String): Double? {
        val arr = JSONArray(json)
        if (arr.length() == 0) return null
        val last = arr.getJSONObject(arr.length() - 1)
        return last.optDouble("estimated_kp", last.optDouble("kp_index", Double.NaN)).takeIf { !it.isNaN() }
    }
}
