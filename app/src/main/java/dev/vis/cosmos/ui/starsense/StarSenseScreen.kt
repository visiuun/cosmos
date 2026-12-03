package dev.vis.cosmos.ui.starsense

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.hardware.camera2.CameraCharacteristics
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.core.content.res.ResourcesCompat
import dev.vis.cosmos.R
import dev.vis.cosmos.astro.AstroTime
import dev.vis.cosmos.astro.CameraModel
import dev.vis.cosmos.astro.CatalogStar
import dev.vis.cosmos.astro.Coordinates
import dev.vis.cosmos.astro.DetectedStar
import dev.vis.cosmos.astro.Mat3
import dev.vis.cosmos.astro.Observer
import dev.vis.cosmos.astro.PlateSolver
import dev.vis.cosmos.astro.RAD
import dev.vis.cosmos.astro.Vec3
import dev.vis.cosmos.data.catalog.SkyCatalog
import dev.vis.cosmos.data.sensors.OrientationProvider
import dev.vis.cosmos.ui.AppViewModel
import dev.vis.cosmos.ui.common.SearchOverlay
import dev.vis.cosmos.ui.format.Fmt
import dev.vis.cosmos.ui.target.Target
import dev.vis.cosmos.ui.target.TargetResolver
import dev.vis.cosmos.ui.theme.CosmosTheme
import dev.vis.cosmos.ui.theme.Symbol
import dev.vis.cosmos.ui.theme.Symbols
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.math.tan

/** What the solver last saw, shared from the analysis thread to the UI. */
private class SenseState {
    @Volatile var camera: CameraModel? = null
    @Volatile var detected: List<DetectedStar> = emptyList()
    /** World→camera rotation from the last good solve, or null. */
    @Volatile var solved: Mat3? = null
    @Volatile var solvedAt = 0L
    @Volatile var matched = 0
    @Volatile var rms = 0.0
    @Volatile var tooBright = false
    /** Correction from the sensors' guess to the solved rotation, reused between solves. */
    @Volatile var correction: Mat3 = Mat3.IDENTITY
    @Volatile var hasCorrection = false
}

/**
 * StarSense: point a phone (on its own or clamped to a telescope) at the sky, and Cosmos recognises the
 * star pattern in the camera image to know exactly where it is pointing, then guides you to any target
 * with a bullseye. Works where compasses fail, and does not drift.
 */
