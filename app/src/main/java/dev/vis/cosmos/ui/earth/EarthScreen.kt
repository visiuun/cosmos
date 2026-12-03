package dev.vis.cosmos.ui.earth

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import dev.vis.cosmos.R
import dev.vis.cosmos.astro.Mat3
import dev.vis.cosmos.astro.Vec3
import dev.vis.cosmos.astro.Coordinates
import dev.vis.cosmos.data.satellites.SatCategory
import dev.vis.cosmos.data.satellites.Satellite
import dev.vis.cosmos.data.satellites.SatelliteSnapshot
import dev.vis.cosmos.render.GlSurface
import dev.vis.cosmos.render.GlobeController
import dev.vis.cosmos.render.GlobeRenderer
import dev.vis.cosmos.render.GlobeScene
import dev.vis.cosmos.ui.AppViewModel
import dev.vis.cosmos.ui.components.LocalBottomInset
import dev.vis.cosmos.ui.common.SearchOverlay
import dev.vis.cosmos.ui.common.TargetActions
import dev.vis.cosmos.ui.common.TargetSheet
import dev.vis.cosmos.ui.common.TimeBar
import dev.vis.cosmos.ui.common.rememberSimTime
import dev.vis.cosmos.ui.format.Fmt
import dev.vis.cosmos.ui.target.Target
import dev.vis.cosmos.ui.theme.CosmosTheme
import dev.vis.cosmos.ui.theme.StatefulSymbol
import dev.vis.cosmos.ui.theme.Symbol
import dev.vis.cosmos.ui.theme.Symbols
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** The 3D Earth with every tracked satellite in orbit around it. */
@Composable
fun EarthScreen(vm: AppViewModel, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val catalog by vm.catalog.collectAsState()
    val resolver by vm.resolver.collectAsState()
    val satellites by vm.satellites.collectAsState()
    val target by vm.target.collectAsState()
    val location by vm.location.collectAsState()
    val appearance by vm.appearance.collectAsState()
    val globe = vm.globe
    val haptics = CosmosTheme.haptics
    var mask by remember { mutableIntStateOf(globe.categoryMask) }
    var follow by remember { mutableStateOf(globe.followSelected) }
    var showSearch by remember { mutableStateOf(false) }
    var showSheet by remember { mutableStateOf(false) }
    globe.categoryMask = mask
    globe.nightVision = appearance.nightVision
    val selected = (target as? Target.Sat)?.id ?: -1
    globe.selectedSatelliteId = selected
    if (selected < 0) globe.followSelected = false
    LaunchedEffect(Unit) {
        // Open over the user's own location the first time.
        if (globe.targetLat == 20.0 && globe.targetLon == 0.0) {
            globe.lookAt(location.observer.latitude, location.observer.longitude)
            globe.lon = globe.targetLon
            globe.lat = globe.targetLat
        }
    }

    Box(modifier.fillMaxSize()) {
        val cat = catalog ?: return@Box
        val renderer = remember(cat) { GlobeRenderer(context.applicationContext, globe, vm.clock, cat, vm.container.satellites, density) }
        GlSurface(renderer, Modifier.fillMaxSize())
        GlobeOverlay(globe, vm.container.satellites, satellites, selected) { id ->
            if (id == null) {
                if (target is Target.Sat) vm.select(null)
            } else {
                haptics.confirm()
                vm.select(Target.Sat(id))
            }
        }

        Column(
            Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(top = 8.dp)
                .fillMaxWidth(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp)) {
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
                        stringResource(R.string.earth_search),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        stringResource(R.string.earth_tracked, Fmt.integer(satellites.size)),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            dev.vis.cosmos.ui.components.SettingsButton()
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val all = SatCategory.entries.fold(0) { m, c -> m or (1 shl c.ordinal) }
                FilterChip(
                    selected = mask == all,
                    onClick = { haptics.tick(); mask = all },
                    label = { Text(stringResource(R.string.earth_all)) },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                        labelColor = MaterialTheme.colorScheme.onSurface,
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                )
                SatCategory.entries.filter { it != SatCategory.OTHER }.forEach { c ->
                    val only = mask == (1 shl c.ordinal)
                    val count = remember(satellites, c) { satellites.count { it.category == c } }
                    FilterChip(
                        selected = only,
                        onClick = { haptics.tick(); mask = if (only) all else (1 shl c.ordinal) },
                        label = { Text(stringResource(R.string.earth_category_count, c.label, Fmt.integer(count))) },
                        leadingIcon = { Canvas(Modifier.size(10.dp)) { drawCircle(Color(c.color)) } },
                        colors = FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                        labelColor = MaterialTheme.colorScheme.onSurface,
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    )
                }
            }
        }

        Column(
            Modifier.align(Alignment.BottomCenter).padding(bottom = LocalBottomInset.current).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val sat = satellites.firstOrNull { it.id == selected }
            if (sat != null) SelectedSatelliteCard(vm, sat, follow, onFollow = {
                follow = it
                globe.followSelected = it
                if (it) globe.targetDistance = 2.6
            }, onOpen = { showSheet = true })
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalIconButton(colors = androidx.compose.material3.IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ), onClick = {
                    haptics.tick()
                    follow = false
                    globe.followSelected = false
                    globe.lookAt(location.observer.latitude, location.observer.longitude, 3.0)
                    vm.container.location.requestFix()
                }) { Symbol(Symbols.MyLocation, contentDescription = stringResource(R.string.earth_center_on_me)) }
                TimeBar(vm.clock)
            }
        }

        if (showSearch) {
            SearchOverlay(resolver, onSelect = { t ->
                showSearch = false
                when (t) {
                    is Target.Sat -> {
                        vm.select(t)
                        follow = true
                        globe.followSelected = true
                        globe.targetDistance = 2.6
                    }
                    else -> {
                        vm.select(t)
                        showSheet = true
                    }
                }
            }, onDismiss = { showSearch = false })
        }
    }
    val t = target
    val r = resolver
    if (showSheet && t != null && r != null) {
        val time = rememberSimTime(vm.clock)
        TargetSheet(t, r, location.observer, time, TargetActions(findInSky = vm::findInSky, flyTo = vm::flyTo), onDismiss = { showSheet = false })
    }
}

