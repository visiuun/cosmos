package dev.vis.cosmos.ui.sky

import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.core.content.res.ResourcesCompat
import dev.vis.cosmos.R
import dev.vis.cosmos.astro.Body
import dev.vis.cosmos.astro.Coordinates
import dev.vis.cosmos.astro.Horizontal
import dev.vis.cosmos.astro.RAD
import dev.vis.cosmos.astro.Vec3
import dev.vis.cosmos.astro.angleBetween
import dev.vis.cosmos.data.catalog.SkyCatalog
import dev.vis.cosmos.data.satellites.SatCategory
import dev.vis.cosmos.data.satellites.Satellite
import dev.vis.cosmos.data.satellites.SatelliteSnapshot
import dev.vis.cosmos.data.satellites.SatelliteTracker
import dev.vis.cosmos.render.CameraFrame
import dev.vis.cosmos.render.SkyController
import dev.vis.cosmos.render.SkyScene
import dev.vis.cosmos.render.SkyViewMode
import dev.vis.cosmos.ui.target.Target
import dev.vis.cosmos.ui.target.TargetResolver
import dev.vis.cosmos.ui.theme.CosmosHaptics
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Same refraction as the shaders, so labels sit exactly on the objects. */
private fun refract(v: Vec3): Vec3 {
    val alt = asin(v.z.coerceIn(-1.0, 1.0)) * RAD
    if (alt < -2.0) return v
    val r = 1.02 / tan(Math.toRadians(alt + 10.3 / (alt + 5.11))) / 60.0
    val a2 = Math.toRadians(alt + r)
    val h = max(hypot(v.x, v.y), 1e-9)
    return Vec3(v.x / h * cos(a2), v.y / h * cos(a2), sin(a2))
}

