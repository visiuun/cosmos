package dev.vis.cosmos.data.sensors

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import dev.vis.cosmos.astro.Observer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** How trustworthy the compass is right now. */
enum class CompassAccuracy { UNRELIABLE, LOW, MEDIUM, HIGH }

/**
 * Device orientation from Android's fused rotation-vector sensor (gyroscope + accelerometer +
 * magnetometer, no Play Services), smoothed with adaptive quaternion slerp and corrected from magnetic
 * to true north.
 *
 * [rotation] is the device→world matrix (row-major 3×3) in the East-North-Up frame: column 0 is where the
 * device's x axis points, and so on. It is written on the sensor thread and read once per frame.
 */
class OrientationProvider(context: Context) : SensorEventListener {
    private val manager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val rotationSensor: Sensor? = manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val gameRotation: Sensor? = manager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
    private val magnetometer: Sensor? = manager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
    private val accelerometer: Sensor? = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    val available: Boolean = rotationSensor != null || (accelerometer != null && magnetometer != null)

    private val _accuracy = MutableStateFlow(CompassAccuracy.HIGH)
    val accuracy: StateFlow<CompassAccuracy> = _accuracy.asStateFlow()

    /** Smoothed quaternion (w, x, y, z), magnetic frame. */
    private val q = doubleArrayOf(1.0, 0.0, 0.0, 0.0)
    private var hasSample = false
    private val lock = Any()
    @Volatile private var declinationRad = 0.0
    @Volatile var lastSampleMillis = 0L
        private set

    private var accel: FloatArray? = null
    private var magnet: FloatArray? = null
    private var listeners = 0

