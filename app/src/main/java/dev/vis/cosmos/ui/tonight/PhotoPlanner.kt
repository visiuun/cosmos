package dev.vis.cosmos.ui.tonight

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.vis.cosmos.R
import dev.vis.cosmos.astro.AstroTime
import dev.vis.cosmos.astro.Body
import dev.vis.cosmos.astro.Coordinates
import dev.vis.cosmos.astro.DEG
import dev.vis.cosmos.astro.Ephemeris
import dev.vis.cosmos.astro.Observer
import dev.vis.cosmos.astro.RiseSet
import dev.vis.cosmos.astro.Vec3
import dev.vis.cosmos.ui.components.ConnectedChoice
import dev.vis.cosmos.ui.components.ControlLabel
import dev.vis.cosmos.ui.components.TelemetrySize
import dev.vis.cosmos.ui.components.TelemetryTile
import dev.vis.cosmos.ui.components.TileCard
import dev.vis.cosmos.ui.components.TileRow
import dev.vis.cosmos.ui.components.TileTone
import dev.vis.cosmos.ui.format.Fmt
import dev.vis.cosmos.ui.theme.Symbols
import kotlin.math.roundToInt

/** A time window, or null ends when it did not happen. */
data class Window(val start: Long?, val end: Long?)

data class PhotoTimes(
    val goldenEvening: Window,
    val blueEvening: Window,
    val blueMorning: Window,
    val goldenMorning: Window,
    /** Astronomical darkness with the Moon below the horizon. */
    val moonlessDark: Window,
    /** Galactic centre more than 10° up during astronomical darkness. */
    val milkyWayCore: Window,
    val coreBestTime: Long?,
    val coreBestAltitude: Double,
    val coreBestAzimuth: Double,
)

object PhotoPlanner {
    /** Sagittarius A*, the direction of the galactic centre (J2000). */
    private val GALACTIC_CENTRE: Vec3 = Vec3.fromSpherical((17 + 45.0 / 60 + 40.04 / 3600) * 15 * DEG, -(29 + 0.0 / 60 + 28.1 / 3600) * DEG)

    fun compute(anchorNoon: Long, observer: Observer): PhotoTimes {
        val day = 24 * 3600_000L
        val sun = RiseSet.bodyAltitude(Body.SUN, observer)
        fun crossing(th: Double) = RiseSet.search(anchorNoon, day, 5 * 60_000L, th, sun)
        val p6 = crossing(6.0)
        val m4 = crossing(-4.0)
        val m6 = crossing(-6.0)
        val dark = crossing(RiseSet.ASTRONOMICAL_TWILIGHT)

        // Sample the night every 5 minutes for the Moon and the galactic centre.
        var moonlessStart: Long? = null
        var moonlessEnd: Long? = null
        var coreStart: Long? = null
        var coreEnd: Long? = null
        var bestT: Long? = null
        var bestAlt = -90.0
        var bestAz = 0.0
        val from = dark.set
        val to = dark.rise
        if (from != null && to != null && to > from) {
            val gcAlt = RiseSet.fixedAltitude(GALACTIC_CENTRE, observer)
            var t = from
            while (t <= to) {
                val moonAlt = Ephemeris.position(Body.MOON, t, observer).trueAltitude
                if (moonAlt < -0.5) {
                    if (moonlessStart == null) moonlessStart = t
                    moonlessEnd = t
                }
                val a = gcAlt(t)
                if (a > 10) {
                    if (coreStart == null) coreStart = t
                    coreEnd = t
                }
                if (a > bestAlt) {
                    bestAlt = a
                    bestT = t
                    val p = Coordinates.precession(AstroTime.centuriesTT(t))
                    val enu = Coordinates.equatorialToEnu(AstroTime.lst(t, observer.lonRad), observer.latRad) * (p * GALACTIC_CENTRE)
                    bestAz = Coordinates.enuToHorizontal(enu).azimuth
                }
                t += 5 * 60_000L
            }
        }
        return PhotoTimes(
            Window(p6.set, m4.set), Window(m4.set, m6.set), Window(m6.rise, m4.rise), Window(m4.rise, p6.rise),
            Window(moonlessStart, moonlessEnd), Window(coreStart, coreEnd),
            bestT.takeIf { bestAlt > 10 }, bestAlt, bestAz,
        )
    }
}

