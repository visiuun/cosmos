package dev.vis.cosmos.ui.sky

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.vis.cosmos.R
import dev.vis.cosmos.astro.Coordinates
import dev.vis.cosmos.astro.RAD
import dev.vis.cosmos.data.satellites.SatCategory
import dev.vis.cosmos.data.sensors.CompassAccuracy
import dev.vis.cosmos.render.GlSurface
import dev.vis.cosmos.render.SkyLayers
import dev.vis.cosmos.render.SkyRenderer
import dev.vis.cosmos.render.SkyViewMode
import dev.vis.cosmos.ui.AppViewModel
import dev.vis.cosmos.ui.components.LocalBottomInset
import dev.vis.cosmos.ui.common.SearchOverlay
import dev.vis.cosmos.ui.common.TargetActions
import dev.vis.cosmos.ui.common.TargetSheet
import dev.vis.cosmos.ui.common.TimeBar
import dev.vis.cosmos.ui.common.rememberSimTime
import dev.vis.cosmos.ui.components.SettingsButton
import dev.vis.cosmos.ui.components.SwitchTile
import dev.vis.cosmos.ui.components.TileCard
import dev.vis.cosmos.ui.theme.CosmosTheme
import dev.vis.cosmos.ui.theme.StatefulSymbol
import dev.vis.cosmos.ui.theme.Symbol
import dev.vis.cosmos.ui.theme.Symbols
import dev.vis.cosmos.ui.theme.TileTokens
import kotlinx.coroutines.delay
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The sky view. Point the phone at the sky (sensor mode), drag it around (touch mode), or switch on the
 * camera for AR. Tap anything to identify it; search for anything to be guided to it.
 */