    fun start(observer: Observer) {
        updateDeclination(observer)
        if (listeners++ > 0) return
        if (rotationSensor != null) {
            manager.registerListener(this, rotationSensor, SensorManager.SENSOR_DELAY_GAME)
        } else {
            accelerometer?.let { manager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        }
        magnetometer?.let { manager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
    }

    fun stop() {
        if (--listeners > 0) return
        listeners = 0
        manager.unregisterListener(this)
        hasSample = false
    }

    fun updateDeclination(observer: Observer) {
        val field = GeomagneticField(observer.latitude.toFloat(), observer.longitude.toFloat(), observer.heightM.toFloat(), System.currentTimeMillis())
        declinationRad = Math.toRadians(field.declination.toDouble())
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR -> {
                val sq = FloatArray(4)
                SensorManager.getQuaternionFromVector(sq, event.values)
                push(sq[0].toDouble(), sq[1].toDouble(), sq[2].toDouble(), sq[3].toDouble())
            }
            Sensor.TYPE_ACCELEROMETER -> {
                accel = event.values.clone()
                fuseFallback()
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                magnet = event.values.clone()
                if (rotationSensor == null) fuseFallback()
            }
        }
    }

    /** Accelerometer + magnetometer when there is no fused sensor (rare, mostly very old hardware). */
    private fun fuseFallback() {
        val a = accel ?: return
        val m = magnet ?: return
        val r = FloatArray(9)
        if (!SensorManager.getRotationMatrix(r, null, a, m)) return
        val quat = matrixToQuat(r)
        push(quat[0], quat[1], quat[2], quat[3])
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
        if (sensor.type != Sensor.TYPE_MAGNETIC_FIELD) return
        _accuracy.value = when (accuracy) {
            SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> CompassAccuracy.HIGH
            SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> CompassAccuracy.MEDIUM
            SensorManager.SENSOR_STATUS_ACCURACY_LOW -> CompassAccuracy.LOW
            else -> CompassAccuracy.UNRELIABLE
        }
    }

    /**
     * Adaptive smoothing: small changes (hand tremor, sensor noise) are filtered heavily, large and fast
     * turns pass through almost directly, so the sky never lags behind a deliberate movement.
     */
    private fun push(w0: Double, x0: Double, y0: Double, z0: Double) {
        synchronized(lock) {
            lastSampleMillis = SystemClock.elapsedRealtime()
            var w = w0
            var x = x0
            var y = y0
            var z = z0
            if (!hasSample) {
                q[0] = w; q[1] = x; q[2] = y; q[3] = z
                hasSample = true
                return
            }
            var dot = q[0] * w + q[1] * x + q[2] * y + q[3] * z
            if (dot < 0) {
                w = -w; x = -x; y = -y; z = -z; dot = -dot
            }
            val angle = 2 * acos(dot.coerceIn(-1.0, 1.0)) // radians between filtered and new
            val alpha = (0.06 + angle * 4.0).coerceIn(0.06, 1.0)
            slerpInto(q, w, x, y, z, alpha, dot)
        }
    }

    private fun slerpInto(q: DoubleArray, w: Double, x: Double, y: Double, z: Double, t: Double, dot: Double) {
        val a: Double
        val b: Double
        if (dot > 0.9995) {
            a = 1 - t
            b = t
        } else {
            val theta = acos(dot)
            val s = sin(theta)
            a = sin((1 - t) * theta) / s
            b = sin(t * theta) / s
        }
        q[0] = a * q[0] + b * w
        q[1] = a * q[1] + b * x
        q[2] = a * q[2] + b * y
        q[3] = a * q[3] + b * z
        val n = sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3])
        for (i in 0..3) q[i] /= n
    }

    /** True once at least one sample has arrived. */
    val hasOrientation: Boolean get() = hasSample

    /**
     * Writes the device→ENU rotation (row-major, true north) into [out]. Returns false if there is no
     * sample yet.
     */
    fun rotation(out: DoubleArray): Boolean {
        val w: Double
        val x: Double
        val y: Double
        val z: Double
        synchronized(lock) {
            if (!hasSample) return false
            w = q[0]; x = q[1]; y = q[2]; z = q[3]
        }
        // Quaternion → rotation matrix (device → magnetic ENU).
        val m = doubleArrayOf(
            1 - 2 * (y * y + z * z), 2 * (x * y - w * z), 2 * (x * z + w * y),
            2 * (x * y + w * z), 1 - 2 * (x * x + z * z), 2 * (y * z - w * x),
            2 * (x * z - w * y), 2 * (y * z + w * x), 1 - 2 * (x * x + y * y),
        )
        // Magnetic → true: rotate about Up so that magnetic north lands at azimuth = declination.
        val d = -declinationRad
        val c = cos(d)
        val s = sin(d)
        for (col in 0..2) {
            val e = m[col]
            val n = m[3 + col]
            out[col] = c * e - s * n
            out[3 + col] = s * e + c * n
            out[6 + col] = m[6 + col]
        }
        return true
    }

    private fun matrixToQuat(r: FloatArray): DoubleArray {
        val m00 = r[0].toDouble(); val m01 = r[1].toDouble(); val m02 = r[2].toDouble()
        val m10 = r[3].toDouble(); val m11 = r[4].toDouble(); val m12 = r[5].toDouble()
        val m20 = r[6].toDouble(); val m21 = r[7].toDouble(); val m22 = r[8].toDouble()
        val tr = m00 + m11 + m22
        return if (tr > 0) {
            val s = sqrt(tr + 1.0) * 2
            doubleArrayOf(0.25 * s, (m21 - m12) / s, (m02 - m20) / s, (m10 - m01) / s)
        } else if (m00 > m11 && m00 > m22) {
            val s = sqrt(1.0 + m00 - m11 - m22) * 2
            doubleArrayOf((m21 - m12) / s, 0.25 * s, (m01 + m10) / s, (m02 + m20) / s)
        } else if (m11 > m22) {
            val s = sqrt(1.0 + m11 - m00 - m22) * 2
            doubleArrayOf((m02 - m20) / s, (m01 + m10) / s, 0.25 * s, (m12 + m21) / s)
        } else {
            val s = sqrt(1.0 + m22 - m00 - m11) * 2
            doubleArrayOf((m10 - m01) / s, (m02 + m20) / s, (m12 + m21) / s, 0.25 * s)
        }
    }
}