/** Labels, selection ring, guidance arrow and gestures drawn over the GPU sky. */
@Composable
fun SkyOverlay(
    controller: SkyController,
    catalog: SkyCatalog,
    resolver: TargetResolver?,
    tracker: SatelliteTracker,
    satellites: List<Satellite>,
    target: Target?,
    haptics: CosmosHaptics,
    labelColor: Int,
    accentColor: Int,
    onTap: (Target?) -> Unit,
    modifier: Modifier = Modifier,
    /** Called when a drag takes the view over from the phone's sensors. */
    onManualControl: () -> Unit = {},
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    var tick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { while (true) withFrameNanos { tick = it } }
    val currentTarget by rememberUpdatedState(target)
    val currentSats by rememberUpdatedState(satellites)

    val typeface = remember {
        runCatching { ResourcesCompat.getFont(context, R.font.google_sans_flex) }.getOrNull() ?: Typeface.DEFAULT
    }
    val paints = remember(labelColor, accentColor, density) { LabelPaints(typeface, density, labelColor, accentColor) }
    // Only stars bright enough to ever get a label, brightest first.
    val namedStars = remember(catalog) {
        catalog.names.mapNotNull { (hip, n) ->
            val i = catalog.hipToIndex[hip] ?: return@mapNotNull null
            if (n.proper.isEmpty() || catalog.starMags[i] > 4.6f) null else i to n.proper
        }.sortedBy { catalog.starMags[it.first] }
    }
    val satIndex = remember(currentSats) { HashMap<Int, Int>().also { m -> currentSats.forEachIndexed { i, s -> m[s.id] = i } } }
    val guidance = remember { GuidanceState() }
    // N, NE, E, SE, S, SW, W, NW in the user's language.
    val cardinalNames = androidx.compose.ui.res.stringArrayResource(R.array.sky_cardinal_points)

    Canvas(
        modifier
            .pointerInput(controller) {
                detectTransformGestures { _, pan, zoom, _ ->
                    if (!controller.arCamera && zoom != 1f) controller.fov = (controller.fov / zoom).coerceIn(4.0, 120.0)
                    // A drag while following the phone hands control to the finger, from where the phone points.
                    if (controller.mode == SkyViewMode.SENSOR && !controller.arCamera && pan.getDistance() > 3f && zoom == 1f) {
                        controller.scene?.let { s ->
                            controller.touchAzimuth = (kotlin.math.atan2(s.viewDirection.x, s.viewDirection.y) * RAD + 360) % 360
                            controller.touchAltitude = asin(s.viewDirection.z.coerceIn(-1.0, 1.0)) * RAD
                        }
                        controller.mode = SkyViewMode.TOUCH
                        onManualControl()
                    }
                    if (controller.mode == SkyViewMode.TOUCH && !controller.arCamera) {
                        val degPerPx = controller.fov / size.height
                        controller.touchAzimuth = (controller.touchAzimuth - pan.x * degPerPx + 360) % 360
                        controller.touchAltitude = (controller.touchAltitude + pan.y * degPerPx).coerceIn(-89.0, 89.5)
                    }
                }
            }
            .pointerInput(catalog, resolver) {
                detectTapGestures { pos ->
                    val scene = controller.scene ?: return@detectTapGestures
                    onTap(pick(scene, controller, catalog, tracker, currentSats, pos.x, pos.y, 34f * density))
                }
            }
    ) {
        @Suppress("UNUSED_EXPRESSION") tick
        val scene = controller.scene ?: return@Canvas
        val frame = scene.frame
        val layers = controller.layers
        val ar = controller.arCamera
        val hideBelow = layers.horizon && !ar && !layers.seeBelow
        val p = FloatArray(3)
        val occupied = ArrayList<FloatArray>()
        fun free(x: Float, y: Float, w: Float, h: Float): Boolean {
            for (r in occupied) if (x < r[2] && x + w > r[0] && y < r[3] && y + h > r[1]) return false
            occupied += floatArrayOf(x, y, x + w, y + h)
            return true
        }

        drawIntoCanvas { c ->
            val canvas = c.nativeCanvas

            fun label(world: Vec3, text: String, paint: Paint, dx: Float = 9f * density, dy: Float = -6f * density, center: Boolean = false): Boolean {
                if (!frame.project(world.x.toFloat(), world.y.toFloat(), world.z.toFloat(), p)) return false
                if (p[0] < -50 || p[0] > frame.width + 50 || p[1] < -20 || p[1] > frame.height + 20) return false
                val w = paint.measureText(text)
                val x = if (center) p[0] - w / 2 else p[0] + dx
                val y = if (center) p[1] + paint.textSize / 3 else p[1] + dy
                if (!free(x, y - paint.textSize, w, paint.textSize * 1.2f)) return false
                canvas.drawText(text, x, y, paint)
                return true
            }

            // Cardinal points on the horizon.
            if (layers.horizon) {
                val names = cardinalNames
                for (i in 0 until 8) {
                    val dir = Coordinates.horizontalToEnu(Horizontal(0.0, i * 45.0))
                    label(dir, names[i], if (i % 2 == 0) paints.cardinal else paints.cardinalMinor, center = true)
                }
            }

            // Constellation names.
            if (layers.constellationNames) {
                for (con in catalog.constellations) {
                    val w = refract(scene.j2000ToWorld(con.center))
                    if (hideBelow && w.z < 0) continue
                    label(w, con.name.uppercase(), paints.constellation, center = true)
                }
            }

            // Sun, Moon and planets.
            if (layers.planets) {
                val selectedBody = (currentTarget as? Target.Planet)?.body
                for (pb in scene.bodies) {
                    if (hideBelow && pb.world.z < -0.01) continue
                    if (pb.position.body == selectedBody) continue // the selection ring carries its name
                    label(pb.world, pb.position.body.displayName, paints.planet, dx = 12f * density)
                }
            }

            // Star names, more as you zoom in.
            if (layers.starNames) {
                val fov = frame.fovY
                val magCut = when {
                    fov > 90 -> 1.3f
                    fov > 60 -> 1.9f
                    fov > 35 -> 2.6f
                    fov > 15 -> 3.5f
                    else -> 4.5f
                }.coerceAtMost(scene.magLimit)
                var n = 0
                for ((i, name) in namedStars) {
                    if (catalog.starMags[i] > magCut || n > 60) break
                    val w = refract(scene.j2000ToWorld(catalog.starDirection(i)))
                    if (hideBelow && w.z < 0) continue
                    if (label(w, name, paints.star)) n++
                }
            }

            // Deep-sky labels when zoomed in.
            if (layers.deepSky && frame.fovY < 60) {
                val cut = if (frame.fovY < 25) 9.5 else 6.5
                for (d in catalog.deepSky) {
                    if (d.magnitude > cut) continue
                    val w = refract(scene.j2000ToWorld(d.direction))
                    if (hideBelow && w.z < 0) continue
                    label(w, if (d.name.isNotEmpty() && frame.fovY < 30) "${d.id} ${d.name}" else d.id, paints.dso, dx = 10f * density, dy = 12f * density)
                }
            }

            // Satellite names: stations, bright satellites and the selected one.
            val snap = tracker.snapshot
            if (layers.satellites && layers.satelliteLabels && snap != null && snap.count == currentSats.size) {
                val dt = (scene.time - snap.time) / 1000.0
                for (i in 0 until snap.count) {
                    val s = currentSats[i]
                    val o = i * SatelliteSnapshot.STRIDE
                    val flags = snap.data[o + 7].toInt()
                    val isSel = s.id == controller.selectedSatelliteId
                    if (!isSel && (s.category != SatCategory.STATION || flags and SatelliteSnapshot.FLAG_SUNLIT == 0)) {
                        if (!(s.bright && flags and SatelliteSnapshot.FLAG_SUNLIT != 0 && frame.fovY < 70)) continue
                    }
                    if (flags and SatelliteSnapshot.FLAG_VALID == 0) continue
                    if ((layers.satelliteMask shr s.category.ordinal) and 1 == 0 && !isSel) continue
                    val w = satWorld(scene, snap.data, o, dt) ?: continue
                    if (hideBelow && w.z < 0) continue
                    label(w, s.displayName, if (isSel) paints.selected else paints.satellite)
                }
            }

            // Selected target: ring when on screen, arrow at the edge when not.
            val t = currentTarget
            val tw = t?.let { targetWorld(it, scene, catalog, resolver, tracker, satIndex) }
            if (tw != null) {
                drawGuidance(canvas, scene, tw, resolver?.title(t) ?: "", paints, density, guidance, haptics)
            } else {
                guidance.reset()
            }
        }
    }
}