@Composable
fun SkyScreen(vm: AppViewModel, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current.density
    val catalog by vm.catalog.collectAsState()
    val resolver by vm.resolver.collectAsState()
    val target by vm.target.collectAsState()
    val satellites by vm.satellites.collectAsState()
    val appearance by vm.appearance.collectAsState()
    val location by vm.location.collectAsState()
    val orientation = vm.container.orientation
    val accuracy by orientation.accuracy.collectAsState()
    val haptics = CosmosTheme.haptics
    val sky = vm.sky

    var layers by remember { mutableStateOf(sky.layers) }
    var mode by rememberSaveable { mutableStateOf(if (orientation.available) SkyViewMode.SENSOR else SkyViewMode.TOUCH) }
    var ar by rememberSaveable { mutableStateOf(false) }
    var showLayers by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var showSheet by remember { mutableStateOf(false) }
    var showCalibration by remember { mutableStateOf(false) }
    var cameraDenied by remember { mutableStateOf(false) }
    var starSense by rememberSaveable { mutableStateOf(false) }

    sky.layers = layers
    sky.mode = mode
    sky.arCamera = ar
    sky.nightVision = appearance.nightVision

    // Sensors run only while this screen is visible.
    DisposableEffect(orientation) {
        orientation.start(location.observer)
        onDispose { orientation.stop() }
    }
    LaunchedEffect(Unit) {
        while (true) {
            sky.displayRotation = view.display?.rotation ?: 0
            delay(500)
        }
    }

    // In touch mode, a selected object glides to the centre of the view.
    LaunchedEffect(target, mode, resolver) {
        val t = target ?: return@LaunchedEffect
        val r = resolver ?: return@LaunchedEffect
        if (mode != SkyViewMode.TOUCH || ar) return@LaunchedEffect
        val h = r.horizontal(t, vm.clock.now(), location.observer) ?: return@LaunchedEffect
        val startAz = sky.touchAzimuth
        val startAlt = sky.touchAltitude
        var dAz = h.azimuth - startAz
        while (dAz > 180) dAz -= 360
        while (dAz < -180) dAz += 360
        val anim = androidx.compose.animation.core.Animatable(0f)
        anim.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.9f, stiffness = 60f)) {
            sky.touchAzimuth = (startAz + dAz * value + 360) % 360
            sky.touchAltitude = (startAlt + (h.altitude.coerceIn(-89.0, 89.0) - startAlt) * value)
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) ar = true else cameraDenied = true
    }
    val starSenseLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) starSense = true else cameraDenied = true
    }
    fun toggleAr() {
        if (ar) {
            ar = false
            return
        }
        if (context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) ar = true
        else cameraLauncher.launch(Manifest.permission.CAMERA)
    }

    Box(modifier.fillMaxSize()) {
        val cat = catalog
        if (cat == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                dev.vis.cosmos.ui.common.CosmicLoading(stringResource(R.string.sky_loading_catalog))
            }
            return@Box
        }
        if (ar) {
            CameraPreview(Modifier.fillMaxSize(), appearance.nightVision) { fov -> sky.cameraFov = fov }
        }
        // A new surface (and renderer) when switching AR, since translucency is fixed at creation.
        androidx.compose.runtime.key(ar) {
            val renderer = remember(cat) {
                SkyRenderer(context.applicationContext, sky, vm.clock, cat, orientation, vm.container.satellites, density)
            }
            GlSurface(renderer, Modifier.fillMaxSize(), translucent = ar)
        }
        SkyOverlay(
            controller = sky,
            catalog = cat,
            resolver = resolver,
            tracker = vm.container.satellites,
            satellites = satellites,
            target = target,
            haptics = haptics,
            labelColor = 0xFFE8ECF8.toInt(),
            accentColor = MaterialTheme.colorScheme.primary.toArgb(),
            onManualControl = { mode = SkyViewMode.TOUCH },
            onTap = { t ->
                if (t == null) {
                    vm.select(null)
                } else {
                    haptics.confirm()
                    vm.select(t)
                    showSheet = true
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        // ---- Top: search pill and heading readout.
        Column(
            Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                onClick = { showSearch = true },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f).height(52.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 18.dp)) {
                    Symbol(Symbols.Search, contentDescription = null)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        target?.let { resolver?.title(it) } ?: stringResource(R.string.sky_search_hint),
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (target != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (target != null) {
                        IconButton(onClick = { showSheet = true }) { Symbol(Symbols.Info, contentDescription = stringResource(R.string.sky_details)) }
                        IconButton(onClick = { vm.select(null) }) { Symbol(Symbols.Close, contentDescription = stringResource(R.string.sky_clear_selection)) }
                    }
                }
            }
            SettingsButton()
            }
            Spacer(Modifier.height(8.dp))
            HeadingChip(vm)
            AnimatedVisibility(
                visible = (mode == SkyViewMode.SENSOR || ar) && (accuracy == CompassAccuracy.LOW || accuracy == CompassAccuracy.UNRELIABLE),
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Surface(
                    onClick = { showCalibration = true },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                        Symbol(Symbols.CompassCalibration, contentDescription = null, size = 18.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.sky_compass_needs_calibrating), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        // ---- Bottom: time machine and the floating toolbar.
        Column(
            Modifier.align(Alignment.BottomCenter).padding(bottom = LocalBottomInset.current),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AnimatedVisibility(visible = mode == SkyViewMode.TOUCH && orientation.available && !ar, enter = fadeIn(), exit = fadeOut()) {
                Surface(
                    onClick = { haptics.toggle(true); mode = SkyViewMode.SENSOR },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    shadowElevation = 6.dp,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
                        Symbol(Symbols.ScreenRotation, contentDescription = null, size = 20.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.sky_follow_phone), style = MaterialTheme.typography.labelLargeEmphasized)
                    }
                }
            }
            TimeBar(vm.clock)
            val scheme = MaterialTheme.colorScheme
            val barContainer = if (appearance.nightVision) scheme.primary else scheme.primaryContainer
            val barContent = if (appearance.nightVision) scheme.onPrimary else scheme.onPrimaryContainer
            val toggleColors = IconButtonDefaults.filledIconToggleButtonColors(
                containerColor = Color.Transparent,
                contentColor = barContent,
                checkedContainerColor = barContent,
                checkedContentColor = barContainer,
            )
            HorizontalFloatingToolbar(
                expanded = true,
                colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(
                    toolbarContainerColor = barContainer,
                    toolbarContentColor = barContent,
                    fabContainerColor = scheme.tertiaryContainer,
                    fabContentColor = scheme.onTertiaryContainer,
                ),
            ) {
                FilledIconToggleButton(checked = ar, onCheckedChange = { haptics.toggle(it); toggleAr() }, colors = toggleColors, shapes = IconButtonDefaults.toggleableShapes()) {
                    StatefulSymbol(Symbols.PhotoCamera, active = ar, contentDescription = stringResource(R.string.sky_camera_ar))
                }
                FilledIconToggleButton(
                    checked = starSense,
                    onCheckedChange = {
                        haptics.tick()
                        if (context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) starSense = true
                        else starSenseLauncher.launch(Manifest.permission.CAMERA)
                    },
                    colors = toggleColors,
                    shapes = IconButtonDefaults.toggleableShapes(),
                ) { StatefulSymbol(Symbols.CenterFocusStrong, active = starSense, contentDescription = stringResource(R.string.sky_starsense_desc)) }
                FilledIconToggleButton(
                    checked = mode == SkyViewMode.SENSOR,
                    enabled = orientation.available && !ar,
                    onCheckedChange = { on ->
                        haptics.toggle(on)
                        if (!on) {
                            // Hand over to touch control from where the phone was pointing.
                            sky.scene?.let { s ->
                                sky.touchAzimuth = (atan2(s.viewDirection.x, s.viewDirection.y) * RAD + 360) % 360
                                sky.touchAltitude = asin(s.viewDirection.z.coerceIn(-1.0, 1.0)) * RAD
                            }
                        }
                        mode = if (on) SkyViewMode.SENSOR else SkyViewMode.TOUCH
                    },
                    colors = toggleColors,
                    shapes = IconButtonDefaults.toggleableShapes(),
                ) { StatefulSymbol(Symbols.ScreenRotation, active = mode == SkyViewMode.SENSOR, contentDescription = stringResource(R.string.sky_follow_phone_movement)) }
                FilledIconToggleButton(checked = showLayers, onCheckedChange = { haptics.tick(); showLayers = true }, colors = toggleColors, shapes = IconButtonDefaults.toggleableShapes()) {
                    StatefulSymbol(Symbols.Layers, active = showLayers, contentDescription = stringResource(R.string.sky_layers))
                }
                FilledIconToggleButton(
                    checked = appearance.nightVision,
                    onCheckedChange = { on -> haptics.toggle(on); vm.updateAppearance { it.copy(nightVision = on) } },
                    colors = toggleColors,
                    shapes = IconButtonDefaults.toggleableShapes(),
                ) { StatefulSymbol(Symbols.NightSightAuto, active = appearance.nightVision, contentDescription = stringResource(R.string.sky_night_vision)) }
            }
        }

        if (starSense && cat != null) {
            dev.vis.cosmos.ui.starsense.StarSenseScreen(vm, cat, resolver, onClose = { starSense = false })
        }
        if (showSearch) {
            SearchOverlay(resolver, onSelect = { t ->
                showSearch = false
                vm.select(t)
            }, onDismiss = { showSearch = false })
        }
    }

    if (showLayers) {
        LayersSheet(layers, onChange = { layers = it }, onDismiss = { showLayers = false })
    }
    val t = target
    val r = resolver
    if (showSheet && t != null && r != null) {
        val time = rememberSimTime(vm.clock)
        TargetSheet(
            target = t,
            resolver = r,
            observer = location.observer,
            time = time,
            actions = TargetActions(showOnGlobe = vm::showOnGlobe, flyTo = vm::flyTo),
            onDismiss = { showSheet = false },
        )
    }
    if (showCalibration) CalibrationDialog { showCalibration = false }
    if (cameraDenied) {
        AlertDialog(
            onDismissRequest = { cameraDenied = false },
            confirmButton = { TextButton(onClick = { cameraDenied = false }) { Text(stringResource(R.string.sky_ok)) } },
            icon = { Symbol(Symbols.NoPhotography, contentDescription = null) },
            title = { Text(stringResource(R.string.sky_camera_denied_title)) },
            text = { Text(stringResource(R.string.sky_camera_denied_text)) },
        )
    }
}