@OptIn(ExperimentalCamera2Interop::class)
@Composable
fun StarSenseScreen(vm: AppViewModel, catalog: SkyCatalog, resolver: TargetResolver?, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current.density
    val orientation = vm.container.orientation
    val location by vm.location.collectAsStateWithLifecycle()
    val target by vm.target.collectAsStateWithLifecycle()
    val haptics = CosmosTheme.haptics
    val sense = remember { SenseState() }
    val prefs = remember { context.getSharedPreferences("cosmos_starsense", Context.MODE_PRIVATE) }
    // Where the telescope points, as a fraction of the view from its centre (set by "Align").
    var axisX by remember { mutableStateOf(prefs.getFloat("axis_x", 0f)) }
    var axisY by remember { mutableStateOf(prefs.getFloat("axis_y", 0f)) }
    var aligning by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var tick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { while (true) withFrameNanos { tick = it } }

    DisposableEffect(orientation) {
        orientation.start(location.observer)
        onDispose { orientation.stop() }
    }

    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    val observerState = androidx.compose.runtime.rememberUpdatedState(location.observer)
    DisposableEffect(lifecycleOwner) {
        val executor = Executors.newSingleThreadExecutor()
        val future = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        future.addListener({
            runCatching {
                val p = future.get()
                provider = p
                val selector = ResolutionSelector.Builder()
                    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                    .build()
                val preview = Preview.Builder().setResolutionSelector(selector).build()
                preview.surfaceProvider = previewView.surfaceProvider
                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(
                        ResolutionSelector.Builder()
                            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                            .setResolutionStrategy(ResolutionStrategy(Size(1280, 960), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER))
                            .build()
                    )
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                p.unbindAll()
                val camera = p.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                val info = Camera2CameraInfo.from(camera.cameraInfo)
                val focalMm = info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull()?.toDouble() ?: 4.5
                val sensorW = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)?.width?.toDouble() ?: 6.4
                var lastRun = 0L
                analysis.setAnalyzer(executor) { image ->
                    try {
                        val now = System.currentTimeMillis()
                        if (now - lastRun < 400) return@setAnalyzer
                        lastRun = now
                        val plane = image.planes[0]
                        val buf = plane.buffer
                        val bytes = ByteArray(buf.remaining()).also { buf.get(it) }
                        val w = image.width
                        val h = image.height
                        val raw = PlateSolver.detect(bytes, w, h, plane.rowStride)
                        sense.tooBright = raw.isEmpty() && averageOf(bytes, w, h, plane.rowStride) > 110
                        // Rotate detections into display orientation (portrait for a back camera at 90°).
                        val rot = image.imageInfo.rotationDegrees
                        val (dw, dh) = if (rot == 90 || rot == 270) h to w else w to h
                        val det = raw.map { s ->
                            when (rot) {
                                90 -> DetectedStar(h - 1 - s.y, s.x, s.flux)
                                180 -> DetectedStar(w - 1 - s.x, h - 1 - s.y, s.flux)
                                270 -> DetectedStar(s.y, w - 1 - s.x, s.flux)
                                else -> s
                            }
                        }
                        // The 4:3 frame spans the sensor width; the long image side maps to the sensor width.
                        val focalPx = max(dw, dh) / sensorW * focalMm
                        val cam = CameraModel(dw, dh, focalPx)
                        sense.camera = cam
                        sense.detected = det
                        val prior = sensorRotation(orientation) ?: return@setAnalyzer
                        val guess = if (sense.hasCorrection) sense.correction * prior else prior
                        val cands = candidates(catalog, guess, cam, observerState.value, now)
                        val sol = PlateSolver.solve(det, cands, guess, cam)
                        if (sol != null) {
                            sense.solved = sol.rotation
                            sense.solvedAt = now
                            sense.matched = sol.matches.size
                            sense.rms = sol.rmsPx
                            sense.correction = sol.rotation * prior.transposed()
                            sense.hasCorrection = true
                        }
                    } finally {
                        image.close()
                    }
                }
            }
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            provider?.unbindAll()
            executor.shutdown()
        }
    }

    val typeface = remember { runCatching { ResourcesCompat.getFont(context, R.font.google_sans_flex) }.getOrNull() ?: Typeface.DEFAULT }
    val accent = MaterialTheme.colorScheme.primary.toArgb()
    val paints = remember(density, accent) { SensePaints(typeface, density, accent) }
    val lockState = remember { booleanArrayOf(false) }

    Box(Modifier.fillMaxSize()) {
        AndroidView({ previewView }, Modifier.fillMaxSize())
        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(aligning) {
                    detectTapGestures { pos ->
                        if (aligning) {
                            axisX = (pos.x - size.width / 2f) / size.width
                            axisY = (pos.y - size.height / 2f) / size.height
                            prefs.edit { putFloat("axis_x", axisX); putFloat("axis_y", axisY) }
                            aligning = false
                            haptics.confirm()
                        }
                    }
                }
        ) {
            @Suppress("UNUSED_EXPRESSION") tick
            val cam = sense.camera ?: return@Canvas
            val now = System.currentTimeMillis()
            // Map image pixels to view pixels (PreviewView centre-crops the same 4:3 frame).
            val s = max(size.width / cam.width, size.height / cam.height)
            val ox = (size.width - cam.width * s) / 2
            val oy = (size.height - cam.height * s) / 2
            fun toView(x: Double, y: Double) = floatArrayOf((x * s + ox).toFloat(), (y * s + oy).toFloat())
            val fresh = now - sense.solvedAt < 3000
            val prior = sensorRotation(orientation)
            val rotation = when {
                fresh -> sense.solved
                prior != null && sense.hasCorrection -> sense.correction * prior
                else -> prior
            } ?: return@Canvas
            val obs = location.observer
            val toWorld = j2000ToWorld(obs, now)
            val bx = size.width / 2 + axisX * size.width
            val by = size.height / 2 + axisY * size.height

            drawIntoCanvas { c ->
                val canvas = c.nativeCanvas
                // Detected stars.
                for (d in sense.detected) {
                    val v = toView(d.x.toDouble(), d.y.toDouble())
                    canvas.drawCircle(v[0], v[1], 7 * density, paints.detected)
                }
                // Constellation figures and names from the solved pointing.
                for (con in catalog.constellations) {
                    var i = 0
                    while (i + 1 < con.segments.size) {
                        val a = cam.project(rotation * (toWorld * catalog.starDirection(con.segments[i])))
                        val b = cam.project(rotation * (toWorld * catalog.starDirection(con.segments[i + 1])))
                        if (a != null && b != null) {
                            val va = toView(a[0], a[1]); val vb = toView(b[0], b[1])
                            canvas.drawLine(va[0], va[1], vb[0], vb[1], paints.line)
                        }
                        i += 2
                    }
                }
                for ((hip, n) in catalog.names) {
                    if (n.proper.isEmpty()) continue
                    val idx = catalog.hipToIndex[hip] ?: continue
                    if (catalog.starMags[idx] > 3.2f) continue
                    val p = cam.project(rotation * (toWorld * catalog.starDirection(idx))) ?: continue
                    val v = toView(p[0], p[1])
                    if (v[0] < 0 || v[0] > size.width || v[1] < 0 || v[1] > size.height) continue
                    canvas.drawText(n.proper, v[0] + 10 * density, v[1] - 6 * density, paints.label)
                }

                // Bullseye at the telescope axis.
                canvas.drawCircle(bx, by, 26 * density, paints.bullseye)
                canvas.drawCircle(bx, by, 6 * density, paints.bullseye)
                canvas.drawLine(bx - 40 * density, by, bx - 30 * density, by, paints.bullseye)
                canvas.drawLine(bx + 30 * density, by, bx + 40 * density, by, paints.bullseye)
                canvas.drawLine(bx, by - 40 * density, bx, by - 30 * density, paints.bullseye)
                canvas.drawLine(bx, by + 30 * density, bx, by + 40 * density, paints.bullseye)

                // Guidance to the target.
                val t = target
                val tw = t?.let { resolver?.enu(it, now, obs) }
                if (tw != null) {
                    val cc = rotation * tw
                    val p = cam.project(cc)
                    // Angle between the telescope axis and the target.
                    val axisDir = cam.unproject(((bx - ox) / s).toDouble(), ((by - oy) / s).toDouble())
                    val ang = Math.toDegrees(kotlin.math.acos(((axisDir dot cc) / cc.length).coerceIn(-1.0, 1.0)))
                    val v = p?.let { toView(it[0], it[1]) }
                    if (v != null && v[0] in 0f..size.width && v[1] in 0f..size.height) {
                        canvas.drawCircle(v[0], v[1], 18 * density, paints.target)
                        canvas.drawLine(bx, by, v[0], v[1], paints.guide)
                    } else {
                        val dir = atan2(cc.y, cc.x)
                        val ex = kotlin.math.cos(dir).toFloat()
                        val ey = -kotlin.math.sin(dir).toFloat()
                        canvas.drawLine(bx + ex * 50 * density, by + ey * 50 * density, bx + ex * 120 * density, by + ey * 120 * density, paints.guideBold)
                    }
                    val inView = ang < 0.5
                    if (inView && !lockState[0]) { haptics.lock(); lockState[0] = true }
                    if (ang > 1.0) lockState[0] = false
                    val name = resolver?.title(t) ?: ""
                    val res = context.resources
                    val lines = if (inView) listOf(name, res.getString(R.string.starsense_in_view))
                    else listOf(
                        name,
                        res.getString(
                            R.string.starsense_to_go,
                            if (ang < 10) Fmt.decimal(ang, 1) else Fmt.integer(ang.roundToInt()),
                            moveHint(res, cc),
                        ),
                    )
                    // Centred under the bullseye, two lines, each shortened to fit the screen.
                    val maxW = size.width - 32 * density
                    lines.forEachIndexed { i, line ->
                        val fitted = android.text.TextUtils.ellipsize(line, android.text.TextPaint(paints.status), maxW, android.text.TextUtils.TruncateAt.END).toString()
                        val w = paints.status.measureText(fitted)
                        val x = ((size.width - w) / 2).coerceIn(16 * density, size.width - 16 * density - w)
                        canvas.drawText(fitted, x, by + 80 * density + i * paints.status.textSize * 1.3f, paints.status)
                    }
                }
            }
        }

        // Top: close, status, target search.
        Column(
            Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(onClick = onClose, shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurface) {
                    Box(Modifier.padding(12.dp)) { Symbol(Symbols.Close, contentDescription = stringResource(R.string.starsense_close)) }
                }
                Spacer(Modifier.width(8.dp))
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f)) {
                    val now = System.currentTimeMillis()
                    @Suppress("UNUSED_EXPRESSION") tick
                    val status = when {
                        sense.tooBright -> stringResource(R.string.starsense_too_bright)
                        now - sense.solvedAt < 3000 -> pluralStringResource(
                            R.plurals.starsense_locked, sense.matched, sense.matched,
                            Fmt.decimal(atan(sense.rms / (sense.camera?.focalPx ?: 1000.0)) * RAD, 2),
                        )
                        sense.hasCorrection -> stringResource(R.string.starsense_holding)
                        else -> pluralStringResource(R.plurals.starsense_looking, sense.detected.size, sense.detected.size)
                    }
                    Text(status, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp), maxLines = 1)
                }
            }
            if (aligning) {
                Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
                    Column(Modifier.padding(16.dp)) {
                        Text(stringResource(R.string.starsense_align_title), style = MaterialTheme.typography.titleMediumEmphasized)
                        Text(
                            stringResource(R.string.starsense_align_text),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        TextButton(onClick = { aligning = false }) { Text(stringResource(R.string.starsense_cancel)) }
                    }
                }
            }
        }

        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = dev.vis.cosmos.ui.components.LocalBottomInset.current + 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(onClick = { showSearch = true }, modifier = Modifier.weight(1f, fill = false)) {
                Symbol(Symbols.Search, contentDescription = null, size = 20.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (target != null) resolver?.title(target!!) ?: stringResource(R.string.starsense_target) else stringResource(R.string.starsense_choose_target),
                    maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
            FilledTonalButton(
                onClick = { aligning = true },
                colors = androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
            ) { Text(stringResource(R.string.starsense_align), maxLines = 1, softWrap = false) }
            if (axisX != 0f || axisY != 0f) {
                IconButton(onClick = { axisX = 0f; axisY = 0f; prefs.edit { putFloat("axis_x", 0f); putFloat("axis_y", 0f) } }) {
                    Symbol(Symbols.RestartAlt, contentDescription = stringResource(R.string.starsense_reset_alignment), tint = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
        if (showSearch) {
            SearchOverlay(resolver, onSelect = { t -> showSearch = false; vm.select(t) }, onDismiss = { showSearch = false })
        }
    }
}

private class SensePaints(typeface: Typeface, density: Float, accent: Int) {
    val detected = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f * density; color = 0x88FFFFFF.toInt() }
    val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 1.5f * density; color = 0x998FB4FF.toInt() }
    val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.typeface = typeface; textSize = 12 * density; color = 0xFFE8ECF8.toInt()
        setShadowLayer(3 * density, 0f, 0f, 0xCC000000.toInt())
    }
    val bullseye = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.5f * density; color = 0xFFFF5252.toInt() }
    val target = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f * density; color = accent }
    val guide = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 2f * density; color = accent
        pathEffect = android.graphics.DashPathEffect(floatArrayOf(10 * density, 8 * density), 0f)
    }
    val guideBold = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 6f * density; color = accent; strokeCap = Paint.Cap.ROUND }
    val status = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.typeface = typeface; textSize = 15 * density; color = 0xFFFFFFFF.toInt()
        fontVariationSettings = "'wght' 650"
        setShadowLayer(4 * density, 0f, 0f, 0xFF000000.toInt())
    }
}

