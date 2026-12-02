package dev.vis.cosmos.data.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import dev.vis.cosmos.domain.model.AppearanceSettings
import dev.vis.cosmos.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet

/**
 * Settings in a single SharedPreferences file ("cosmos"), which widgets can read synchronously and
 * which a phone-to-phone transfer carries over (see res/xml/data_extraction_rules.xml).
 */
class PrefsSettingsRepository(context: Context) : SettingsRepository {
    private val sp: SharedPreferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private val _appearance = MutableStateFlow(load())
    override val appearance: StateFlow<AppearanceSettings> = _appearance.asStateFlow()

    override fun updateAppearance(transform: (AppearanceSettings) -> AppearanceSettings) {
        save(_appearance.updateAndGet(transform))
    }

    private inline fun <reified T : Enum<T>> enumOf(key: String, default: T): T =
        sp.getString(key, null)?.let { v -> enumValues<T>().firstOrNull { it.name == v } } ?: default

    private fun load(): AppearanceSettings {
        val d = AppearanceSettings()
        return AppearanceSettings(
            theme = enumOf(THEME, d.theme),
            oled = sp.getBoolean(OLED, d.oled),
            nightVision = sp.getBoolean(NIGHT_VISION, d.nightVision),
            colorSource = enumOf(COLOR_SOURCE, d.colorSource),
            palette = enumOf(PALETTE, d.palette),
            customSeed = sp.getInt(CUSTOM_SEED, d.customSeed),
            paletteStyle = enumOf(PALETTE_STYLE, d.paletteStyle),
            contrast = enumOf(CONTRAST, d.contrast),
            fontStyle = enumOf(FONT_STYLE, d.fontStyle),
            fontEdges = enumOf(FONT_EDGES, d.fontEdges),
            readingFont = enumOf(READING_FONT, d.readingFont),
            motion = enumOf(MOTION, d.motion),
            haptics = sp.getBoolean(HAPTICS, d.haptics),
        )
    }

    private fun save(s: AppearanceSettings) = sp.edit {
        putString(THEME, s.theme.name)
        putBoolean(OLED, s.oled)
        putBoolean(NIGHT_VISION, s.nightVision)
        putString(COLOR_SOURCE, s.colorSource.name)
        putString(PALETTE, s.palette.name)
        putInt(CUSTOM_SEED, s.customSeed)
        putString(PALETTE_STYLE, s.paletteStyle.name)
        putString(CONTRAST, s.contrast.name)
        putString(FONT_STYLE, s.fontStyle.name)
        putString(FONT_EDGES, s.fontEdges.name)
        putString(READING_FONT, s.readingFont.name)
        putString(MOTION, s.motion.name)
        putBoolean(HAPTICS, s.haptics)
    }

    private companion object {
        const val FILE = "cosmos"
        const val THEME = "theme"
        const val OLED = "oled"
        const val NIGHT_VISION = "night_vision"
        const val COLOR_SOURCE = "color_source"
        const val PALETTE = "palette"
        const val CUSTOM_SEED = "custom_seed"
        const val PALETTE_STYLE = "palette_style"
        const val CONTRAST = "contrast"
        const val FONT_STYLE = "font_style"
        const val FONT_EDGES = "font_edges"
        const val READING_FONT = "reading_font"
        const val MOTION = "motion"
        const val HAPTICS = "haptics"
    }
}