/** Where the phone points: compass direction and altitude. */
@Composable
private fun HeadingChip(vm: AppViewModel) {
    var text by remember { mutableStateOf("") }
    val res = LocalResources.current
    LaunchedEffect(Unit) {
        while (true) {
            withFrameNanos { }
            val s = vm.sky.scene
            if (s != null) {
                val f = s.viewDirection
                val az = (atan2(f.x, f.y) * RAD + 360) % 360
                val alt = asin(f.z.coerceIn(-1.0, 1.0)) * RAD
                text = res.getString(
                    R.string.sky_heading_readout,
                    Coordinates.compassPoint(az), az.roundToInt() % 360, if (alt >= 0) "↑" else "↓",
                    kotlin.math.abs(alt).roundToInt(), s.frame.fovY.roundToInt(),
                )
            }
            delay(120)
        }
    }
    Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.35f), contentColor = Color.White) {
        Text(text, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
    }
}

@Composable
private fun LayersSheet(layers: SkyLayers, onChange: (SkyLayers) -> Unit, onDismiss: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptics = CosmosTheme.haptics
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        shape = RoundedCornerShape(topStart = TileTokens.SheetRadius, topEnd = TileTokens.SheetRadius),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = TileTokens.SheetPadding).navigationBarsPadding().padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.sky_layers), style = MaterialTheme.typography.headlineSmallEmphasized, modifier = Modifier.padding(start = 8.dp))
            TileCard(title = stringResource(R.string.sky_group_stars), icon = Symbols.Star) {
                SwitchTile(stringResource(R.string.sky_constellation_lines), stringResource(R.string.sky_constellation_lines_desc), layers.constellationLines, { onChange(layers.copy(constellationLines = it)) }, icon = Symbols.Hub)
                SwitchTile(stringResource(R.string.sky_constellation_names), stringResource(R.string.sky_constellation_names_desc), layers.constellationNames, { onChange(layers.copy(constellationNames = it)) }, icon = Symbols.Label)
                SwitchTile(stringResource(R.string.sky_star_names), stringResource(R.string.sky_star_names_desc), layers.starNames, { onChange(layers.copy(starNames = it)) }, icon = Symbols.TextFields)
                Text(stringResource(R.string.sky_faintest_stars, dev.vis.cosmos.ui.format.Fmt.decimal(layers.magnitudeLimit.toDouble(), 1)), style = MaterialTheme.typography.labelLargeEmphasized, modifier = Modifier.padding(start = 8.dp, top = 8.dp))
                Slider(
                    value = layers.magnitudeLimit,
                    onValueChange = {
                        if (it.roundToInt() != layers.magnitudeLimit.roundToInt()) haptics.tick()
                        onChange(layers.copy(magnitudeLimit = it))
                    },
                    valueRange = 2f..6.6f,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
            TileCard(title = stringResource(R.string.sky_group_solar), icon = Symbols.Planet) {
                SwitchTile(stringResource(R.string.sky_planets), stringResource(R.string.sky_planets_desc), layers.planets, { onChange(layers.copy(planets = it)) }, icon = Symbols.Planet)
                SwitchTile(stringResource(R.string.sky_deep_sky), stringResource(R.string.sky_deep_sky_desc), layers.deepSky, { onChange(layers.copy(deepSky = it)) }, icon = Symbols.BlurOn)
                SwitchTile(stringResource(R.string.sky_milky_way), stringResource(R.string.sky_milky_way_desc), layers.milkyWay, { onChange(layers.copy(milkyWay = it)) }, icon = Symbols.AutoAwesome)
            }
            TileCard(title = stringResource(R.string.sky_group_satellites), icon = Symbols.SatelliteAlt) {
                SwitchTile(stringResource(R.string.sky_show_satellites), stringResource(R.string.sky_show_satellites_desc), layers.satellites, { onChange(layers.copy(satellites = it)) }, icon = Symbols.SatelliteAlt)
                SwitchTile(stringResource(R.string.sky_bright_only), stringResource(R.string.sky_bright_only_desc), layers.brightSatellitesOnly, { onChange(layers.copy(brightSatellitesOnly = it)) }, icon = Symbols.Flare)
                SwitchTile(stringResource(R.string.sky_satellite_names), stringResource(R.string.sky_satellite_names_desc), layers.satelliteLabels, { onChange(layers.copy(satelliteLabels = it)) }, icon = Symbols.Label)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(8.dp)) {
                    SatCategory.entries.forEach { c ->
                        val on = (layers.satelliteMask shr c.ordinal) and 1 == 1
                        FilterChip(
                            selected = on,
                            onClick = { haptics.toggle(!on); onChange(layers.copy(satelliteMask = layers.satelliteMask xor (1 shl c.ordinal))) },
                            label = { Text(c.label) },
                            leadingIcon = { Canvas(Modifier.size(10.dp)) { drawCircle(Color(c.color)) } },
                            colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
                                labelColor = MaterialTheme.colorScheme.onSurface,
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        )
                    }
                }
            }
            TileCard(title = stringResource(R.string.sky_group_guides), icon = Symbols.GridOn) {
                SwitchTile(stringResource(R.string.sky_horizon), stringResource(R.string.sky_horizon_desc), layers.horizon, { onChange(layers.copy(horizon = it)) }, icon = Symbols.Waves)
                if (layers.horizon) {
                    SwitchTile(stringResource(R.string.sky_see_below), stringResource(R.string.sky_see_below_desc), layers.seeBelow, { onChange(layers.copy(seeBelow = it)) }, icon = Symbols.Visibility)
                }
                SwitchTile(stringResource(R.string.sky_realistic), stringResource(R.string.sky_realistic_desc), layers.realisticSky, { onChange(layers.copy(realisticSky = it)) }, icon = Symbols.WbTwilight)
                SwitchTile(stringResource(R.string.sky_altaz_grid), stringResource(R.string.sky_altaz_grid_desc), layers.altAzGrid, { onChange(layers.copy(altAzGrid = it)) }, icon = Symbols.GridOn)
                SwitchTile(stringResource(R.string.sky_equatorial_grid), stringResource(R.string.sky_equatorial_grid_desc), layers.equatorialGrid, { onChange(layers.copy(equatorialGrid = it)) }, icon = Symbols.Public)
                SwitchTile(stringResource(R.string.sky_ecliptic), stringResource(R.string.sky_ecliptic_desc), layers.ecliptic, { onChange(layers.copy(ecliptic = it)) }, icon = Symbols.Orbit)
            }
        }
    }
}

