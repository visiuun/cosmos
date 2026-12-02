package dev.vis.cosmos.ui.sky

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.hardware.camera2.CameraCharacteristics
import android.util.Log
import android.view.View
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import kotlin.math.atan
import kotlin.math.max
import kotlin.math.tan

/**
 * The live viewfinder behind the AR sky, through CameraX (camera2 backend, no Play Services). Frames are
 * only displayed: nothing is captured, stored or analysed.
 *
 * Reports the vertical field of view of what is actually on screen (after PreviewView's centre crop), so
 * the star overlay lines up with the picture.
 */
@OptIn(ExperimentalCamera2Interop::class)
@Composable
fun CameraPreview(modifier: Modifier, nightVision: Boolean, onFov: (Double) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply {
            // A SurfaceView, so the translucent GL surface (a media overlay) can sit on top of it.
            implementationMode = PreviewView.ImplementationMode.PERFORMANCE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    AndroidView(
        factory = { previewView },
        modifier = modifier,
        update = { v ->
            if (nightVision) {
                val cm = ColorMatrix(floatArrayOf(
                    0.3f, 0.59f, 0.11f, 0f, 0f,
                    0f, 0f, 0f, 0f, 0f,
                    0f, 0f, 0f, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f,
                ))
                v.setLayerType(View.LAYER_TYPE_HARDWARE, Paint().apply { colorFilter = ColorMatrixColorFilter(cm) })
            } else {
                v.setLayerType(View.LAYER_TYPE_NONE, null)
            }
        },
    )
    DisposableEffect(lifecycleOwner) {
        val future = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        val listener = Runnable {
            runCatching {
                val p = future.get()
                provider = p
                val preview = Preview.Builder()
                    .setResolutionSelector(
                        ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).build()
                    )
                    .build()
                preview.surfaceProvider = previewView.surfaceProvider
                p.unbindAll()
                val camera = p.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview)
                val info = Camera2CameraInfo.from(camera.cameraInfo)
                val focal = info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull()
                val sensor = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
                if (focal != null && sensor != null && focal > 0f) {
                    previewView.post {
                        onFov(screenVerticalFov(sensor.width.toDouble(), sensor.height.toDouble(), focal.toDouble(), previewView.width, previewView.height))
                    }
                    previewView.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                        onFov(screenVerticalFov(sensor.width.toDouble(), sensor.height.toDouble(), focal.toDouble(), v.width, v.height))
                    }
                }
            }.onFailure { Log.w("CameraPreview", "Camera unavailable: ${it.message}") }
        }
        future.addListener(listener, ContextCompat.getMainExecutor(context))
        onDispose { provider?.unbindAll() }
    }
}

/**
 * Vertical field of view (degrees) of a 4:3 stream from a sensor of [sensorW]×[sensorH] mm behind a lens
 * of focal length [focal] mm, shown centre-cropped in a [viewW]×[viewH] view. The long side of the
 * sensor runs along the long side of the view.
 */
private fun screenVerticalFov(sensorW: Double, sensorH: Double, focal: Double, viewW: Int, viewH: Int): Double {
    if (viewW <= 0 || viewH <= 0) return 66.0
    // The 4:3 output uses the sensor's full width; its height is width × 3/4.
    val longMm = sensorW
    val shortMm = sensorW * 3.0 / 4.0
    val portrait = viewH >= viewW
    val imgVTan = (if (portrait) longMm else shortMm) / 2 / focal
    val imgHTan = (if (portrait) shortMm else longMm) / 2 / focal
    val imgAspect = imgHTan / imgVTan
    val viewAspect = viewW.toDouble() / viewH
    // Centre crop: the image covers the view. If the view is wider than the image, the image's width fits
    // and its height is cropped.
    val vTan = if (viewAspect > imgAspect) imgHTan / viewAspect else imgVTan
    @Suppress("UNUSED_VARIABLE") val unused = max(sensorH, 0.0) + tan(0.0)
    return Math.toDegrees(2 * atan(vTan))
}
