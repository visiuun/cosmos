package dev.vis.cosmos.data.alerts

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dev.vis.cosmos.MainActivity
import dev.vis.cosmos.R
import dev.vis.cosmos.astro.Observer
import dev.vis.cosmos.data.conditions.ConditionsRepository
import dev.vis.cosmos.data.net.OpenDataClient
import dev.vis.cosmos.domain.net.OpenEndpoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** Notification channels, one per kind of event so each can be tuned in Android settings. */
enum class AlertChannel(val id: String, val label: String, val description: String, val importance: Int) {
    PASSES("passes", "Satellite passes", "The ISS and bright satellites crossing your sky", NotificationManager.IMPORTANCE_HIGH),
    METEORS("meteors", "Meteor showers", "The night a meteor shower peaks", NotificationManager.IMPORTANCE_DEFAULT),
    MOON("moon", "Moon phases", "Full and new moons", NotificationManager.IMPORTANCE_LOW),
    PLANETS("planets", "Planets and the Moon", "Close approaches you can see", NotificationManager.IMPORTANCE_DEFAULT),
    AURORA("aurora", "Aurora", "Geomagnetic storms strong enough for auroras near you", NotificationManager.IMPORTANCE_HIGH),
    CONDITIONS("conditions", "Clear skies", "Evenings with a clear forecast", NotificationManager.IMPORTANCE_LOW),
}

data class AlertSettings(
    val passes: Boolean = true,
    val brightSatellites: Boolean = false,
    val passLeadMinutes: Int = 10,
    val meteors: Boolean = true,
    val moon: Boolean = false,
    val planets: Boolean = true,
    val aurora: Boolean = true,
    val clearSky: Boolean = false,
    val darkSky: Boolean = false,
    val planetEvents: Boolean = true,
) {
    val any: Boolean get() = passes || meteors || moon || planets || aurora || clearSky || darkSky || planetEvents
}

/** Stores alert preferences and keeps the background planner in step with them. */
class AlertsRepository(private val context: Context) {
    private val prefs = context.getSharedPreferences("cosmos_alerts", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AlertSettings> = _settings.asStateFlow()

    private fun load(): AlertSettings {
        val d = AlertSettings()
        return AlertSettings(
            prefs.getBoolean("passes", d.passes), prefs.getBoolean("bright", d.brightSatellites),
            prefs.getInt("lead", d.passLeadMinutes), prefs.getBoolean("meteors", d.meteors), prefs.getBoolean("moon", d.moon),
            prefs.getBoolean("planets", d.planets), prefs.getBoolean("aurora", d.aurora), prefs.getBoolean("clear", d.clearSky),
            prefs.getBoolean("dark", d.darkSky), prefs.getBoolean("planet_events", d.planetEvents),
        )
    }

    fun update(transform: (AlertSettings) -> AlertSettings) {
        val s = transform(_settings.value)
        _settings.value = s
        prefs.edit {
            putBoolean("passes", s.passes); putBoolean("bright", s.brightSatellites); putInt("lead", s.passLeadMinutes)
            putBoolean("meteors", s.meteors); putBoolean("moon", s.moon); putBoolean("planets", s.planets)
            putBoolean("aurora", s.aurora); putBoolean("clear", s.clearSky)
            putBoolean("dark", s.darkSky); putBoolean("planet_events", s.planetEvents)
        }
        Alerts.schedule(context, replan = true)
    }

    fun permissionGranted(): Boolean =
        Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
}

object Alerts {
    private const val PLANNER = "sky-event-planner"

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        for (c in AlertChannel.entries) {
            nm.createNotificationChannel(NotificationChannel(c.id, c.label, c.importance).apply { description = c.description })
        }
    }

    /** Keeps a planner running every three hours while any alert is on; [replan] runs it now as well. */
    fun schedule(context: Context, replan: Boolean = false) {
        val wm = WorkManager.getInstance(context)
        val settings = AlertsRepository(context).settings.value
        if (!settings.any) {
            wm.cancelUniqueWork(PLANNER)
            return
        }
        wm.enqueueUniquePeriodicWork(
            PLANNER, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<PlannerWorker>(3, TimeUnit.HOURS).build(),
        )
        if (replan) wm.enqueueUniqueWork("$PLANNER-now", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<PlannerWorker>().build())
    }

    fun post(context: Context, channel: AlertChannel, title: String, text: String, id: Int) {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        createChannels(context)
        val open = PendingIntent.getActivity(
            context, id, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, channel.id)
            .setSmallIcon(R.drawable.ic_stat_cosmos)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(id, n) }
    }
}

/** Posts one planned notification at its time. */
class EventWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val channel = AlertChannel.entries.firstOrNull { it.id == inputData.getString("channel") } ?: return Result.success()
        Alerts.post(applicationContext, channel, inputData.getString("title").orEmpty(), inputData.getString("text").orEmpty(), inputData.getInt("nid", 1))
        return Result.success()
    }
}

/**
 * Looks a day ahead and schedules one notification per upcoming event. Everything is computed on the
 * phone; the network is only used for the aurora index and the cloud forecast.
 */
class PlannerWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val settings = AlertsRepository(ctx).settings.value
        val observer = observer(ctx)
        val now = System.currentTimeMillis()
        val events = ArrayList<SkyEvent>()
        runCatching {
            if (settings.passes) {
                val file = File(ctx.filesDir, "tle/active.tle")
                val tle = if (file.exists()) file.readText() else ctx.assets.open("tle/active.tle").bufferedReader().readText()
                val visualFile = File(ctx.filesDir, "tle/visual.tle")
                val visual = if (visualFile.exists()) visualFile.readText() else ctx.assets.open("tle/visual.tle").bufferedReader().readText()
                events += SkyEvents.passes(tle, visual, observer, now, settings.passLeadMinutes, settings.brightSatellites)
            }
        }
        if (settings.moon) events += SkyEvents.moonPhases(now)
        if (settings.meteors) events += SkyEvents.meteorShowers(now, observer)
        if (settings.planets) runCatching { events += SkyEvents.conjunctions(now, observer) }
        if (settings.planetEvents) runCatching { events += SkyEvents.planetEvents(now) }
        if (settings.darkSky) runCatching { darkSkyEvent(observer, now)?.let(events::add) }
        if (settings.clearSky) {
            val c = ConditionsRepository(ctx).refresh(observer)
            if (c != null) SkyEvents.clearSky(now, observer, c.hours.map { it.epochMillis to it.cloudCover })?.let(events::add)
        }
        if (settings.aurora) auroraCheck(ctx, observer, now)?.let(events::add)

        val wm = WorkManager.getInstance(ctx)
        val prefs = ctx.getSharedPreferences("cosmos_alerts_sent", Context.MODE_PRIVATE)
        for (e in events) {
            if (prefs.contains(e.id)) continue
            prefs.edit { putLong(e.id, now) }
            val delay = (e.notifyAt - now).coerceAtLeast(0L)
            wm.enqueueUniqueWork(
                "event-${e.id}", ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<EventWorker>()
                    .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                    .setInputData(workDataOf("channel" to e.channel.id, "title" to e.title, "text" to e.text, "nid" to e.id.hashCode()))
                    .build(),
            )
        }
        // Forget ids older than a week.
        prefs.edit { prefs.all.filter { (_, v) -> v is Long && now - v > 7 * 86_400_000L }.keys.forEach(::remove) }
        return Result.success()
    }

    /** Tonight's moonless dark window and the Milky Way core, announced at 17:00. */
    private fun darkSkyEvent(observer: Observer, now: Long): SkyEvent? {
        val zone = java.time.ZoneId.systemDefault()
        val day = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val at = day.atTime(17, 0).atZone(zone).toInstant().toEpochMilli()
        if (at < now) return null
        val noon = day.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val p = dev.vis.cosmos.ui.tonight.PhotoPlanner.compute(noon, observer)
        val dark = p.moonlessDark
        if (dark.start == null || dark.end == null || dark.end - dark.start < 90 * 60_000L) return null
        val fmt = java.time.format.DateTimeFormatter.ofPattern(if (android.text.format.DateFormat.is24HourFormat(applicationContext)) "HH:mm" else "h:mm a")
        fun c(t: Long) = fmt.format(java.time.Instant.ofEpochMilli(t).atZone(zone))
        val core = p.milkyWayCore
        val coreText = if (core.start != null && core.end != null) " The Milky Way core is up ${c(core.start)}–${c(core.end)}." else ""
        return SkyEvent(
            "dark-$day", at, AlertChannel.CONDITIONS,
            "Dark sky tonight ${c(dark.start)}–${c(dark.end)}",
            "Full darkness with no Moon for ${(dark.end - dark.start) / 3600_000}h ${((dark.end - dark.start) / 60_000) % 60}m.$coreText",
        )
    }

    private suspend fun auroraCheck(ctx: Context, observer: Observer, now: Long): SkyEvent? {
        val json = runCatching { OpenDataClient.get(OpenEndpoint.NOAA_SWPC.baseUrl + "json/planetary_k_index_1m.json") }.getOrNull() ?: return null
        val arr = JSONArray(json)
        if (arr.length() == 0) return null
        val last = arr.getJSONObject(arr.length() - 1)
        val kp = last.optDouble("estimated_kp", last.optDouble("kp_index", 0.0))
        val edge = SkyEvents.auroraEdge(kp)
        if (abs(observer.latitude) < edge - 2 || kp < 4) return null
        // At most one aurora alert every six hours.
        val slot = now / (6 * 3600_000L)
        return SkyEvent(
            id = "aurora-$slot",
            notifyAt = now,
            channel = AlertChannel.AURORA,
            title = "Aurora possible tonight (Kp ${"%.1f".format(kp)})",
            text = if (abs(observer.latitude) >= edge + 2) "A geomagnetic storm is under way. Look toward the pole once it is dark, away from city lights."
            else "Strong activity: the aurora may show low on the poleward horizon. Find a dark spot with a clear view.",
        )
    }

    private fun observer(ctx: Context): Observer {
        val p = ctx.getSharedPreferences("cosmos_location", Context.MODE_PRIVATE)
        if (!p.contains("lat")) return Observer(51.4779, -0.0015)
        return Observer(p.getFloat("lat", 0f).toDouble(), p.getFloat("lon", 0f).toDouble(), p.getFloat("alt", 0f).toDouble())
    }
}

@Suppress("unused")
private fun emptyData(): Data = Data.EMPTY
