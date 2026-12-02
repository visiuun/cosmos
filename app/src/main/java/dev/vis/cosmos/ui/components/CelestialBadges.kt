package dev.vis.cosmos.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import dev.vis.cosmos.domain.model.CelestialAccent
import dev.vis.cosmos.ui.theme.CelestialShapes
import dev.vis.cosmos.ui.theme.CosmosShape
import dev.vis.cosmos.ui.theme.CosmosTheme
import dev.vis.cosmos.ui.theme.morphBackground
import dev.vis.cosmos.ui.theme.rememberMorph
import dev.vis.cosmos.ui.theme.tint
import kotlin.math.abs

/** A value that drifts 0 -> 360 forever while ambient motion is allowed, and holds at 0 when it is not. */
@Composable
private fun ambientRotation(periodMillis: Int): State<Float> {
    if (!CosmosTheme.motion.ambient) return remember { StillRotation }
    return rememberInfiniteTransition(label = "ambient").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(periodMillis, easing = LinearEasing), RepeatMode.Restart),
        label = "rotation",
    )
}

private object StillRotation : State<Float> {
    override val value: Float = 0f
}

/**
 * The Moon at its exact phase, on a badge whose shape follows the phase too: a plain circle at new moon
 * that swells into a twelve-lobed cookie as the disc fills, turning slowly.
 *
 * @param illumination lit fraction of the disc, 0 (new) to 1 (full).
 * @param waxing true between new and full. In the northern hemisphere a waxing moon is lit on the right.
 * @param brightLimbAngle rotation of the lit side in degrees, clockwise from "lit on the right". The sky
 *   view passes the real position angle of the bright limb for the observer; 0 is right for a specimen.
 * @param contentDescription e.g. "Waxing gibbous, 78 percent illuminated". Null if a label says it already.
 */
@Composable
fun MoonPhaseBadge(
    illumination: Float,
    waxing: Boolean,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    brightLimbAngle: Float = 0f,
) {
    val scheme = MaterialTheme.colorScheme
    val motion = CosmosTheme.motion
    val morph = rememberMorph(CosmosShape.CIRCLE, CosmosShape.COOKIE_12)
    val fraction by animateFloatAsState(illumination.coerceIn(0f, 1f), motion.morph(), label = "illumination")
    val rotation by ambientRotation(periodMillis = 48_000)
    // The Moon is a light on a dark sky in every theme: a bright lit limb on a dark disc. Using theme
    // roles directly would draw the lit side dark in the light theme, which reads as the opposite phase.
    val dark = CosmosTheme.environment.isDark
    val lit = if (dark) scheme.onSurface else scheme.inverseOnSurface
    val shadow = if (dark) scheme.surfaceContainerLowest else scheme.inverseSurface
    val path = remember { Path() }
    val semantics = if (contentDescription != null) {
        Modifier.semantics {
            this.contentDescription = contentDescription
            role = Role.Image
        }
    } else Modifier.clearAndSetSemantics { }

    Box(
        modifier
            .size(size)
            .then(semantics)
            .morphBackground(morph, scheme.primaryContainer, rotation = { rotation }) { fraction }
            .drawBehind {
                val k = fraction.coerceIn(0f, 1f)
                val radius = this.size.minDimension * 0.30f
                drawCircle(shadow, radius)
                rotate(brightLimbAngle) {
                    scale(scaleX = if (waxing) 1f else -1f, scaleY = 1f) {
                        drawLitDisc(path, center, radius, k, lit)
                    }
                }
            }
    )
}

/**
 * The lit part of a disc of [radius] at illuminated fraction [k], lit on the right.
 *
 * The outer edge is half of the limb. The inner edge, the terminator, is the edge of a circle seen at an
 * angle, which is half an ellipse with the same height as the disc and a half-width of r * |1 - 2k|:
 * it bulges toward the lit side for a crescent (k < 0.5) and away from it for a gibbous moon.
 */
