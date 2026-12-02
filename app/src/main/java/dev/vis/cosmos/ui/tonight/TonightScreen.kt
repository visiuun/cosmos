package dev.vis.cosmos.ui.tonight

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.vis.cosmos.astro.Body
import dev.vis.cosmos.astro.Coordinates
import dev.vis.cosmos.data.conditions.SkyConditions
import dev.vis.cosmos.data.location.LocationSource
import dev.vis.cosmos.ui.AppViewModel
import dev.vis.cosmos.ui.common.CosmicLoading
import dev.vis.cosmos.ui.common.TargetActions
import dev.vis.cosmos.ui.common.TargetSheet
import dev.vis.cosmos.ui.common.rememberSimTime
import dev.vis.cosmos.ui.components.MoonPhaseBadge
import dev.vis.cosmos.ui.components.TelemetrySize
import dev.vis.cosmos.ui.components.TelemetryTile
import dev.vis.cosmos.ui.components.TileCard
import dev.vis.cosmos.ui.components.TileRow
import dev.vis.cosmos.ui.components.TileTone
import dev.vis.cosmos.ui.format.Fmt
import dev.vis.cosmos.ui.target.Target
import dev.vis.cosmos.ui.theme.CosmosTheme
import dev.vis.cosmos.ui.theme.Symbol
import dev.vis.cosmos.ui.theme.SymbolGlyph
import dev.vis.cosmos.ui.theme.Symbols
import dev.vis.cosmos.ui.theme.TileTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Tonight's sky briefing: darkness, the Moon, visible planets, satellite passes and conditions. */
@Composable
fun TonightScreen(vm: AppViewModel, onOpenSettings: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val catalog by vm.catalog.collectAsState()
    val resolver by vm.resolver.collectAsState()
    val location by vm.location.collectAsState()
    val satellites by vm.satellites.collectAsState()
    val conditions by vm.conditions.collectAsState()
    val haptics = CosmosTheme.haptics
    var report by remember { mutableStateOf<TonightReport?>(null) }
    var passes by remember { mutableStateOf<List<PassTonight>?>(null) }
    var sheet by remember { mutableStateOf<Target?>(null) }
    val now = remember { System.currentTimeMillis() }

    LaunchedEffect(catalog, location.observer) {
        val cat = catalog ?: return@LaunchedEffect
        report = withContext(Dispatchers.Default) { Tonight.report(System.currentTimeMillis(), location.observer, cat) }
    }
    LaunchedEffect(satellites.size, location.observer) {
        if (satellites.isEmpty()) return@LaunchedEffect
        passes = null
        passes = withContext(Dispatchers.Default) { Tonight.passes(System.currentTimeMillis(), location.observer, satellites) }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.container.location.start()
    }

    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = modifier.nestedScroll(scroll.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("Tonight") },
                subtitle = { Text(listOfNotNull(location.placeName, Fmt.date(now)).joinToString(" · ")) },
                actions = {
                    IconButton(onClick = { haptics.tick(); vm.refreshConditions() }) { Symbol(Symbols.Refresh, contentDescription = "Refresh conditions") }
                    IconButton(onClick = onOpenSettings) { Symbol(Symbols.Settings, contentDescription = "Settings") }
                },
                scrollBehavior = scroll,
            )
        },
    ) { insets ->
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = insets.calculateTopPadding() + 8.dp, bottom = dev.vis.cosmos.ui.components.LocalBottomInset.current + 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize(),
        ) {
            val column = Modifier.fillMaxWidth().widthIn(max = 640.dp)
            if (location.source == LocationSource.DEFAULT) {
                item("location") {
                    TileCard(column, title = "Where are you?", icon = Symbols.LocationOn) {
                        Text(
                            "Showing the sky over Greenwich, London. Share your location to see your own sky. It stays on this phone; weather lookups use it rounded to about 1 km.",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(8.dp),
                        )
                        Button(
                            onClick = { permission.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)) },
                            modifier = Modifier.padding(8.dp),
                        ) { Text("Use my location") }
                    }
                }
            }
            val r = report
            item("conditions") { ConditionsCard(column, conditions, r?.sun, location.observer.latitude) }
            if (r == null) {
                item("loading") { CosmicLoading("Working out tonight's sky") }
                return@LazyColumn
            }
            item("sun") { SunCard(column, r.sun) }
            item("photo") { PhotoCard(column, r.photo) }
            item("exposure") { ExposureCard(column) }
            item("moon") { MoonCard(column, r.moon, onClick = { sheet = Target.Planet(Body.MOON) }) }
            item("planets") {
                TileCard(column, title = "Planets tonight", icon = Symbols.Planet) {
                    if (r.planets.isEmpty()) Text("No planets are well placed tonight.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(8.dp))
                    r.planets.forEach { p ->
                        ListTile(
                            icon = Symbols.Planet,
                            iconColor = p.body.color,
                            title = p.body.displayName,
                            supporting = "Best ${Fmt.clock(context, p.bestTime)} · ${p.bestAltitude.roundToInt()}° high in the ${Coordinates.compassPoint(p.bestAzimuth)}" +
                                if (!p.nakedEye) " · binoculars" else "",
                            trailing = "mag ${Fmt.signed(p.magnitude)}",
                            onClick = { sheet = Target.Planet(p.body) },
                        )
                    }
                }
            }
            item("passes") {
                TileCard(column, title = "Satellites to spot", icon = Symbols.SatelliteAlt) {
                    val list = passes
                    when {
                        list == null -> CosmicLoading("Predicting passes")
                        list.isEmpty() -> Text("No bright passes in the next 24 hours.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(8.dp))
                        else -> list.forEach { p ->
                            ListTile(
                                icon = Symbols.SatelliteAlt,
                                iconColor = p.satellite.category.color,
                                title = p.satellite.displayName,
                                supporting = "${Fmt.dayAndTime(context, p.pass.rise)} · ${Coordinates.compassPoint(p.pass.riseAzimuth)} → ${Coordinates.compassPoint(p.pass.setAzimuth)} · ${Fmt.duration(p.pass.set - p.pass.rise)}",
                                trailing = "${p.pass.maxElevation.roundToInt()}°",
                                onClick = { sheet = Target.Sat(p.satellite.id) },
                            )
                        }
                    }
                }
            }
            if (r.deepSky.isNotEmpty() && catalog != null) {
                item("dso") {
                    TileCard(column, title = "Deep-sky highlights", icon = Symbols.BlurOn) {
                        r.deepSky.forEach { d ->
                            val o = catalog!!.deepSky[d.index]
                            ListTile(
                                icon = Symbols.BlurOn,
                                iconColor = 0xFFE3B5FF.toInt(),
                                title = if (o.name.isNotEmpty()) "${o.name} (${o.id})" else o.id,
                                supporting = "${o.type} · best ${Fmt.clock(context, d.bestTime)}, ${d.bestAltitude.roundToInt()}° in the ${Coordinates.compassPoint(d.bestAzimuth)}",
                                trailing = "mag ${Fmt.decimal(o.magnitude, 1)}",
                                onClick = { sheet = Target.DeepSky(d.index) },
                            )
                        }
                    }
                }
            }
            item("credits") {
                Text(
                    "Weather by Open-Meteo (CC BY 4.0). Aurora index by NOAA SWPC. Orbits from CelesTrak. Place names © OpenStreetMap contributors.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = column.padding(horizontal = 8.dp),
                )
            }
        }
    }
    val t = sheet
    val res = resolver
    if (t != null && res != null) {
        val time = rememberSimTime(vm.clock)
        TargetSheet(
            t, res, location.observer, time,
            TargetActions(findInSky = vm::findInSky, showOnGlobe = vm::showOnGlobe, flyTo = vm::flyTo),
            onDismiss = { sheet = null },
        )
    }
}