/** Haptic state for steering toward a target. */
private class GuidanceState {
    var locked = false
    var lastPulse = 0L
    fun reset() {
        locked = false
    }
}

private class LabelPaints(private val typeface: Typeface, private val density: Float, labelColor: Int, accent: Int) {
    private fun paint(sizeSp: Float, color: Int, weight: Int, alpha: Int = 255, spacing: Float = 0f): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            this.typeface = typeface
            textSize = sizeSp * density
            this.color = color
            this.alpha = alpha
            letterSpacing = spacing
            fontVariationSettings = "'wght' $weight, 'ROND' 100, 'wdth' 105"
            setShadowLayer(3f * density, 0f, 0f, 0xCC000000.toInt())
        }

    val star = paint(12f, labelColor, 450, 225)
    val planet = paint(14f, 0xFFFFE6A8.toInt(), 650)
    val constellation = paint(11f, 0xFF9FC3FF.toInt(), 500, 170, 0.18f)
    val dso = paint(11f, 0xFFE3B5FF.toInt(), 500, 220)
    val satellite = paint(11f, 0xFFFFD54F.toInt(), 550, 235)
    val selected = paint(13f, accent, 700)
    val cardinal = paint(16f, 0xFFFF8A65.toInt(), 750)
    val cardinalMinor = paint(12f, 0xFFFFAB91.toInt(), 550, 200)
    val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * density
        color = accent
        setShadowLayer(4f * density, 0f, 0f, 0x99000000.toInt())
    }
    val arrow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = accent
        setShadowLayer(4f * density, 0f, 0f, 0x99000000.toInt())
    }
    val guide = paint(13f, 0xFFFFFFFF.toInt(), 650)
}

