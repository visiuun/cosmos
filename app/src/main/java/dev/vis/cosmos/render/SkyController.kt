package dev.vis.cosmos.render

import dev.vis.cosmos.astro.Body
import dev.vis.cosmos.astro.BodyPosition
import dev.vis.cosmos.astro.Observer
import dev.vis.cosmos.astro.Vec3
import dev.vis.cosmos.data.satellites.SatCategory

/** Which layers the sky view draws. */
data class SkyLayers(
    val constellationLines: Boolean = true,
    val constellationNames: Boolean = true,
    val starNames: Boolean = true,
    val planets: Boolean = true,
    val deepSky: Boolean = true,
    val satellites: Boolean = true,
    val satelliteMask: Int = SatCategory.entries.fold(0) { m, c -> m or (1 shl c.ordinal) },
    val brightSatellitesOnly: Boolean = false,
    val satelliteLabels: Boolean = true,
    val altAzGrid: Boolean = false,
    val equatorialGrid: Boolean = false,
    val ecliptic: Boolean = false,
    val horizon: Boolean = true,
    /** With the ground on, draw it translucent so what is below the horizon still shows, dimmed. */
    val seeBelow: Boolean = true,
    val milkyWay: Boolean = true,
    val realisticSky: Boolean = true,
    val magnitudeLimit: Float = 6.0f,
)

enum class SkyViewMode { SENSOR, TOUCH }

/** A body as placed in the current frame: its East-North-Up direction plus the ephemeris details. */
class PlacedBody(val position: BodyPosition, val world: Vec3)

/** Everything the label overlay needs to agree with the frame the GPU just drew. */
class SkyScene(
    val frame: CameraFrame,
    /** J2000 equatorial → ENU, row-major. */
    val j2000ToWorld: DoubleArray,
    /** TEME (km) → ENU (km) rotation, row-major, and the observer's ENU offset (km). */
    val temeToEnu: DoubleArray,
    val observerEnu: DoubleArray,
    val bodies: List<PlacedBody>,
    val sunAltitude: Double,
    val observer: Observer,
    val time: Long,
    val magLimit: Float,
    val viewDirection: Vec3,
    val upDirection: Vec3,
) {
    fun body(b: Body): PlacedBody? = bodies.firstOrNull { it.position.body == b }

    fun j2000ToWorld(v: Vec3): Vec3 {
        val m = j2000ToWorld
        return Vec3(m[0] * v.x + m[1] * v.y + m[2] * v.z, m[3] * v.x + m[4] * v.y + m[5] * v.z, m[6] * v.x + m[7] * v.y + m[8] * v.z)
    }
}

/**
 * Shared state between the Compose UI and the sky renderer. The UI writes intents (mode, layers, touch
 * look direction, zoom); the GL thread reads them each frame and publishes [scene] back.
 */
class SkyController {
    @Volatile var layers = SkyLayers()
    @Volatile var mode = SkyViewMode.SENSOR
    @Volatile var arCamera = false
    @Volatile var nightVision = false

    /** Look direction in touch mode, degrees. */
    @Volatile var touchAzimuth = 180.0
    @Volatile var touchAltitude = 35.0

    /** Field of view (vertical, degrees) when not in AR mode. */
    @Volatile var fov = 70.0

    /** Vertical field of view of the camera preview as shown on screen, degrees. */
    @Volatile var cameraFov = 66.0
    @Volatile var displayRotation = 0
    @Volatile var observer = Observer(51.4779, -0.0015)

    /** J2000 direction of the selected object, highlighted with a ring by the overlay. */
    @Volatile var selectedSatelliteId = -1

    @Volatile var scene: SkyScene? = null

    val effectiveFov: Double get() = if (arCamera) cameraFov else fov
}
