package dev.vis.cosmos.ui.planets

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import dev.vis.cosmos.R
import dev.vis.cosmos.astro.Body
import dev.vis.cosmos.astro.Ephemeris
import dev.vis.cosmos.render.GlSurface
import dev.vis.cosmos.render.SolarController
import dev.vis.cosmos.render.SolarRenderer
import dev.vis.cosmos.ui.AppViewModel
import dev.vis.cosmos.ui.components.LocalBottomInset
import dev.vis.cosmos.ui.common.TargetActions
import dev.vis.cosmos.ui.common.TargetSheet
import dev.vis.cosmos.ui.common.TimeBar
import dev.vis.cosmos.ui.common.rememberSimTime
import dev.vis.cosmos.ui.components.TargetPill
import dev.vis.cosmos.ui.format.Fmt
import dev.vis.cosmos.ui.target.Target
import dev.vis.cosmos.ui.target.accent
import dev.vis.cosmos.ui.theme.CosmosTheme
import dev.vis.cosmos.ui.theme.Symbol
import dev.vis.cosmos.ui.theme.Symbols
import dev.vis.cosmos.domain.model.CelestialAccent
import kotlin.math.hypot

private val TOUR = listOf(null, Body.SUN, Body.MERCURY, Body.VENUS, Body.EARTH, Body.MOON, Body.MARS, Body.JUPITER, Body.SATURN, Body.URANUS, Body.NEPTUNE, Body.PLUTO)

