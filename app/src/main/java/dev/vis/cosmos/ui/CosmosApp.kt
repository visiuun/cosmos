package dev.vis.cosmos.ui

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import dev.vis.cosmos.ui.components.LocalBottomInset
import dev.vis.cosmos.ui.components.LocalOpenSettings
import dev.vis.cosmos.ui.components.PillNav
import dev.vis.cosmos.ui.components.PillNavHeight
import dev.vis.cosmos.ui.components.PillNavItem
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.vis.cosmos.data.location.LocationSource
import dev.vis.cosmos.ui.components.SwitchTile
import dev.vis.cosmos.ui.components.TileCard
import dev.vis.cosmos.ui.components.TileRow
import dev.vis.cosmos.ui.components.TelemetrySize
import dev.vis.cosmos.ui.components.TelemetryTile
import dev.vis.cosmos.ui.common.CosmicLoading
import dev.vis.cosmos.ui.earth.EarthScreen
import dev.vis.cosmos.ui.format.Fmt
import dev.vis.cosmos.ui.planets.PlanetsScreen
import dev.vis.cosmos.ui.sky.SkyScreen
import dev.vis.cosmos.ui.theme.CosmosTheme
import dev.vis.cosmos.ui.theme.StatefulSymbol
import dev.vis.cosmos.ui.theme.Symbols
import dev.vis.cosmos.ui.theme.nightVisionFilter
import dev.vis.cosmos.ui.tonight.TonightScreen
import kotlinx.coroutines.launch

private data class NavItem(val dest: Destination, val label: String, val icon: dev.vis.cosmos.ui.theme.SymbolGlyph)

private val NAV = listOf(
    NavItem(Destination.SKY, "Sky", Symbols.ViewInAr),
    NavItem(Destination.EARTH, "Earth", Symbols.Public),
    NavItem(Destination.PLANETS, "Planets", Symbols.Planet),
    NavItem(Destination.TONIGHT, "Tonight", Symbols.MoonStars),
)

/** Root of the UI: theme, adaptive navigation (bar on phones, rail on tablets) and the four destinations. */
@Composable
fun CosmosApp(vm: AppViewModel = viewModel(factory = AppViewModel.Factory)) {
    val settings by vm.appearance.collectAsStateWithLifecycle()
    val accent by vm.accent.collectAsStateWithLifecycle()
    val destination by vm.destination.collectAsStateWithLifecycle()
    var showSettings by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val location = vm.container.location

    // Ask for location once, on first launch; the app works without it (Greenwich).
    val prefs = remember { context.getSharedPreferences("cosmos", android.content.Context.MODE_PRIVATE) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { location.start() }
    LaunchedEffect(Unit) {
        if (!location.hasPermission() && !prefs.getBoolean("asked_location", false)) {
            prefs.edit().putBoolean("asked_location", true).apply()
            permission.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
        }
    }
    // Location updates only while the app is in the foreground.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> location.start()
                Lifecycle.Event.ON_STOP -> location.stop()
                else -> Unit
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }

    LaunchedEffect(Unit) { vm.updates.checkOnStart() }
    val update by vm.updates.state.collectAsStateWithLifecycle()

    CosmosTheme(settings = settings, accent = accent) {
        UpdateDialog(update, onUpdate = vm.updates::update, onLater = vm.updates::later)
        Box(Modifier.fillMaxSize().nightVisionFilter(settings.nightVision)) {
            if (showSettings) {
                BackHandler { showSettings = false }
                dev.vis.cosmos.ui.settings.SettingsScreen(vm, onBack = { showSettings = false })
            } else {
                // Content runs edge to edge under a floating pill, as in Expressive Weather.
                val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                val bottomInset = PillNavHeight + 24.dp + navBottom
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    val loc by vm.location.collectAsStateWithLifecycle()
                    CompositionLocalProvider(LocalBottomInset provides bottomInset, LocalOpenSettings provides { showSettings = true }, dev.vis.cosmos.ui.components.LocalObserver provides loc.observer) {
                        when (destination) {
                            Destination.SKY -> SkyScreen(vm)
                            Destination.EARTH -> EarthScreen(vm)
                            Destination.PLANETS -> PlanetsScreen(vm)
                            Destination.TONIGHT -> TonightScreen(vm, onOpenSettings = { showSettings = true })
                        }
                    }
                    PillNav(
                        NAV.map { item -> PillNavItem(item.label, item.icon, destination == item.dest) { vm.navigate(item.dest) } },
                        Modifier.align(Alignment.BottomCenter).padding(bottom = navBottom + 12.dp),
                    )
                }
            }
        }
    }
}

