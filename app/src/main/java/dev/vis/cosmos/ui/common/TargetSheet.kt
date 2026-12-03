package dev.vis.cosmos.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.vis.cosmos.R
import dev.vis.cosmos.astro.AstroTime
import dev.vis.cosmos.astro.Body
import dev.vis.cosmos.astro.DEG
import dev.vis.cosmos.astro.Ephemeris
import dev.vis.cosmos.astro.Observer
import dev.vis.cosmos.astro.PassPredictor
import dev.vis.cosmos.astro.RiseSet
import dev.vis.cosmos.astro.SatelliteMath
import dev.vis.cosmos.astro.SatellitePass
import dev.vis.cosmos.ui.components.MoonPhaseBadge
import dev.vis.cosmos.ui.components.TelemetrySize
import dev.vis.cosmos.ui.components.TelemetryTile
import dev.vis.cosmos.ui.components.TileCard
import dev.vis.cosmos.ui.components.TileRow
import dev.vis.cosmos.ui.components.TileTone
import dev.vis.cosmos.ui.format.Fmt
import dev.vis.cosmos.ui.target.Target
import dev.vis.cosmos.ui.target.TargetResolver
import dev.vis.cosmos.ui.theme.CosmosTheme
import dev.vis.cosmos.ui.theme.Symbol
import dev.vis.cosmos.ui.theme.Symbols
import dev.vis.cosmos.ui.theme.TileTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/** Actions a sheet can offer; each is shown only when its callback is not null. */
class TargetActions(
    val findInSky: ((Target) -> Unit)? = null,
    val showOnGlobe: ((Int) -> Unit)? = null,
    val flyTo: ((Body) -> Unit)? = null,
)

/** Details for any target in a modal bottom sheet with nested telemetry tiles. */
@Composable
fun TargetSheet(
    target: Target,
    resolver: TargetResolver,
    observer: Observer,
    time: Long,
    actions: TargetActions,
    onDismiss: () -> Unit,
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        shape = RoundedCornerShape(topStart = TileTokens.SheetRadius, topEnd = TileTokens.SheetRadius),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = TileTokens.SheetPadding)
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TargetHeader(target, resolver, time, observer)
            TargetBody(target, resolver, observer, time)
            ActionRow(target, actions, onDismiss)
        }
    }
}