/** The Solar System explorer: fly between the Sun, planets and moons. */
@Composable
fun PlanetsScreen(vm: AppViewModel, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val catalog by vm.catalog.collectAsState()
    val resolver by vm.resolver.collectAsState()
    val location by vm.location.collectAsState()
    val appearance by vm.appearance.collectAsState()
    val solar = vm.solar
    val haptics = CosmosTheme.haptics
    var focus by remember { mutableStateOf(if (solar.overview) null else solar.focus) }
    var showSheet by remember { mutableStateOf(false) }
    solar.nightVision = appearance.nightVision

    fun go(b: Body?) {
        haptics.tick()
        focus = b
        solar.focusOn(b)
        vm.setAccent(b?.accent ?: CelestialAccent.SUN)
    }
    // Follow changes made elsewhere ("Fly there" from a sheet).
    LaunchedEffect(Unit) {
        while (true) {
            val f = if (solar.overview) null else solar.focus
            if (f != focus) focus = f
            kotlinx.coroutines.delay(250)
        }
    }

    Box(modifier.fillMaxSize()) {
        val cat = catalog ?: return@Box
        val renderer = remember(cat) { SolarRenderer(context.applicationContext, solar, vm.clock, cat, density) }
        GlSurface(renderer, Modifier.fillMaxSize())
        SolarOverlay(solar, onTap = { b -> if (b != null) go(b) })

        val listState = rememberLazyListState()
        LaunchedEffect(focus) { listState.animateScrollToItem(TOUR.indexOf(focus).coerceAtLeast(0)) }
        Row(
            Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(top = 8.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
        LazyRow(
            state = listState,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(TOUR, key = { it?.name ?: "overview" }) { b ->
                TargetPill(
                    label = b?.displayName ?: stringResource(R.string.planets_overview),
                    accent = b?.accent ?: CelestialAccent.DEEP_SKY,
                    selected = focus == b,
                    onClick = { go(b) },
                )
            }
        }
        dev.vis.cosmos.ui.components.SettingsButton()
        }

        Column(
            Modifier.align(Alignment.BottomCenter).padding(bottom = LocalBottomInset.current).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val f = focus
            if (f != null) FocusCard(vm, f, onDetails = { vm.select(Target.Planet(f)); showSheet = true })
            TimeBar(vm.clock)
        }
    }
    val f = focus
    val r = resolver
    if (showSheet && f != null && r != null) {
        val time = rememberSimTime(vm.clock)
        TargetSheet(Target.Planet(f), r, location.observer, time, TargetActions(findInSky = vm::findInSky), onDismiss = { showSheet = false })
    }
}

@Composable
private fun FocusCard(vm: AppViewModel, body: Body, onDetails: () -> Unit) {
    val time = rememberSimTime(vm.clock)
    val location by vm.location.collectAsState()
    val pos = remember(body, time / 5000) { if (body == Body.EARTH) null else Ephemeris.position(body, time, location.observer) }
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 6.dp,
        modifier = Modifier.padding(horizontal = 16.dp).widthIn(max = 560.dp).fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(body.displayName, style = MaterialTheme.typography.headlineSmallEmphasized)
                    Text(
                        if (pos != null) stringResource(R.string.planets_from_earth, Fmt.distanceKm(pos.distanceAu * Ephemeris.AU_KM)) else stringResource(R.string.planets_you_are_here),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                FilledTonalButton(onClick = onDetails) {
                    Symbol(Symbols.Info, contentDescription = null, size = 18.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.planets_details))
                }
            }
            Text(body.blurb, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp), maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SolarOverlay(solar: SolarController, onTap: (Body?) -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    var tick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { while (true) withFrameNanos { tick = it } }
    val typeface = remember { runCatching { ResourcesCompat.getFont(context, R.font.google_sans_flex) }.getOrNull() ?: Typeface.DEFAULT }
    val paint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            textSize = 12.5f * density
            color = 0xFFE8ECF8.toInt()
            fontVariationSettings = "'wght' 600, 'ROND' 100, 'wdth' 105"
            textAlign = Paint.Align.CENTER
            setShadowLayer(3f * density, 0f, 0f, 0xCC000000.toInt())
        }
    }
    val small = remember(density) { Paint(paint).apply { textSize = 10.5f * density; alpha = 200 } }
    Canvas(
        Modifier
            .fillMaxSize()
            .pointerInput(solar) {
                detectTransformGestures { _, pan, zoom, _ ->
                    solar.orbit(-pan.x * 0.25, pan.y * 0.25)
                    if (zoom != 1f) solar.zoomBy(zoom.toDouble())
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { pos ->
                    val scene = solar.scene ?: return@detectTapGestures
                    val p = FloatArray(3)
                    var best: Body? = null
                    var bestD = 40f * density
                    for (pl in scene.planets) {
                        val b = pl.body ?: continue
                        if (!scene.frame.project(pl.position.x.toFloat(), pl.position.y.toFloat(), pl.position.z.toFloat(), p)) continue
                        val d = hypot(p[0] - pos.x, p[1] - pos.y)
                        if (d < bestD) {
                            bestD = d
                            best = b
                        }
                    }
                    onTap(best)
                }
            }
    ) {
        @Suppress("UNUSED_EXPRESSION") tick
        val scene = solar.scene ?: return@Canvas
        val p = FloatArray(3)
        val q = FloatArray(3)
        drawIntoCanvas { c ->
            val canvas = c.nativeCanvas
            val placedRects = ArrayList<FloatArray>()
            for (pl in scene.planets) {
                val pos = pl.position
                if (!scene.frame.project(pos.x.toFloat(), pos.y.toFloat(), pos.z.toFloat(), p)) continue
                // Screen radius of the body, to put the label just below it.
                val up = pos + dev.vis.cosmos.astro.Vec3(0.0, 0.0, pl.radius)
                val rPx = if (scene.frame.project(up.x.toFloat(), up.y.toFloat(), up.z.toFloat(), q)) kotlin.math.abs(q[1] - p[1]) else 0f
                // The focused body is named in the card; its own label would sit behind it.
                if (!solar.overview && pl.body == solar.focus) continue
                val moon = pl.body == null || pl.body == Body.MOON
                if (moon && rPx < 1.2f * density) continue
                val text = pl.label
                val pt = if (moon) small else paint
                val y = p[1] + rPx + pt.textSize + 4 * density
                val w = pt.measureText(text)
                val rect = floatArrayOf(p[0] - w / 2, y - pt.textSize, p[0] + w / 2, y + 2)
                if (placedRects.any { it[0] < rect[2] && rect[0] < it[2] && it[1] < rect[3] && rect[1] < it[3] }) continue
                placedRects += rect
                canvas.drawText(text, p[0], y, pt)
            }
        }
    }
}
