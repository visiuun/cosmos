package dev.vis.cosmos.ui.theme

import androidx.annotation.StringRes
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import dev.vis.cosmos.R
import dev.vis.cosmos.domain.model.CelestialAccent

/** The 35 shapes of the Material 3 Expressive shape library, by name. */
enum class CosmosShape(@StringRes val label: Int) {
    CIRCLE(R.string.theme_x_shape_circle),
    SQUARE(R.string.theme_x_shape_square),
    SLANTED(R.string.theme_x_shape_slanted),
    ARCH(R.string.theme_x_shape_arch),
    FAN(R.string.theme_x_shape_fan),
    ARROW(R.string.theme_x_shape_arrow),
    SEMI_CIRCLE(R.string.theme_x_shape_semi_circle),
    OVAL(R.string.theme_x_shape_oval),
    PILL(R.string.theme_x_shape_pill),
    TRIANGLE(R.string.theme_x_shape_triangle),
    DIAMOND(R.string.theme_x_shape_diamond),
    CLAM_SHELL(R.string.theme_x_shape_clam_shell),
    PENTAGON(R.string.theme_x_shape_pentagon),
    GEM(R.string.theme_x_shape_gem),
    SUNNY(R.string.theme_x_shape_sunny),
    VERY_SUNNY(R.string.theme_x_shape_very_sunny),
    COOKIE_4(R.string.theme_x_shape_cookie_4),
    COOKIE_6(R.string.theme_x_shape_cookie_6),
    COOKIE_7(R.string.theme_x_shape_cookie_7),
    COOKIE_9(R.string.theme_x_shape_cookie_9),
    COOKIE_12(R.string.theme_x_shape_cookie_12),
    GHOSTISH(R.string.theme_x_shape_ghostish),
    CLOVER_4(R.string.theme_x_shape_clover_4),
    CLOVER_8(R.string.theme_x_shape_clover_8),
    BURST(R.string.theme_x_shape_burst),
    SOFT_BURST(R.string.theme_x_shape_soft_burst),
    BOOM(R.string.theme_x_shape_boom),
    SOFT_BOOM(R.string.theme_x_shape_soft_boom),
    FLOWER(R.string.theme_x_shape_flower),
    PUFFY(R.string.theme_x_shape_puffy),
    PUFFY_DIAMOND(R.string.theme_x_shape_puffy_diamond),
    PIXEL_CIRCLE(R.string.theme_x_shape_pixel_circle),
    PIXEL_TRIANGLE(R.string.theme_x_shape_pixel_triangle),
    BUN(R.string.theme_x_shape_bun),
    HEART(R.string.theme_x_shape_heart);

    /** The polygon, normalized to the unit square. Created once by the Material library and shared. */
    val polygon: RoundedPolygon
        get() = when (this) {
            CIRCLE -> MaterialShapes.Circle
            SQUARE -> MaterialShapes.Square
            SLANTED -> MaterialShapes.Slanted
            ARCH -> MaterialShapes.Arch
            FAN -> MaterialShapes.Fan
            ARROW -> MaterialShapes.Arrow
            SEMI_CIRCLE -> MaterialShapes.SemiCircle
            OVAL -> MaterialShapes.Oval
            PILL -> MaterialShapes.Pill
            TRIANGLE -> MaterialShapes.Triangle
            DIAMOND -> MaterialShapes.Diamond
            CLAM_SHELL -> MaterialShapes.ClamShell
            PENTAGON -> MaterialShapes.Pentagon
            GEM -> MaterialShapes.Gem
            SUNNY -> MaterialShapes.Sunny
            VERY_SUNNY -> MaterialShapes.VerySunny
            COOKIE_4 -> MaterialShapes.Cookie4Sided
            COOKIE_6 -> MaterialShapes.Cookie6Sided
            COOKIE_7 -> MaterialShapes.Cookie7Sided
            COOKIE_9 -> MaterialShapes.Cookie9Sided
            COOKIE_12 -> MaterialShapes.Cookie12Sided
            GHOSTISH -> MaterialShapes.Ghostish
            CLOVER_4 -> MaterialShapes.Clover4Leaf
            CLOVER_8 -> MaterialShapes.Clover8Leaf
            BURST -> MaterialShapes.Burst
            SOFT_BURST -> MaterialShapes.SoftBurst
            BOOM -> MaterialShapes.Boom
            SOFT_BOOM -> MaterialShapes.SoftBoom
            FLOWER -> MaterialShapes.Flower
            PUFFY -> MaterialShapes.Puffy
            PUFFY_DIAMOND -> MaterialShapes.PuffyDiamond
            PIXEL_CIRCLE -> MaterialShapes.PixelCircle
            PIXEL_TRIANGLE -> MaterialShapes.PixelTriangle
            BUN -> MaterialShapes.Bun
            HEART -> MaterialShapes.Heart
        }
}

