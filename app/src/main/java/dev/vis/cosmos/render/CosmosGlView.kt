package dev.vis.cosmos.render

import android.content.Context
import android.graphics.PixelFormat
import android.opengl.GLSurfaceView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

/** A GLSurfaceView set up for OpenGL ES 3 with 4× MSAA where available. */
class CosmosSurfaceView(context: Context, translucent: Boolean) : GLSurfaceView(context) {
    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(CosmosConfigChooser())
        if (translucent) {
            holder.setFormat(PixelFormat.TRANSLUCENT)
            setZOrderMediaOverlay(true)
        }
        preserveEGLContextOnPause = true
    }
}

/**
 * Hosts a renderer in Compose. The surface pauses with the lifecycle so the GPU idles whenever the app
 * is in the background. [translucent] composites the GL output over views behind it (the AR camera).
 */
@Composable
fun GlSurface(
    renderer: GLSurfaceView.Renderer,
    modifier: Modifier = Modifier,
    translucent: Boolean = false,
    onView: (GLSurfaceView) -> Unit = {},
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val holder = remember { arrayOfNulls<GLSurfaceView>(1) }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            CosmosSurfaceView(ctx, translucent).also {
                it.setRenderer(renderer)
                it.renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                holder[0] = it
                onView(it)
            }
        },
    )
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> holder[0]?.onPause()
                Lifecycle.Event.ON_RESUME -> holder[0]?.onResume()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            holder[0]?.onPause()
        }
    }
}