@Composable
private fun SelectedSatelliteCard(vm: AppViewModel, sat: Satellite, follow: Boolean, onFollow: (Boolean) -> Unit, onOpen: () -> Unit) {
    val time = rememberSimTime(vm.clock)
    val buf = remember { DoubleArray(6) }
    var line by remember { mutableStateOf("") }
    val res = LocalResources.current
    if (sat.sgp4.propagateAt(time, buf)) {
        val r = Vec3(buf[0], buf[1], buf[2])
        val ecef = Mat3.rotZ(-dev.vis.cosmos.astro.AstroTime.gmst(time)) * r
        val (lat, lon, alt) = Coordinates.ecefToGeodetic(ecef)
        val v = sqrt(buf[3] * buf[3] + buf[4] * buf[4] + buf[5] * buf[5])
        val latText = res.getString(if (lat >= 0) R.string.earth_lat_n else R.string.earth_lat_s, Fmt.decimal(kotlin.math.abs(lat), 1))
        val lonText = res.getString(if (lon >= 0) R.string.earth_lon_e else R.string.earth_lon_w, Fmt.decimal(kotlin.math.abs(lon), 1))
        line = res.getString(R.string.earth_sat_line, Fmt.integer(alt.roundToInt()), Fmt.integer((v * 3600).roundToInt()), latText, lonText)
    }
    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 6.dp,
        modifier = Modifier.padding(horizontal = 16.dp).widthIn(max = 560.dp).fillMaxWidth(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 12.dp)) {
            Canvas(Modifier.size(12.dp)) { drawCircle(Color(sat.category.color)) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(sat.displayName, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(line, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            IconButton(onClick = { onFollow(!follow) }) {
                StatefulSymbol(Symbols.GpsFixed, active = follow, contentDescription = stringResource(if (follow) R.string.earth_stop_following else R.string.earth_follow))
            }
            IconButton(onClick = { vm.findInSky(Target.Sat(sat.id)) }) { Symbol(Symbols.ViewInAr, contentDescription = stringResource(R.string.earth_find_in_sky)) }
        }
    }
}

/** Gestures, the "You" marker and satellite labels over the globe. */
@Composable
private fun GlobeOverlay(globe: GlobeController, tracker: dev.vis.cosmos.data.satellites.SatelliteTracker, satellites: List<Satellite>, selected: Int, onTap: (Int?) -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    var tick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { while (true) withFrameNanos { tick = it } }
    val sats by rememberUpdatedState(satellites)
    val sel by rememberUpdatedState(selected)
    val typeface = remember { runCatching { ResourcesCompat.getFont(context, R.font.google_sans_flex) }.getOrNull() ?: Typeface.DEFAULT }
    val paint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            textSize = 12f * density
            color = 0xFFFFFFFF.toInt()
            fontVariationSettings = "'wght' 600, 'ROND' 100"
            setShadowLayer(3f * density, 0f, 0f, 0xCC000000.toInt())
        }
    }
    val youLabel = stringResource(R.string.earth_you)
    val you = remember(density) { Paint(paint).apply { color = 0xFF6FD3DC.toInt(); textSize = 13f * density } }
    Canvas(
        Modifier
            .fillMaxSize()
            .pointerInput(globe) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val degPerPx = 60.0 / size.height * (globe.distance - 1.0)
                    globe.orbit(-pan.x * degPerPx, pan.y * degPerPx)
                    if (zoom != 1f) globe.zoom(zoom.toDouble())
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { globe.zoom(1.6) }) { pos ->
                    val scene = globe.scene ?: return@detectTapGestures
                    onTap(pickSatellite(scene, tracker, sats, globe.categoryMask, pos.x, pos.y, 28f * density))
                }
            }
    ) {
        @Suppress("UNUSED_EXPRESSION") tick
        val scene = globe.scene ?: return@Canvas
        val p = FloatArray(3)
        drawIntoCanvas { c ->
            val canvas = c.nativeCanvas
            val obs = Coordinates.observerEcef(globe.observer) * (1 / 6378.137)
            if (!occluded(scene.camera, obs * 1.01) && scene.frame.project(obs.x.toFloat(), obs.y.toFloat(), obs.z.toFloat(), p)) {
                canvas.drawText(youLabel, p[0] + 12 * density, p[1] - 8 * density, you)
            }
            val snap = tracker.snapshot ?: return@drawIntoCanvas
            if (snap.count != sats.size) return@drawIntoCanvas
            val dt = (scene.time - snap.time) / 1000.0
            val rz = Mat3.rotZ(-scene.gmst)
            // The selection is labelled first; other labels that would overlap a drawn one are skipped.
            val placed = ArrayList<android.graphics.RectF>()
            for (pass in 0..1) for (i in 0 until snap.count) {
                val s = sats[i]
                if ((pass == 0) != (s.id == sel)) continue
                // Label the two crewed stations, Hubble and the selection; modules and visiting craft share the station's position.
                if (s.id != 25544 && s.id != 48274 && s.id != sel && s.id != 20580) continue
                if ((globe.categoryMask shr s.category.ordinal) and 1 == 0 && s.id != sel) continue
                val o = i * SatelliteSnapshot.STRIDE
                if (snap.data[o + 7].toInt() and SatelliteSnapshot.FLAG_VALID == 0) continue
                val w = rz * Vec3(snap.data[o] + snap.data[o + 3] * dt, snap.data[o + 1] + snap.data[o + 4] * dt, snap.data[o + 2] + snap.data[o + 5] * dt) * (1 / 6378.137)
                if (occluded(scene.camera, w)) continue
                if (!scene.frame.project(w.x.toFloat(), w.y.toFloat(), w.z.toFloat(), p)) continue
                val tw = paint.measureText(s.displayName)
                // Labels sit to the right of the dot, or to the left when they would run off the screen.
                val x = if (p[0] + 10 * density + tw > size.width - 8 * density) p[0] - 10 * density - tw else p[0] + 10 * density
                val y = p[1] - 6 * density
                val r = android.graphics.RectF(x, y + paint.ascent(), x + tw, y + paint.descent())
                if (placed.any { android.graphics.RectF.intersects(it, r) }) continue
                placed += r
                canvas.drawText(s.displayName, x, y, paint)
            }
        }
    }
}