/** Figure-8 animation that shows how to recalibrate the compass. */
@Composable
private fun CalibrationDialog(onDismiss: () -> Unit) {
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = System.nanoTime()
        while (true) withFrameNanos { phase = ((it - start) / 1e9f) % 4f / 4f }
    }
    val color = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.outlineVariant
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.sky_done)) } },
        icon = { Symbol(Symbols.CompassCalibration, contentDescription = null) },
        title = { Text(stringResource(R.string.sky_calibrate_title)) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Canvas(Modifier.size(width = 220.dp, height = 120.dp)) {
                    val cx = size.width / 2
                    val cy = size.height / 2
                    val a = size.width * 0.42f
                    fun lemniscate(t: Float): Offset {
                        val s = sin(t.toDouble()).toFloat()
                        val c = cos(t.toDouble()).toFloat()
                        val d = 1 + s * s
                        return Offset(cx + a * c / d, cy + a * s * c / d * 1.3f)
                    }
                    var prev = lemniscate(0f)
                    for (i in 1..120) {
                        val p = lemniscate(i / 120f * 2 * Math.PI.toFloat())
                        drawLine(track, prev, p, strokeWidth = 6f)
                        prev = p
                    }
                    drawCircle(color, radius = 16f, center = lemniscate(phase * 2 * Math.PI.toFloat()))
                }
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.sky_calibrate_text), style = MaterialTheme.typography.bodyMedium)
            }
        },
    )
}