private fun satWorld(scene: SkyScene, data: FloatArray, o: Int, dt: Double): Vec3? {
    val x = data[o] + data[o + 3] * dt
    val y = data[o + 1] + data[o + 4] * dt
    val z = data[o + 2] + data[o + 5] * dt
    val m = scene.temeToEnu
    val e = m[0] * x + m[1] * y + m[2] * z - scene.observerEnu[0]
    val n = m[3] * x + m[4] * y + m[5] * z - scene.observerEnu[1]
    val u = m[6] * x + m[7] * y + m[8] * z - scene.observerEnu[2]
    val l = sqrt(e * e + n * n + u * u)
    if (l < 1e-6) return null
    return refract(Vec3(e / l, n / l, u / l))
}

/** ENU direction of a target in the current frame. */
private fun targetWorld(
    t: Target, scene: SkyScene, catalog: SkyCatalog, resolver: TargetResolver?, tracker: SatelliteTracker, satIndex: Map<Int, Int>,
): Vec3? = when (t) {
    is Target.Planet -> scene.body(t.body)?.world
    is Target.Star -> refract(scene.j2000ToWorld(catalog.starDirection(t.index)))
    is Target.DeepSky -> refract(scene.j2000ToWorld(catalog.deepSky[t.index].direction))
    is Target.Constellation -> refract(scene.j2000ToWorld(catalog.constellations[t.index].center))
    is Target.Sat -> {
        val snap = tracker.snapshot
        val i = satIndex[t.id]
        if (snap != null && i != null && i < snap.count) satWorld(scene, snap.data, i * SatelliteSnapshot.STRIDE, (scene.time - snap.time) / 1000.0)
        else resolver?.enu(t, scene.time, scene.observer)
    }
}

private fun drawGuidance(
    canvas: android.graphics.Canvas, scene: SkyScene, w: Vec3, name: String, paints: LabelPaints, density: Float,
    state: GuidanceState, haptics: CosmosHaptics,
) {
    val frame = scene.frame
    val p = FloatArray(3)
    val angle = angleBetween(scene.viewDirection, w) * RAD
    val now = android.os.SystemClock.uptimeMillis()
    val onScreen = frame.project(w.x.toFloat(), w.y.toFloat(), w.z.toFloat(), p) &&
        p[0] in 0f..frame.width.toFloat() && p[1] in 0f..frame.height.toFloat()

    // Haptics: pulses that quicken as you close in, a lock click when centred.
    if (angle < 2.5) {
        if (!state.locked) {
            haptics.lock()
            state.locked = true
        }
    } else {
        if (angle > 5) state.locked = false
        if (angle < 25) {
            val gap = (120 + angle * 40).toLong()
            if (now - state.lastPulse > gap) {
                haptics.approach((1 - angle / 25).toFloat())
                state.lastPulse = now
            }
        }
    }

    if (onScreen) {
        val pulse = (sin(now / 260.0) * 0.5 + 0.5).toFloat()
        val r = if (state.locked) 26f * density else (30f + 8f * pulse) * density
        canvas.drawCircle(p[0], p[1], r, paints.ring)
        val tick = 7f * density
        for (k in 0 until 4) {
            val a = k * PI / 2 + PI / 4
            val cx = p[0] + (r + 2 * density) * cos(a).toFloat()
            val cy = p[1] + (r + 2 * density) * sin(a).toFloat()
            canvas.drawLine(cx, cy, cx + tick * cos(a).toFloat(), cy + tick * sin(a).toFloat(), paints.ring)
        }
        canvas.drawText(name, p[0] + r + 10 * density, p[1] - r * 0.6f, paints.selected)
        return
    }

    // Off screen: an arrow on the edge pointing the way, with the angle to turn.
    val v = frame.view
    val cx = v[0] * w.x + v[4] * w.y + v[8] * w.z
    val cy = v[1] * w.x + v[5] * w.y + v[9] * w.z
    val dir = atan2(cy, cx)
    val mx = frame.width / 2f
    val my = frame.height / 2f
    val inset = 56f * density
    val ex = cos(dir).toFloat()
    val ey = -sin(dir).toFloat()
    val sx = if (abs(ex) > 1e-4) (mx - inset) / abs(ex) else Float.MAX_VALUE
    val sy = if (abs(ey) > 1e-4) (my - inset * 1.8f) / abs(ey) else Float.MAX_VALUE
    val s = min(sx, sy)
    val ax = mx + ex * s
    val ay = my + ey * s
    val size = 18f * density
    val path = Path().apply {
        moveTo(ax + ex * size, ay + ey * size)
        lineTo(ax - ey * size * 0.6f - ex * size * 0.4f, ay + ex * size * 0.6f - ey * size * 0.4f)
        lineTo(ax + ey * size * 0.6f - ex * size * 0.4f, ay - ex * size * 0.6f - ey * size * 0.4f)
        close()
    }
    canvas.drawPath(path, paints.arrow)
    val text = "$name · ${angle.roundToInt()}°"
    val tw = paints.guide.measureText(text)
    // Put the text on the inner side of the arrow, clear of it.
    val tx = (ax - ex * (26f * density + tw / 2) - tw / 2).coerceIn(8f * density, frame.width - tw - 8f * density)
    val ty = (ay - ey * 34f * density + paints.guide.textSize / 3).coerceIn(paints.guide.textSize * 2, frame.height - 8f * density)
    canvas.drawText(text, tx, ty, paints.guide)
}