@Composable
private fun TargetHeader(target: Target, resolver: TargetResolver, time: Long, observer: Observer) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
        if (target is Target.Planet && target.body == Body.MOON) {
            val p = remember(time / 60_000) { Ephemeris.position(Body.MOON, time, observer) }
            MoonPhaseBadge(p.illumination.toFloat(), waxing = p.phase < 0.5, contentDescription = null, size = 64.dp)
        } else {
            Box(Modifier.size(56.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                Symbol(target.icon(), contentDescription = null, size = 28.dp, tint = MaterialTheme.colorScheme.onPrimaryContainer, fill = 1f)
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(resolver.title(target), style = MaterialTheme.typography.headlineMediumEmphasized, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(resolver.subtitle(target), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** "Visible now, 34° high in the SE" or "Below the horizon · rises 21:14". */
@Composable
private fun VisibilityLine(alt: Double, az: Double, rise: Long?, set: Long?, time: Long) {
    val context = LocalContext.current
    val text = if (alt > 0) {
        val point = dev.vis.cosmos.astro.Coordinates.compassPoint(az)
        if (set != null && set > time) stringResource(R.string.target_up_now_sets, alt.roundToInt(), point, Fmt.clock(context, set))
        else stringResource(R.string.target_up_now, alt.roundToInt(), point)
    } else {
        if (rise != null && rise > time) stringResource(R.string.target_below_horizon_rises, Fmt.clock(context, rise), Fmt.relative(rise, time))
        else stringResource(R.string.target_below_horizon)
    }
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun TargetBody(target: Target, resolver: TargetResolver, observer: Observer, time: Long) {
    val context = LocalContext.current
    val minuteKey = time / 60_000
    when (target) {
        is Target.Planet -> {
            val b = target.body
            val pos = remember(b, minuteKey) { Ephemeris.position(b, time, observer) }
            val rs = remember(b, minuteKey / 30, observer) { RiseSet.forBody(b, time - 6 * 3600_000L, observer, 30 * 3600_000L) }
            VisibilityLine(pos.horizontal.altitude, pos.horizontal.azimuth, rs.rise?.takeIf { it > time } ?: RiseSet.forBody(b, time, observer).rise, rs.set?.takeIf { it > time }, time)
            Text(b.blurb, style = MaterialTheme.typography.bodyMedium)
            TileCard {
                TileRow {
                    TelemetryTile(stringResource(R.string.target_altitude), Fmt.degrees(pos.horizontal.altitude), Modifier.weight(1f), icon = Symbols.Height, size = TelemetrySize.MEDIUM, tone = TileTone.PRIMARY)
                    TelemetryTile(stringResource(R.string.target_direction), Fmt.azimuth(pos.horizontal.azimuth), Modifier.weight(1f), icon = Symbols.Explore, size = TelemetrySize.SMALL)
                }
                TileRow {
                    val km = pos.distanceAu * Ephemeris.AU_KM
                    TelemetryTile(stringResource(R.string.target_from_you), Fmt.distanceKm(km), Modifier.weight(1.3f), icon = Symbols.Straighten, size = TelemetrySize.SMALL, supporting = stringResource(R.string.target_light_takes, Fmt.lightTime(km)))
                    TelemetryTile(stringResource(R.string.target_magnitude), Fmt.signed(pos.magnitude), Modifier.weight(1f), icon = Symbols.Flare, size = TelemetrySize.SMALL, tone = TileTone.TERTIARY,
                        supporting = if (pos.magnitude < 0) stringResource(R.string.target_brighter_than_stars) else null)
                }
                if (b != Body.SUN) {
                    TileRow {
                        TelemetryTile(stringResource(R.string.target_lit), stringResource(R.string.target_percent, (pos.illumination * 100).roundToInt()), Modifier.weight(1f), icon = Symbols.Contrast, size = TelemetrySize.SMALL)
                        TelemetryTile(stringResource(R.string.target_apparent_size), if (pos.angularDiameter > 0.1) Fmt.degrees(pos.angularDiameter) else "${Fmt.decimal(pos.angularDiameter * 3600, 1)}″", Modifier.weight(1f), icon = Symbols.ZoomIn, size = TelemetrySize.SMALL)
                    }
                }
            }
            if (b == Body.MOON) {
                TileCard(title = Ephemeris.moonPhaseName(pos.phase), icon = Symbols.Brightness2) {
                    val nextFull = remember(minuteKey / 60) { Ephemeris.nextMoonPhase(time, 0.5) }
                    val nextNew = remember(minuteKey / 60) { Ephemeris.nextMoonPhase(time, 0.0) }
                    TileRow {
                        TelemetryTile(stringResource(R.string.target_full_moon), Fmt.date(nextFull), Modifier.weight(1f), size = TelemetrySize.SMALL, supporting = Fmt.relative(nextFull, time))
                        TelemetryTile(stringResource(R.string.target_new_moon), Fmt.date(nextNew), Modifier.weight(1f), size = TelemetrySize.SMALL, supporting = Fmt.relative(nextNew, time))
                    }
                }
            }
            TileCard(title = stringResource(R.string.target_facts), icon = Symbols.MenuBook) {
                TileRow {
                    TelemetryTile(stringResource(R.string.target_diameter), stringResource(R.string.fmt_km, Fmt.integer((b.radiusKm * 2).roundToInt())), Modifier.weight(1f), size = TelemetrySize.SMALL)
                    TelemetryTile(stringResource(R.string.target_gravity), "${Fmt.decimal(b.gravity, 1)} m/s²", Modifier.weight(1f), size = TelemetrySize.SMALL)
                }
                TileRow {
                    TelemetryTile(stringResource(R.string.target_day), Fmt.hours(b.rotationHours), Modifier.weight(1f), size = TelemetrySize.SMALL, supporting = if (b.rotationHours < 0) stringResource(R.string.target_spins_backwards) else null)
                    if (b.orbitDays > 0) {
                        TelemetryTile(stringResource(if (b == Body.MOON) R.string.target_orbit else R.string.target_year), if (b.orbitDays > 700) stringResource(R.string.target_years_value, Fmt.decimal(b.orbitDays / 365.25, 1)) else stringResource(R.string.fmt_days, Fmt.decimal(b.orbitDays, 1)), Modifier.weight(1f), size = TelemetrySize.SMALL)
                    } else {
                        TelemetryTile(stringResource(R.string.target_mass), stringResource(R.string.target_earths_value, Fmt.integer(b.massEarths.roundToInt())), Modifier.weight(1f), size = TelemetrySize.SMALL)
                    }
                }
                TileRow {
                    TelemetryTile(stringResource(R.string.target_moons), Fmt.integer(b.moons), Modifier.weight(1f), size = TelemetrySize.SMALL)
                    TelemetryTile(stringResource(if (b == Body.SUN) R.string.target_surface else R.string.target_mean_temp), "${Fmt.integer(b.meanTempC)} °C", Modifier.weight(1f), size = TelemetrySize.SMALL)
                }
            }
        }
        is Target.Sat -> {
            val sat = resolver.satellite(target.id) ?: return
            val sun = remember(minuteKey) { Ephemeris.geocentricEquatorialDate(Body.SUN, time).normalized() }
            val look = SatelliteMath.look(sat.sgp4, time, observer, sun)
            var passes by remember(target.id) { mutableStateOf<List<SatellitePass>?>(null) }
            LaunchedEffect(target.id, observer, minuteKey / 10) {
                passes = withContext(Dispatchers.Default) { PassPredictor.passes(sat.sgp4, observer, time, hours = 48, minElevation = 10.0, limit = 6) }
            }
            if (look != null) {
                VisibilityLine(look.horizontal.altitude, look.horizontal.azimuth, null, null, time)
                TileCard {
                    TileRow {
                        TelemetryTile(stringResource(R.string.target_altitude), stringResource(R.string.fmt_km, Fmt.integer(look.altitudeKm.roundToInt())), Modifier.weight(1.2f), icon = Symbols.Height, size = TelemetrySize.MEDIUM, tone = TileTone.PRIMARY)
                        TelemetryTile(stringResource(R.string.target_speed), "${Fmt.decimal(look.speedKmS, 2)} km/s", Modifier.weight(1f), icon = Symbols.Speed, size = TelemetrySize.SMALL,
                            supporting = "${Fmt.integer((look.speedKmS * 3600).roundToInt())} km/h")
                    }
                    TileRow {
                        TelemetryTile(stringResource(R.string.target_over), stringResource(if (look.latitude >= 0) R.string.target_lat_north else R.string.target_lat_south, Fmt.decimal(abs(look.latitude), 1)) + " " + stringResource(if (look.longitude >= 0) R.string.target_lon_east else R.string.target_lon_west, Fmt.decimal(abs(look.longitude), 1)), Modifier.weight(1.3f), icon = Symbols.Public, size = TelemetrySize.SMALL)
                        TelemetryTile(stringResource(R.string.target_range), stringResource(R.string.fmt_km, Fmt.integer(look.rangeKm.roundToInt())), Modifier.weight(1f), icon = Symbols.Straighten, size = TelemetrySize.SMALL)
                    }
                    TileRow {
                        TelemetryTile(stringResource(R.string.target_in_sunlight), stringResource(if (look.sunlit) R.string.target_yes else R.string.target_no), Modifier.weight(1f), icon = Symbols.Sunny, size = TelemetrySize.SMALL, tone = if (look.sunlit) TileTone.TERTIARY else TileTone.NEUTRAL)
                        TelemetryTile(stringResource(R.string.target_elevation), Fmt.degrees(look.horizontal.altitude), Modifier.weight(1f), icon = Symbols.NorthEast, size = TelemetrySize.SMALL)
                    }
                }
            }
            TileCard(title = stringResource(R.string.target_orbit), icon = Symbols.Orbit) {
                TileRow {
                    TelemetryTile(stringResource(R.string.target_period), "${Fmt.decimal(sat.tle.periodMinutes, 1)} min", Modifier.weight(1f), size = TelemetrySize.SMALL, supporting = stringResource(R.string.target_orbits_a_day, Fmt.decimal(1440 / sat.tle.periodMinutes, 1)))
                    TelemetryTile(stringResource(R.string.target_inclination), Fmt.degrees(sat.tle.inclination / DEG), Modifier.weight(1f), size = TelemetrySize.SMALL)
                }
                TileRow {
                    TelemetryTile(stringResource(R.string.target_launch_id), sat.tle.intlDesignator.ifEmpty { "—" }, Modifier.weight(1f), size = TelemetrySize.SMALL)
                    TelemetryTile(stringResource(R.string.target_elements), Fmt.relative(sat.tle.epochMillis, System.currentTimeMillis()), Modifier.weight(1f), size = TelemetrySize.SMALL, supporting = "CelesTrak TLE")
                }
            }
            TileCard(title = stringResource(R.string.target_next_passes), icon = Symbols.Schedule) {
                val list = passes
                if (list == null) {
                    CosmicLoading(stringResource(R.string.target_predicting_passes))
                } else if (list.isEmpty()) {
                    Text(stringResource(R.string.target_no_passes), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(8.dp))
                } else {
                    list.forEach { p ->
                        PassRow(p, time)
                    }
                }
            }
        }
        is Target.Star, is Target.DeepSky, is Target.Constellation -> {
            val h = resolver.horizontal(target, time, observer)
            val j = resolver.j2000(target)!!
            val rs = remember(target, minuteKey / 30, observer) { RiseSet.search(time, threshold = RiseSet.STAR_ALTITUDE, altitudeAt = RiseSet.fixedAltitude(j, observer)) }
            if (h != null) VisibilityLine(h.altitude, h.azimuth, rs.rise, rs.set, time)
            if (rs.alwaysUp) Text(stringResource(R.string.target_always_up), style = MaterialTheme.typography.bodyMedium)
            if (rs.alwaysDown) Text(stringResource(R.string.target_always_down), style = MaterialTheme.typography.bodyMedium)
            TileCard {
                TileRow {
                    TelemetryTile(stringResource(R.string.target_altitude), h?.let { Fmt.degrees(it.altitude) } ?: "—", Modifier.weight(1f), icon = Symbols.Height, size = TelemetrySize.MEDIUM, tone = TileTone.PRIMARY)
                    TelemetryTile(stringResource(R.string.target_direction), h?.let { Fmt.azimuth(it.azimuth) } ?: "—", Modifier.weight(1f), icon = Symbols.Explore, size = TelemetrySize.SMALL)
                }
                when (target) {
                    is Target.Star -> TileRow {
                        val mag = resolver.catalog.starMags[target.index].toDouble()
                        TelemetryTile(stringResource(R.string.target_magnitude), Fmt.signed(mag, 2), Modifier.weight(1f), icon = Symbols.Flare, size = TelemetrySize.SMALL, tone = TileTone.TERTIARY)
                        TelemetryTile(stringResource(R.string.target_highest), rs.transit?.let { Fmt.clock(context, it) } ?: "—", Modifier.weight(1f), icon = Symbols.Schedule, size = TelemetrySize.SMALL,
                            supporting = stringResource(R.string.target_degrees_high, rs.transitAltitude.roundToInt()))
                    }
                    is Target.DeepSky -> {
                        val d = resolver.catalog.deepSky[target.index]
                        TileRow {
                            TelemetryTile(stringResource(R.string.target_magnitude), Fmt.signed(d.magnitude, 1), Modifier.weight(1f), icon = Symbols.Flare, size = TelemetrySize.SMALL, tone = TileTone.TERTIARY,
                                supporting = stringResource(if (d.magnitude < 6) R.string.target_naked_eye else if (d.magnitude < 9) R.string.target_binoculars else R.string.target_telescope))
                            TelemetryTile(stringResource(R.string.target_size), if (d.sizeArcmin >= 60) Fmt.degrees(d.sizeArcmin / 60) else "${Fmt.decimal(d.sizeArcmin, 1)}′", Modifier.weight(1f), icon = Symbols.ZoomOutMap, size = TelemetrySize.SMALL,
                                supporting = stringResource(R.string.target_full_moon_size))
                        }
                    }
                    else -> TileRow {
                        val c = resolver.catalog.constellations[(target as Target.Constellation).index]
                        TelemetryTile(stringResource(R.string.target_figure), pluralStringResource(R.plurals.target_lines, c.segments.size / 2, c.segments.size / 2), Modifier.weight(1f), size = TelemetrySize.SMALL)
                        TelemetryTile(stringResource(R.string.target_highest), rs.transit?.let { Fmt.clock(context, it) } ?: "—", Modifier.weight(1f), icon = Symbols.Schedule, size = TelemetrySize.SMALL)
                    }
                }
            }
        }
    }
}

@Composable
private fun PassRow(p: SatellitePass, now: Long) {
    val context = LocalContext.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(TileTokens.TileRadius))
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text("${Fmt.dayAndTime(context, p.rise)}", style = MaterialTheme.typography.titleSmallEmphasized)
            Text(
                "${dev.vis.cosmos.astro.Coordinates.compassPoint(p.riseAzimuth)} → ${dev.vis.cosmos.astro.Coordinates.compassPoint(p.setAzimuth)} · ${Fmt.duration(p.set - p.rise)} · ${Fmt.relative(p.rise, now)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("${p.maxElevation.roundToInt()}°", style = CosmosTheme.telemetry.small)
            Text(
                stringResource(if (p.visible) R.string.target_pass_visible else R.string.target_pass_not_lit),
                style = MaterialTheme.typography.labelSmall,
                color = if (p.visible) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Spacer(Modifier.height(4.dp))
}

@Composable
fun CosmicLoading(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
        dev.vis.cosmos.ui.components.CosmicLoadingIndicator(dev.vis.cosmos.ui.components.LoadingKind.ORBIT_SYNC, text, Modifier.size(40.dp))
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ActionRow(target: Target, actions: TargetActions, onDismiss: () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        actions.findInSky?.let { f ->
            if (!(target is Target.Planet && target.body == Body.EARTH)) {
                Button(onClick = { onDismiss(); f(target) }) {
                    Symbol(Symbols.ViewInAr, contentDescription = null, size = 20.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.target_find_in_sky))
                }
            }
        }
        if (target is Target.Sat) actions.showOnGlobe?.let { f ->
            FilledTonalButton(onClick = { onDismiss(); f(target.id) }) {
                Symbol(Symbols.Public, contentDescription = null, size = 20.dp)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.target_show_on_globe))
            }
        }
        if (target is Target.Planet) actions.flyTo?.let { f ->
            FilledTonalButton(onClick = { onDismiss(); f(target.body) }) {
                Symbol(Symbols.RocketLaunch, contentDescription = null, size = 20.dp)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.target_fly_there))
            }
        }
    }
}

@Suppress("unused")
private fun lightYears(parsec: Double) = parsec * 3.26156.pow(1.0)

@Suppress("unused")
private fun jdNow() = AstroTime.julianDay(System.currentTimeMillis())