@Composable
private fun ListTile(icon: SymbolGlyph, iconColor: Int, title: String, supporting: String, trailing: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(TileTokens.TileRadius))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Box(Modifier.size(36.dp).background(androidx.compose.ui.graphics.Color(iconColor).copy(alpha = 0.22f), CircleShape), contentAlignment = Alignment.Center) {
            Symbol(icon, contentDescription = null, size = 20.dp, tint = CosmosTheme.environment.tinted(androidx.compose.ui.graphics.Color(iconColor)), fill = 1f)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(supporting, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        }
        Spacer(Modifier.width(8.dp))
        Text(trailing, style = CosmosTheme.telemetry.small.copy(fontSize = MaterialTheme.typography.titleMedium.fontSize), color = MaterialTheme.colorScheme.primary)
    }
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun SunCard(modifier: Modifier, s: SunTimes) {
    val context = LocalContext.current
    fun t(v: Long?) = v?.let { Fmt.clock(context, it) } ?: "—"
    TileCard(modifier, title = "Darkness", icon = Symbols.WbTwilight) {
        TileRow {
            TelemetryTile("Sunset", t(s.sunset), Modifier.weight(1f), icon = Symbols.WbTwilight, size = TelemetrySize.SMALL, tone = TileTone.TERTIARY)
            TelemetryTile("Sunrise", t(s.sunrise), Modifier.weight(1f), icon = Symbols.Sunny, size = TelemetrySize.SMALL)
        }
        TileRow {
            val dark = if (s.astroDusk != null && s.astroDawn != null) "${t(s.astroDusk)}–${t(s.astroDawn)}" else "No full darkness"
            TelemetryTile("Truly dark", dark, Modifier.weight(1f), icon = Symbols.DarkMode, size = TelemetrySize.SMALL, tone = TileTone.PRIMARY,
                supporting = if (s.astroDusk != null && s.astroDawn != null) Fmt.duration(s.astroDawn - s.astroDusk) + " of astronomical night" else "The Sun stays within 18° of the horizon")
        }
        TileRow {
            TelemetryTile("Civil dusk", t(s.civilDusk), Modifier.weight(1f), size = TelemetrySize.SMALL)
            TelemetryTile("Nautical dusk", t(s.nauticalDusk), Modifier.weight(1f), size = TelemetrySize.SMALL)
        }
    }
}