@Composable
fun PhotoCard(modifier: Modifier, times: PhotoTimes) {
    val context = LocalContext.current
    fun w(win: Window): String =
        if (win.start == null || win.end == null) "—" else "${Fmt.clock(context, win.start)}–${Fmt.clock(context, win.end)}"
    // Half-width tiles show the start large and the end beneath, so a 12-hour range never truncates.
    fun from(win: Window): String = win.start?.let { Fmt.clock(context, it) } ?: "—"
    val untilFormat = stringResource(R.string.photo_until)
    fun until(win: Window): String? = win.end?.takeIf { win.start != null }?.let { untilFormat.format(Fmt.clock(context, it)) }
    TileCard(modifier, title = stringResource(R.string.photo_title), icon = Symbols.PhotoCamera) {
        TileRow {
            TelemetryTile(stringResource(R.string.photo_golden_hour), from(times.goldenEvening), Modifier.weight(1f), size = TelemetrySize.SMALL, tone = TileTone.TERTIARY, supporting = until(times.goldenEvening))
            TelemetryTile(stringResource(R.string.photo_blue_hour), from(times.blueEvening), Modifier.weight(1f), size = TelemetrySize.SMALL, tone = TileTone.SECONDARY, supporting = until(times.blueEvening))
        }
        TileRow {
            TelemetryTile(
                stringResource(R.string.photo_dark_no_moon), w(times.moonlessDark), Modifier.weight(1f), icon = Symbols.DarkMode, size = TelemetrySize.SMALL, tone = TileTone.PRIMARY,
                supporting = stringResource(if (times.moonlessDark.start == null) R.string.photo_moon_all_night else R.string.photo_best_faint),
            )
        }
        TileRow {
            TelemetryTile(
                stringResource(R.string.photo_milky_way_core), w(times.milkyWayCore), Modifier.weight(1f), icon = Symbols.AutoAwesome, size = TelemetrySize.SMALL,
                supporting = times.coreBestTime?.let {
                    stringResource(R.string.photo_core_highest, Fmt.clock(context, it), times.coreBestAltitude.roundToInt(), Coordinates.compassPoint(times.coreBestAzimuth))
                } ?: stringResource(R.string.photo_core_none),
            )
        }
        TileRow {
            TelemetryTile(stringResource(R.string.photo_morning_blue), from(times.blueMorning), Modifier.weight(1f), size = TelemetrySize.SMALL, supporting = until(times.blueMorning))
            TelemetryTile(stringResource(R.string.photo_morning_golden), from(times.goldenMorning), Modifier.weight(1f), size = TelemetrySize.SMALL, supporting = until(times.goldenMorning))
        }
    }
}

/** Longest exposure before stars trail, by the 500 rule and the more precise NPF rule. */
@Composable
fun ExposureCard(modifier: Modifier) {
    var focal by rememberSaveable { mutableFloatStateOf(24f) }
    var aperture by rememberSaveable { mutableFloatStateOf(2.8f) }
    var sensor by rememberSaveable { mutableStateOf("Full frame") }
    val crop = when (sensor) { "APS-C" -> 1.5f; "Micro 4/3" -> 2f; "Phone" -> 6f; else -> 1f }
    // Typical pixel pitch for each sensor class, micrometres.
    val pitch = when (sensor) { "APS-C" -> 3.9f; "Micro 4/3" -> 3.3f; "Phone" -> 1.0f; else -> 5.9f }
    val rule500 = 500f / (focal * crop)
    val npf = (35f * aperture + 30f * pitch) / (focal * crop)
    TileCard(modifier, title = stringResource(R.string.photo_exposure_title), icon = Symbols.Timer) {
        ConnectedChoice(
            listOf("Full frame", "APS-C", "Micro 4/3", "Phone"), sensor, { sensor = it },
            label = {
                when (it) {
                    "Full frame" -> stringResource(R.string.photo_sensor_full_frame)
                    "Phone" -> stringResource(R.string.photo_sensor_phone)
                    else -> it
                }
            },
        )
        ControlLabel(
            if (crop != 1f) stringResource(R.string.photo_focal_length_equiv, focal.roundToInt(), (focal * crop).roundToInt())
            else stringResource(R.string.photo_focal_length, focal.roundToInt())
        )
        Slider(value = focal, onValueChange = { focal = it }, valueRange = 8f..200f, modifier = Modifier.padding(horizontal = 8.dp))
        ControlLabel(stringResource(R.string.photo_aperture, Fmt.decimal(aperture.toDouble(), 1)))
        Slider(value = aperture, onValueChange = { aperture = (it * 10).roundToInt() / 10f }, valueRange = 1.2f..8f, modifier = Modifier.padding(horizontal = 8.dp))
        TileRow {
            TelemetryTile(stringResource(R.string.photo_npf_rule), stringResource(R.string.photo_seconds, Fmt.decimal(npf.toDouble(), 1)), Modifier.weight(1f), size = TelemetrySize.MEDIUM, tone = TileTone.PRIMARY, supporting = stringResource(R.string.photo_npf_supporting))
            TelemetryTile(stringResource(R.string.photo_500_rule), stringResource(R.string.photo_seconds, Fmt.decimal(rule500.toDouble(), 1)), Modifier.weight(1f), size = TelemetrySize.MEDIUM, supporting = stringResource(R.string.photo_500_supporting))
        }
        Row(Modifier.padding(8.dp)) {
            Text(
                stringResource(R.string.photo_tips),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