/** Location and data freshness, shown in Settings. */
@Composable
internal fun DataSection(vm: AppViewModel, modifier: Modifier) {
    val loc by vm.location.collectAsStateWithLifecycle()
    val sats by vm.satellites.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.container.location.start() }
    TileCard(modifier, title = "Location and data", icon = Symbols.Dns) {
        TileRow {
            TelemetryTile(
                "Observing from", loc.placeName ?: "${Fmt.decimal(loc.observer.latitude, 2)}°, ${Fmt.decimal(loc.observer.longitude, 2)}°",
                Modifier.weight(1f), icon = Symbols.LocationOn, size = TelemetrySize.SMALL,
                supporting = when (loc.source) {
                    LocationSource.DEVICE -> "From this device"
                    LocationSource.SAVED -> "Last known position"
                    LocationSource.DEFAULT -> "Default: allow location to use yours"
                },
            )
        }
        val fixing by vm.container.location.fixing.collectAsStateWithLifecycle()
        val acc = loc.accuracyM
        if (loc.source == LocationSource.DEVICE) {
            Text(
                listOfNotNull(
                    "${Fmt.decimal(loc.observer.latitude, 4)}°, ${Fmt.decimal(loc.observer.longitude, 4)}°",
                    acc?.let { "±${Fmt.integer(it.toInt())} m" },
                    when (loc.provider) {
                        "gps" -> "GPS"
                        "network" -> "network"
                        "fused" -> "fused"
                        else -> loc.provider
                    },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
        if (vm.container.location.hasPermission()) {
            if (fixing) {
                CosmicLoading("Getting a GPS fix")
            } else {
                FilledTonalButton(onClick = { vm.container.location.requestFix() }, modifier = Modifier.padding(8.dp)) {
                    Text(if (vm.container.location.gpsEnabled()) "Locate me with GPS" else "Locate me")
                }
            }
            if (vm.container.location.hasGps() && !vm.container.location.gpsEnabled()) {
                Text("Location is off in Android settings, so only a rough position is available.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 8.dp))
            }
        }
        if (!vm.container.location.hasPermission()) {
            Button(
                onClick = { permission.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)) },
                modifier = Modifier.padding(8.dp),
            ) { Text("Use my location") }
        }
        val newest = sats.maxOfOrNull { it.tle.epochMillis }
        TileRow {
            TelemetryTile("Satellites", Fmt.integer(sats.size), Modifier.weight(1f), icon = Symbols.SatelliteAlt, size = TelemetrySize.SMALL,
                supporting = newest?.let { "Elements from ${Fmt.relative(it, System.currentTimeMillis())}" })
            TelemetryTile("Catalog", "9,982 stars", Modifier.weight(1f), icon = Symbols.Star, size = TelemetrySize.SMALL, supporting = "88 constellations, 360 deep-sky objects")
        }
        if (refreshing) {
            CosmicLoading("Downloading orbits from CelesTrak")
        } else {
            FilledTonalButton(
                onClick = {
                    refreshing = true
                    scope.launch {
                        val ok = vm.refreshSatellites()
                        message = if (ok) "Orbits updated." else "Could not reach CelesTrak. Try again later; the saved orbits still work."
                        refreshing = false
                    }
                },
                modifier = Modifier.padding(8.dp),
            ) { Text("Update satellite orbits") }
        }
        message?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 8.dp)) }
    }
}

@Composable
internal fun UpdatesCard(vm: AppViewModel, modifier: Modifier) {
    val context = LocalContext.current
    val state by vm.updates.state.collectAsStateWithLifecycle()
    var auto by remember { mutableStateOf(dev.vis.cosmos.data.update.Updater.autoCheck(context)) }
    TileCard(modifier, title = "Updates", icon = Symbols.Update) {
        SwitchTile(
            "Check for updates", "Looks at this app's GitHub releases when it starts, at most every 6 hours",
            auto, { auto = it; dev.vis.cosmos.data.update.Updater.setAutoCheck(context, it) }, icon = Symbols.Update,
        )
        Text("Version ${dev.vis.cosmos.data.update.Updater.currentVersion}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
        if (state.checking) {
            CosmicLoading("Checking GitHub")
        } else {
            FilledTonalButton(onClick = { vm.updates.check(manual = true) }, modifier = Modifier.padding(8.dp)) { Text("Check now") }
        }
        state.message?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 8.dp)) }
        @Suppress("UNUSED_VARIABLE") val c = context
    }
}