private fun averageOf(bytes: ByteArray, w: Int, h: Int, stride: Int): Double {
    var s = 0L
    var n = 0
    var y = 0
    while (y < h) {
        var x = 0
        while (x < w) { s += bytes[y * stride + x].toInt() and 0xFF; n++; x += 16 }
        y += 16
    }
    return s.toDouble() / n
}

/** World (ENU) → camera rotation from the orientation sensors, for a portrait phone. */
private fun sensorRotation(orientation: OrientationProvider): Mat3? {
    val r = DoubleArray(9)
    if (!orientation.rotation(r)) return null
    val right = Vec3(r[0], r[3], r[6])
    val up = Vec3(r[1], r[4], r[7])
    val back = Vec3(r[2], r[5], r[8])
    return Mat3.rows(right, up, back)
}

private fun j2000ToWorld(o: Observer, t: Long): Mat3 =
    Coordinates.equatorialToEnu(AstroTime.lst(t, o.lonRad), o.latRad) * Coordinates.precession(AstroTime.centuriesTT(t))

/** Catalog stars that could be in the frame, brightest first. */
private fun candidates(catalog: SkyCatalog, rotation: Mat3, cam: CameraModel, o: Observer, t: Long): List<CatalogStar> {
    val toWorld = j2000ToWorld(o, t)
    val halfDiag = atan(hypot(cam.width / 2.0, cam.height / 2.0) / cam.focalPx) + Math.toRadians(8.0)
    val cosLimit = kotlin.math.cos(halfDiag)
    val out = ArrayList<CatalogStar>()
    for (i in 0 until catalog.starCount) {
        if (catalog.starMags[i] > 5.5f) break
        val w = toWorld * catalog.starDirection(i)
        val c = rotation * w
        if (-c.z < cosLimit) continue
        out += CatalogStar(w, catalog.starMags[i], i)
    }
    return out
}

/** "move up and left", from the target's direction in camera coordinates. */
private fun moveHint(res: android.content.res.Resources, c: Vec3): String {
    // Horizontal: 1 right, -1 left, 0 centred. Vertical: 1 up, -1 down, 0 centred.
    val h = when {
        c.x > abs(c.z) * 0.02 -> 1
        c.x < -abs(c.z) * 0.02 -> -1
        else -> 0
    }
    val v = when {
        c.y > abs(c.z) * 0.02 -> 1
        c.y < -abs(c.z) * 0.02 -> -1
        else -> 0
    }
    @Suppress("UNUSED_VARIABLE") val unused = sqrt(0.0) + tan(0.0)
    val id = when {
        v > 0 && h > 0 -> R.string.starsense_move_up_right
        v > 0 && h < 0 -> R.string.starsense_move_up_left
        v < 0 && h > 0 -> R.string.starsense_move_down_right
        v < 0 && h < 0 -> R.string.starsense_move_down_left
        v > 0 -> R.string.starsense_move_up
        v < 0 -> R.string.starsense_move_down
        h > 0 -> R.string.starsense_move_right
        h < 0 -> R.string.starsense_move_left
        else -> R.string.starsense_nearly_there
    }
    return res.getString(id)
}