private fun DrawScope.drawLitDisc(path: Path, center: Offset, radius: Float, k: Float, color: Color) {
    if (k <= 0.001f) return
    if (k >= 0.999f) {
        drawCircle(color, radius, center)
        return
    }
    val halfWidth = radius * abs(1f - 2f * k)
    path.rewind()
    // Limb: from the top, clockwise down the right side to the bottom.
    path.arcTo(Rect(center, radius), startAngleDegrees = -90f, sweepAngleDegrees = 180f, forceMoveTo = true)
    // Terminator: from the bottom back to the top, through the right (crescent) or the left (gibbous).
    path.arcTo(
        Rect(Offset(center.x - halfWidth, center.y - radius), Size(halfWidth * 2f, radius * 2f)),
        startAngleDegrees = 90f,
        sweepAngleDegrees = if (k < 0.5f) -180f else 180f,
        forceMoveTo = false,
    )
    path.close()
    drawPath(path, color)
}

/**
 * A pill for picking the active target. Its badge is a plain circle until selected, then morphs into the
 * body's own library shape and starts to turn, while the label switches to its emphasized style.
 */
@Composable
fun TargetPill(
    label: String,
    accent: CelestialAccent,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val motion = CosmosTheme.motion
    val environment = CosmosTheme.environment
    val haptics = CosmosTheme.haptics
    val morph = rememberMorph(CosmosShape.CIRCLE, CelestialShapes.of(accent))
    val progress by animateFloatAsState(if (selected) 1f else 0f, motion.morph(), label = "pillMorph")
    val rotation by ambientRotation(periodMillis = 24_000)
    val container by animateColorAsState(
        if (selected) scheme.primaryContainer else scheme.surfaceContainerHigh, motion.effect(), label = "pillContainer",
    )
    val content by animateColorAsState(
        if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant, motion.effect(), label = "pillContent",
    )
    val badge = environment.tinted(accent.tint.seedColor)

    Surface(
        selected = selected,
        onClick = {
            if (!selected) haptics.tick()
            onClick()
        },
        modifier = modifier.semantics { role = Role.RadioButton },
        shape = CircleShape,
        color = container,
        contentColor = content,
    ) {
        Row(
            modifier = Modifier.padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(32.dp)
                    .morphBackground(morph, badge, rotation = { if (selected) rotation else 0f }) { progress }
            )
            Spacer(Modifier.width(10.dp))
            Text(
                label,
                style = if (selected) MaterialTheme.typography.labelLargeEmphasized else MaterialTheme.typography.labelLarge,
                maxLines = 1,
            )
        }
    }
}

/** What a loading indicator is waiting for; each kind cycles through its own set of library shapes. */
enum class LoadingKind { EPHEMERIS, ORBIT_SYNC, CATALOG }

private fun LoadingKind.polygons(): List<RoundedPolygon> = when (this) {
    LoadingKind.EPHEMERIS -> CelestialShapes.EphemerisLoading
    LoadingKind.ORBIT_SYNC -> CelestialShapes.OrbitSyncLoading
    LoadingKind.CATALOG -> CelestialShapes.CatalogLoading
}

/**
 * The M3 Expressive shape-morphing loading indicator, cycling through shapes that hint at the work:
 * orbits and phases for ephemeris, tumbling hardware for TLE downloads, stars and galaxies for catalogs.
 *
 * @param contained draws it on a tonal container, for use over the sky or imagery.
 */
@Composable
fun CosmicLoadingIndicator(
    kind: LoadingKind,
    contentDescription: String,
    modifier: Modifier = Modifier,
    contained: Boolean = false,
) {
    val polygons = remember(kind) { kind.polygons() }
    val described = modifier.semantics { this.contentDescription = contentDescription }
    if (contained) {
        ContainedLoadingIndicator(modifier = described, polygons = polygons)
    } else {
        LoadingIndicator(modifier = described, polygons = polygons)
    }
}