private fun occluded(cam: Vec3, p: Vec3): Boolean {
    val d = p - cam
    val len = d.length
    val dir = d * (1 / len)
    val b = cam dot dir
    val c = (cam dot cam) - 1.0
    val disc = b * b - c
    if (disc < 0) return false
    val tHit = -b - sqrt(disc)
    return tHit > 0 && tHit < len - 1e-3
}

private fun pickSatellite(scene: GlobeScene, tracker: dev.vis.cosmos.data.satellites.SatelliteTracker, sats: List<Satellite>, mask: Int, x: Float, y: Float, radius: Float): Int? {
    val snap = tracker.snapshot ?: return null
    if (snap.count != sats.size) return null
    val dt = (scene.time - snap.time) / 1000.0
    val rz = Mat3.rotZ(-scene.gmst)
    val p = FloatArray(3)
    var best: Int? = null
    var bestD = radius
    for (i in 0 until snap.count) {
        val s = sats[i]
        if ((mask shr s.category.ordinal) and 1 == 0) continue
        val o = i * SatelliteSnapshot.STRIDE
        if (snap.data[o + 7].toInt() and SatelliteSnapshot.FLAG_VALID == 0) continue
        val w = rz * Vec3(snap.data[o] + snap.data[o + 3] * dt, snap.data[o + 1] + snap.data[o + 4] * dt, snap.data[o + 2] + snap.data[o + 5] * dt) * (1 / 6378.137)
        if (!scene.frame.project(w.x.toFloat(), w.y.toFloat(), w.z.toFloat(), p)) continue
        val d = hypot(p[0] - x, p[1] - y) - (if (s.category == SatCategory.STATION) 10f else 0f)
        if (d < bestD && !occluded(scene.camera, w)) {
            bestD = d
            best = s.id
        }
    }
    return best
}