@Composable
private fun MoonCard(modifier: Modifier, m: MoonTonight, onClick: () -> Unit) {
    val context = LocalContext.current
    TileCard(modifier.clickable(onClick = onClick), title = "Moon", icon = Symbols.Brightness2) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
            MoonPhaseBadge(m.illumination.toFloat(), m.phase < 0.5, contentDescription = "${m.phaseName}, ${(m.illumination * 100).roundToInt()} percent lit", size = 84.dp)
            Spacer(Modifier.width(16.dp))
            Column {
                Text(m.phaseName, style = MaterialTheme.typography.headlineSmallEmphasized)
                Text("${(m.illumination * 100).roundToInt()}% lit", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
        TileRow {
            TelemetryTile("Moonrise", m.rise?.let { Fmt.clock(context, it) } ?: "—", Modifier.weight(1f), size = TelemetrySize.SMALL)
            TelemetryTile("Moonset", m.set?.let { Fmt.clock(context, it) } ?: "—", Modifier.weight(1f), size = TelemetrySize.SMALL)
        }
        TileRow {
            // Whichever comes first sits first.
            for ((label, at) in listOf("Full moon" to m.nextFull, "New moon" to m.nextNew).sortedBy { it.second }) {
                TelemetryTile(label, Fmt.date(at), Modifier.weight(1f), size = TelemetrySize.SMALL, tone = TileTone.SECONDARY)
            }
        }
    }
}

@Composable
private fun ConditionsCard(modifier: Modifier, c: SkyConditions?, sun: SunTimes?, latitude: Double) {
    val context = LocalContext.current
    TileCard(modifier, title = "Observing conditions", icon = Symbols.PartlyCloudyNight) {
        if (c == null || c.hours.isEmpty()) {
            Text("Weather is fetched from Open-Meteo when you are online.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(8.dp))
            return@TileCard
        }
        val start = sun?.darkStart ?: System.currentTimeMillis()
        val end = sun?.darkEnd ?: (start + 10 * 3600_000L)
        val night = c.hours.filter { it.epochMillis in (start - 3600_000L)..end }.ifEmpty { c.hours.take(12) }
        val cloud = night.map { it.cloudCover }.average()
        val verdict = when {
            cloud < 15 -> "Clear: an excellent night"
            cloud < 35 -> "Mostly clear"
            cloud < 65 -> "Partly cloudy: gaps to look through"
            cloud < 85 -> "Mostly cloudy"
            else -> "Overcast"
        }
        Text(verdict, style = MaterialTheme.typography.titleLargeEmphasized, modifier = Modifier.padding(horizontal = 8.dp))
        // Hourly cloud cover through the night.
        val bar = MaterialTheme.colorScheme.primary
        val clear = MaterialTheme.colorScheme.surfaceContainerHighest
        Canvas(Modifier.fillMaxWidth().height(64.dp).padding(8.dp)) {
            val n = night.size.coerceAtLeast(1)
            val w = size.width / n
            night.forEachIndexed { i, h ->
                val f = h.cloudCover / 100f
                drawRoundRect(clear, Offset(i * w + 2, 0f), Size(w - 4, size.height), CornerRadius(6f, 6f))
                drawRoundRect(bar, Offset(i * w + 2, size.height * (1 - f)), Size(w - 4, size.height * f), CornerRadius(6f, 6f))
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(night.firstOrNull()?.let { Fmt.clock(context, it.epochMillis) } ?: "", style = MaterialTheme.typography.labelSmall)
            Text("Cloud cover by hour", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(night.lastOrNull()?.let { Fmt.clock(context, it.epochMillis) } ?: "", style = MaterialTheme.typography.labelSmall)
        }
        TileRow {
            TelemetryTile("Clouds", "${cloud.roundToInt()}%", Modifier.weight(1f), icon = Symbols.Cloud, size = TelemetrySize.SMALL, tone = TileTone.PRIMARY)
            val hum = night.map { it.humidity }.average()
            TelemetryTile("Humidity", "${hum.roundToInt()}%", Modifier.weight(1f), icon = Symbols.WaterDrop, size = TelemetrySize.SMALL,
                supporting = if (hum > 85) "Dew likely on optics" else null)
        }
        TileRow {
            val wind = night.map { it.windKmh }.average()
            TelemetryTile("Wind", "${wind.roundToInt()} km/h", Modifier.weight(1f), icon = Symbols.Air, size = TelemetrySize.SMALL)
            val temp = night.minOfOrNull { it.temperatureC } ?: 0.0
            TelemetryTile("Low", "${temp.roundToInt()}°C", Modifier.weight(1f), icon = Symbols.Thermostat, size = TelemetrySize.SMALL)
        }
        val kp = c.kp
        if (kp != null) {
            val absLat = kotlin.math.abs(latitude)
            // Rough equatorward edge of the auroral oval for a given Kp, in geographic latitude.
            val edge = 66.5 - 2.0 * kp
            val chance = when {
                absLat >= edge + 3 -> "Likely overhead if dark and clear"
                absLat >= edge -> "Possible low on the poleward horizon"
                else -> "Unlikely at your latitude"
            }
            TileRow {
                TelemetryTile("Aurora Kp", Fmt.decimal(kp, 1), Modifier.weight(1f), icon = Symbols.Bolt, size = TelemetrySize.SMALL, tone = if (kp >= 5) TileTone.TERTIARY else TileTone.NEUTRAL,
                    supporting = chance)
            }
        }
    }
}