/** Which library shape stands for which thing in the sky. Used for badges, pills, markers and loaders. */
object CelestialShapes {
    /** The badge shape of a body once it is the active target. Idle badges are plain circles. */
    fun of(accent: CelestialAccent): CosmosShape = when (accent) {
        CelestialAccent.DEEP_SKY -> CosmosShape.FLOWER          // a face-on spiral
        CelestialAccent.SUN -> CosmosShape.VERY_SUNNY
        CelestialAccent.MERCURY -> CosmosShape.COOKIE_7         // small and cratered
        CelestialAccent.VENUS -> CosmosShape.PUFFY              // nothing but cloud
        CelestialAccent.EARTH -> CosmosShape.COOKIE_9
        CelestialAccent.MOON -> CosmosShape.COOKIE_12
        CelestialAccent.MARS -> CosmosShape.COOKIE_6
        CelestialAccent.JUPITER -> CosmosShape.BUN              // banded and oblate
        CelestialAccent.SATURN -> CosmosShape.OVAL              // the ring ellipse
        CelestialAccent.URANUS -> CosmosShape.PILL              // rolling on its side
        CelestialAccent.NEPTUNE -> CosmosShape.CLOVER_4
        CelestialAccent.PLUTO -> CosmosShape.HEART              // Tombaugh Regio
        CelestialAccent.SATELLITE -> CosmosShape.GEM
        CelestialAccent.AURORA -> CosmosShape.GHOSTISH          // a curtain
    }

    val StarMarker = CosmosShape.BURST
    val BrightStarMarker = CosmosShape.SOFT_BURST
    val GalaxyMarker = CosmosShape.FLOWER
    val NebulaMarker = CosmosShape.PUFFY
    val OpenClusterMarker = CosmosShape.CLOVER_8
    val GlobularClusterMarker = CosmosShape.COOKIE_12
    val PlanetaryNebulaMarker = CosmosShape.SOFT_BOOM

    /** Loading sequence for ephemeris work: orbit, planet, sun, moon phases. */
    val EphemerisLoading: List<RoundedPolygon>
        get() = listOf(
            MaterialShapes.Oval, MaterialShapes.Cookie9Sided, MaterialShapes.Sunny,
            MaterialShapes.SemiCircle, MaterialShapes.Circle, MaterialShapes.Cookie12Sided,
        )

    /** Loading sequence for TLE downloads: hardware tumbling across the sky. */
    val OrbitSyncLoading: List<RoundedPolygon>
        get() = listOf(
            MaterialShapes.Gem, MaterialShapes.Diamond, MaterialShapes.Slanted,
            MaterialShapes.Pill, MaterialShapes.Arrow, MaterialShapes.Pentagon,
        )

    /** Loading sequence for catalog work: stars and deep-sky objects. */
    val CatalogLoading: List<RoundedPolygon>
        get() = listOf(
            MaterialShapes.Burst, MaterialShapes.SoftBurst, MaterialShapes.Flower,
            MaterialShapes.Clover8Leaf, MaterialShapes.Puffy, MaterialShapes.Boom,
        )
}

@Composable
fun rememberMorph(from: CosmosShape, to: CosmosShape): Morph =
    remember(from, to) { Morph(from.polygon, to.polygon) }

/**
 * A [Shape] frozen at one point of a morph, for clipping and for components that take a Shape.
 * For a shape that animates every frame, prefer [morphBackground], which redraws without recomposing.
 */
class MorphShape(private val morph: Morph, private val progress: Float) : Shape {
    private val matrix = Matrix()

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = morph.toPath(progress = progress.coerceIn(0f, 1f), startAngle = 0)
        matrix.reset()
        matrix.scale(size.width, size.height)
        path.transform(matrix)
        return Outline.Generic(path)
    }

    override fun equals(other: Any?): Boolean = other is MorphShape && other.morph === morph && other.progress == progress
    override fun hashCode(): Int = 31 * System.identityHashCode(morph) + progress.hashCode()
}

/**
 * Fills the background with [morph] at [progress], rotated by [rotation] degrees.
 *
 * [progress] and [rotation] are read in the draw phase, so animating them costs one path rebuild per
 * frame and no recomposition or layout. The path and matrix are reused across frames.
 * Springs may overshoot; progress outside 0..1 is allowed and extrapolates the morph slightly.
 */
fun Modifier.morphBackground(
    morph: Morph,
    color: Color,
    rotation: () -> Float = { 0f },
    progress: () -> Float,
): Modifier = drawWithCache {
    val path = Path()
    val matrix = Matrix()
    onDrawBehind {
        path.rewind()
        morph.toPath(progress = progress().coerceIn(-0.15f, 1.15f), path = path, startAngle = 0)
        matrix.reset()
        matrix.scale(size.width, size.height)
        path.transform(matrix)
        rotate(rotation()) { drawPath(path, color) }
    }
}
