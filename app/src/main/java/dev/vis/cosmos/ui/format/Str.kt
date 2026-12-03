package dev.vis.cosmos.ui.format

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes

/**
 * Localised strings for code that has no Compose context (models, renderers, workers, notifications).
 * Uses the application's resources, which follow the system language and the per-app language
 * setting. Composables should use stringResource() instead.
 *
 * Before [init] (plain JVM unit tests) every call returns the English fallback passed in, or the
 * resource name, so pure astronomy code can still be tested off-device.
 */
object Str {
    @Volatile private var app: Context? = null

    fun init(context: Context) {
        app = context.applicationContext
    }

    fun get(@StringRes id: Int, vararg args: Any): String =
        app?.getString(id, *args) ?: args.joinToString(" ", prefix = "#$id ")

    /** [get], or [fallback] when resources are not available. */
    fun or(@StringRes id: Int, fallback: String): String = app?.getString(id) ?: fallback

    fun plural(@PluralsRes id: Int, count: Int, vararg args: Any): String =
        app?.resources?.getQuantityString(id, count, *args) ?: args.joinToString(" ", prefix = "#$id ")

    fun array(id: Int): Array<String>? = app?.resources?.getStringArray(id)
}
