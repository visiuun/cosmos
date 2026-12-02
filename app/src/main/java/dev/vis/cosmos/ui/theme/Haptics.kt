package dev.vis.cosmos.ui.theme

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView

/**
 * Subtle, purposeful haptics. Everything is a no-op when "Haptic feedback" is off.
 *
 * Simple feedback goes through [View.performHapticFeedback], which follows the system's touch-feedback
 * setting and needs no permission. The target-finder pulses use [VibrationEffect.Composition] primitives
 * where the hardware has them (crisp, low-energy ticks), and fall back to view feedback where it does not.
 */
class CosmosHaptics internal constructor(
    private val view: View,
    private val vibrator: Vibrator?,
    private val enabled: () -> Boolean,
) {
    private var lastPulse = 0L

    private fun tap(constant: Int) {
        view.performHapticFeedback(constant)
    }

    private val tickConstant
        get() = if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.SEGMENT_FREQUENT_TICK else HapticFeedbackConstants.CLOCK_TICK
    private val confirmConstant
        get() = if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
    private val rejectConstant
        get() = if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS

    /**
     * Plays a composition if the vibrator supports the primitives it needs ([supported] asks it);
     * returns false when the caller should fall back to view haptics.
     */
    @RequiresApi(31)
    private fun compose(supported: (Vibrator) -> Boolean, build: (VibrationEffect.Composition) -> Unit): Boolean {
        val v = vibrator ?: return false
        return try {
            if (!supported(v)) return false
            val c = VibrationEffect.startComposition()
            build(c)
            v.vibrate(c.compose())
            true
        } catch (_: Exception) {
            false
        }
    }

    /** A light detent: one step of a slider, the time scrubber crossing an hour, a list snapping. */
    fun tick() {
        if (enabled()) tap(tickConstant)
    }

    /** A switch or a toggle button changing state. */
    fun toggle(on: Boolean) {
        if (!enabled()) return
        tap(
            when {
                Build.VERSION.SDK_INT >= 34 -> if (on) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.TOGGLE_OFF
                else -> HapticFeedbackConstants.CLOCK_TICK
            }
        )
    }

    /** Something completed: a sync finished, a target was selected. */
    fun confirm() {
        if (enabled()) tap(confirmConstant)
    }

    /** Something could not be done: the object is below the horizon, there is no network. */
    fun reject() {
        if (enabled()) tap(rejectConstant)
    }

    /**
     * Guidance pulse while steering the phone toward a target. [closeness] runs from 0 (far) to 1 (on
     * target): pulses get stronger as you close in. The caller decides the rhythm; this method refuses to
     * fire more often than every [MIN_PULSE_GAP_MS] so a noisy sensor can never turn it into a buzz.
     */
    fun approach(closeness: Float) {
        if (!enabled()) return
        val now = SystemClock.uptimeMillis()
        if (now - lastPulse < MIN_PULSE_GAP_MS) return
        lastPulse = now
        val strength = 0.15f + 0.5f * closeness.coerceIn(0f, 1f)
        val ok = if (Build.VERSION.SDK_INT >= 31) {
            compose({ it.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_LOW_TICK) }) {
                it.addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, strength)
            }
        } else false
        if (!ok) tap(tickConstant)
    }

    /** The phone is aligned with the target: a firm double click, the tactile half of the ring snapping on. */
    fun lock() {
        if (!enabled()) return
        lastPulse = SystemClock.uptimeMillis()
        val ok = if (Build.VERSION.SDK_INT >= 31) {
            compose({
                it.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK, VibrationEffect.Composition.PRIMITIVE_TICK)
            }) {
                it.addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.9f)
                it.addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.6f, 70)
            }
        } else false
        if (!ok) tap(confirmConstant)
    }

    private companion object {
        const val MIN_PULSE_GAP_MS = 90L
    }
}

private fun vibratorOf(context: Context): Vibrator? {
    if (context.checkSelfPermission(Manifest.permission.VIBRATE) != PackageManager.PERMISSION_GRANTED) return null
    return if (Build.VERSION.SDK_INT >= 31) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }?.takeIf { it.hasVibrator() }
}

/** Haptics bound to the current view; follows the haptics setting live. */
@Composable
fun rememberCosmosHaptics(enabled: Boolean): CosmosHaptics {
    val view = LocalView.current
    val context = LocalContext.current
    val on = rememberUpdatedState(enabled)
    return remember(view) { CosmosHaptics(view, vibratorOf(context)) { on.value } }
}
