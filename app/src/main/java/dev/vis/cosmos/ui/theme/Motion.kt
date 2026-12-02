package dev.vis.cosmos.ui.theme

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import dev.vis.cosmos.domain.model.MotionPreference

/**
 * The app's motion system.
 *
 * Material 3 Expressive splits motion into two families of springs:
 *  - spatial: things that move, resize or change shape. These may overshoot, which is what makes a sheet
 *    or a toolbar feel like it has mass;
 *  - effects: colour and opacity. These never overshoot (a colour that bounces looks like a glitch).
 *
 * [Expressive] is the stock expressive scheme and is what every Material component picks up through
 * MaterialTheme.motionScheme. [Reduced] keeps the same six slots but removes all overshoot and nearly
 * all travel time, for people who asked for less motion.
 */
object CosmosMotion {
    val Expressive: MotionScheme = MotionScheme.expressive()

    val Reduced: MotionScheme = object : MotionScheme {
        // Critically damped and stiff: arrives in about 150 ms and never passes its target.
        override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = spring(Spring.DampingRatioNoBouncy, 1600f)
        override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> = spring(Spring.DampingRatioNoBouncy, 3800f)
        override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> = spring(Spring.DampingRatioNoBouncy, 800f)
        override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> = spring(Spring.DampingRatioNoBouncy, 1600f)
        override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = spring(Spring.DampingRatioNoBouncy, 3800f)
        override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> = spring(Spring.DampingRatioNoBouncy, 800f)
    }

    fun scheme(reduced: Boolean): MotionScheme = if (reduced) Reduced else Expressive

    fun isReduced(preference: MotionPreference, systemReduced: Boolean): Boolean = when (preference) {
        MotionPreference.SYSTEM -> systemReduced
        MotionPreference.FULL -> false
        MotionPreference.REDUCED -> true
    }
}

/**
 * Named motions for the moments that define how the app feels. Components ask for a role ("a sheet
 * settling") rather than picking spring constants, so the whole app can be retuned here.
 */
@Immutable
class MotionTokens(val scheme: MotionScheme, val reduced: Boolean) {
    /** Bottom sheets and side panes arriving. */
    fun <T> sheet(): FiniteAnimationSpec<T> = scheme.defaultSpatialSpec()

    /** Floating and docked toolbars sliding in, out and between expanded states. */
    fun <T> toolbar(): FiniteAnimationSpec<T> = scheme.fastSpatialSpec()

    /** Button groups squeezing and stretching under a press. */
    fun <T> press(): FiniteAnimationSpec<T> = scheme.fastSpatialSpec()

    /** One library shape turning into another (badges, pills, markers). A soft, visible wobble. */
    fun <T> morph(): FiniteAnimationSpec<T> =
        if (reduced) scheme.defaultEffectsSpec() else spring(dampingRatio = 0.62f, stiffness = 320f)

    /**
     * The target ring snapping onto an object when the phone lines up with it. Deliberately the
     * bounciest motion in the app: the overshoot is the visual half of the alignment haptic.
     */
    fun <T> targetLock(): FiniteAnimationSpec<T> =
        if (reduced) scheme.fastEffectsSpec() else spring(dampingRatio = 0.42f, stiffness = 560f)

    /** The camera flying from one body to another. Long, heavy and without bounce at the end. */
    fun <T> flight(): FiniteAnimationSpec<T> =
        if (reduced) scheme.slowEffectsSpec() else spring(dampingRatio = 0.92f, stiffness = 90f)

    /** The whole colour scheme sweeping to a new body's palette. */
    fun <T> colorSweep(): FiniteAnimationSpec<T> = spring(Spring.DampingRatioNoBouncy, if (reduced) 800f else 120f)

    /** Colour, opacity and symbol-axis changes on a single component. */
    fun <T> effect(): FiniteAnimationSpec<T> = scheme.defaultEffectsSpec()

    /**
     * Whether endless, decorative animation is allowed: twinkling stars, slowly turning badges, the pulse
     * of the guidance ring. When false, these hold a still frame.
     */
    val ambient: Boolean get() = !reduced
}

/** True when Android's "Remove animations" accessibility setting (animator duration scale 0) is on. */
@Composable
fun rememberSystemReduceMotion(): Boolean {
    val context = LocalContext.current.applicationContext
    val reduced by produceState(initialValue = context.animationsRemoved(), context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                value = context.animationsRemoved()
            }
        }
        val uri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
        context.contentResolver.registerContentObserver(uri, false, observer)
        awaitDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    return reduced
}

private fun Context.animationsRemoved(): Boolean =
    Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