/** The nearest selectable object to a tap, or null for empty sky. */
private fun pick(
    scene: SkyScene, controller: SkyController, catalog: SkyCatalog, tracker: SatelliteTracker,
    satellites: List<Satellite>, x: Float, y: Float, radius: Float,
): Target? {
    val frame: CameraFrame = scene.frame
    val layers = controller.layers
    val hideBelow = layers.horizon && !controller.arCamera && !layers.seeBelow
    val p = FloatArray(3)
    var best: Target? = null
    var bestD = radius
    fun consider(w: Vec3, t: Target, bonus: Float = 0f) {
        if (hideBelow && w.z < -0.01) return
        if (!frame.project(w.x.toFloat(), w.y.toFloat(), w.z.toFloat(), p)) return
        val d = hypot(p[0] - x, p[1] - y) - bonus
        if (d < bestD) {
            bestD = d
            best = t
        }
    }
    if (layers.planets) for (pb in scene.bodies) consider(pb.world, Target.Planet(pb.position.body), 14f)
    for (i in 0 until catalog.starCount) {
        val mag = catalog.starMags[i]
        if (mag > scene.magLimit) break
        consider(refract(scene.j2000ToWorld(catalog.starDirection(i))), Target.Star(i), (4f - mag).coerceAtLeast(0f) * 2f)
    }
    if (layers.deepSky) catalog.deepSky.forEachIndexed { i, d -> if (d.magnitude < 9.5) consider(refract(scene.j2000ToWorld(d.direction)), Target.DeepSky(i)) }
    val snap = tracker.snapshot
    if (layers.satellites && snap != null && snap.count == satellites.size) {
        val dt = (scene.time - snap.time) / 1000.0
        for (i in 0 until snap.count) {
            val o = i * SatelliteSnapshot.STRIDE
            val flags = snap.data[o + 7].toInt()
            if (flags and SatelliteSnapshot.FLAG_VALID == 0) continue
            val s = satellites[i]
            if ((layers.satelliteMask shr s.category.ordinal) and 1 == 0) continue
            if (layers.brightSatellitesOnly && !s.bright && s.category != SatCategory.STATION) continue
            val w = satWorld(scene, snap.data, o, dt) ?: continue
            consider(w, Target.Sat(s.id), if (s.category == SatCategory.STATION) 10f else 0f)
        }
    }
    if (best == null) {
        // Fall back to the constellation whose centre is nearest, within a generous radius.
        bestD = radius * 4
        catalog.constellations.forEachIndexed { i, c -> consider(refract(scene.j2000ToWorld(c.center)), Target.Constellation(i)) }
    }
    @Suppress("UNUSED_VARIABLE") val b = Body.SUN
    return best
}
