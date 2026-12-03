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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import dev.vis.cosmos.R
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

private data class NavItem(val dest: Destination, @androidx.annotation.StringRes val label: Int, val icon: dev.vis.cosmos.ui.theme.SymbolGlyph)

private val NAV = listOf(
    NavItem(Destination.SKY, R.string.nav_sky, Symbols.ViewInAr),
    NavItem(Destination.EARTH, R.string.nav_earth, Symbols.Public),
    NavItem(Destination.PLANETS, R.string.nav_planets, Symbols.Planet),
    NavItem(Destination.TONIGHT, R.string.nav_tonight, Symbols.MoonStars),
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
                        NAV.map { item -> PillNavItem(stringResource(item.label), item.icon, destination == item.dest) { vm.navigate(item.dest) } },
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
    TileCard(modifier, title = stringResource(R.string.loc_title), icon = Symbols.Dns) {
        TileRow {
            TelemetryTile(
                stringResource(R.string.loc_observing_from), loc.placeName ?: "${Fmt.decimal(loc.observer.latitude, 2)}°, ${Fmt.decimal(loc.observer.longitude, 2)}°",
                Modifier.weight(1f), icon = Symbols.LocationOn, size = TelemetrySize.SMALL,
                supporting = when (loc.source) {
                    LocationSource.DEVICE -> stringResource(R.string.loc_source_device)
                    LocationSource.SAVED -> stringResource(R.string.loc_source_saved)
                    LocationSource.DEFAULT -> stringResource(R.string.loc_source_default)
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
                        "network" -> stringResource(R.string.loc_provider_network)
                        "fused" -> stringResource(R.string.loc_provider_fused)
                        else -> loc.provider
                    },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
        if (vm.container.location.hasPermission()) {
            if (fixing) {
                CosmicLoading(stringResource(R.string.loc_getting_fix))
            } else {
                FilledTonalButton(onClick = { vm.container.location.requestFix() }, modifier = Modifier.padding(8.dp)) {
                    Text(stringResource(if (vm.container.location.gpsEnabled()) R.string.loc_locate_gps else R.string.loc_locate))
                }
            }
            if (vm.container.location.hasGps() && !vm.container.location.gpsEnabled()) {
                Text(stringResource(R.string.loc_gps_off), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 8.dp))
            }
        }
        if (!vm.container.location.hasPermission()) {
            Button(
                onClick = { permission.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)) },
                modifier = Modifier.padding(8.dp),
            ) { Text(stringResource(R.string.perm_use_location)) }
        }
        val newest = sats.maxOfOrNull { it.tle.epochMillis }
        val resources = LocalResources.current
        TileRow {
            TelemetryTile(stringResource(R.string.loc_satellites), Fmt.integer(sats.size), Modifier.weight(1f), icon = Symbols.SatelliteAlt, size = TelemetrySize.SMALL,
                supporting = newest?.let { stringResource(R.string.loc_elements_from, Fmt.relative(it, System.currentTimeMillis())) })
            TelemetryTile(stringResource(R.string.loc_catalog), stringResource(R.string.loc_catalog_stars, Fmt.integer(9982)), Modifier.weight(1f), icon = Symbols.Star, size = TelemetrySize.SMALL, supporting = stringResource(R.string.loc_catalog_contents))
        }
        if (refreshing) {
            CosmicLoading(stringResource(R.string.loc_downloading_orbits))
        } else {
            FilledTonalButton(
                onClick = {
                    refreshing = true
                    scope.launch {
                        val ok = vm.refreshSatellites()
                        message = resources.getString(if (ok) R.string.loc_orbits_updated else R.string.loc_orbits_failed)
                        refreshing = false
                    }
                },
                modifier = Modifier.padding(8.dp),
            ) { Text(stringResource(R.string.loc_update_orbits)) }
        }
        message?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 8.dp)) }
    }
}

@Composable
internal fun UpdatesCard(vm: AppViewModel, modifier: Modifier) {
    val context = LocalContext.current
    val state by vm.updates.state.collectAsStateWithLifecycle()
    var auto by remember { mutableStateOf(dev.vis.cosmos.data.update.Updater.autoCheck(context)) }
    TileCard(modifier, title = stringResource(R.string.update_title), icon = Symbols.Update) {
        SwitchTile(
            stringResource(R.string.update_auto), stringResource(R.string.update_auto_desc),
            auto, { auto = it; dev.vis.cosmos.data.update.Updater.setAutoCheck(context, it) }, icon = Symbols.Update,
        )
        Text(stringResource(R.string.update_version, dev.vis.cosmos.data.update.Updater.currentVersion), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
        if (state.checking) {
            CosmicLoading(stringResource(R.string.update_checking))
        } else {
            FilledTonalButton(onClick = { vm.updates.check(manual = true) }, modifier = Modifier.padding(8.dp)) { Text(stringResource(R.string.update_check_now)) }
        }
        state.message?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 8.dp)) }
        @Suppress("UNUSED_VARIABLE") val c = context
    }
}
