package dev.vis.cosmos.domain.model

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Where the app's colour scheme comes from. */
enum class ColorSource {
    /** Follows whatever you are looking at: sapphire for Earth, terracotta for Mars, gold for Saturn. */
    CELESTIAL,

    /** Wallpaper colours (Android 12+); falls back to [CELESTIAL] below that. */
    MATERIAL_YOU,

    /** One fixed, hand-tuned palette, see [AppearanceSettings.palette]. */
    PALETTE,

    /** Generated from [AppearanceSettings.customSeed]. */
    CUSTOM,
}

/** Tonal palette flavour used when a scheme is generated from a seed colour. */
enum class PaletteStyle { BALANCED, VIBRANT, EXPRESSIVE }

/** Material 3 contrast levels; higher levels push text and outlines further from their backgrounds. */
enum class ContrastLevel(val value: Double) { STANDARD(0.0), MEDIUM(0.5), HIGH(1.0) }

/** Display typeface shape. Backed by the variable Google Sans Flex (wdth / wght / ROND axes). */
enum class FontStyle { DEFAULT, CHUNKY, TALL }

enum class FontEdges { SHARP, ROUNDED }

/** Optional typeface designed for readability; replaces Google Sans Flex when not NONE. */
enum class ReadingFont { NONE, LEXEND, OPEN_DYSLEXIC }

enum class MotionPreference {
    /** Expressive springs, unless Android's "Remove animations" setting is on. */
    SYSTEM,

    /** Always the full expressive motion scheme. */
    FULL,

    /** No bounce, no travel and no ambient animation, whatever the system setting says. */
    REDUCED,
}

/**
 * What tints the interface when [ColorSource.CELESTIAL] is active. The sky view and the explorer set
 * this from the selected object; with nothing selected it stays on [DEEP_SKY].
 */
enum class CelestialAccent {
    DEEP_SKY, SUN, MERCURY, VENUS, EARTH, MOON, MARS, JUPITER, SATURN, URANUS, NEPTUNE, PLUTO, SATELLITE, AURORA
}

/** Fixed palettes for [ColorSource.PALETTE]. */
enum class CosmicPalette {
    DEEP_FIELD, NEBULA, AURORA, SOLAR_FLARE, RED_DWARF, ICE_GIANT, PALE_BLUE_DOT, EVENT_HORIZON
}

data class AppearanceSettings(
    // Colour
    val theme: ThemeMode = ThemeMode.SYSTEM,
    /** Dark theme with true-black backgrounds. */
    val oled: Boolean = true,
    /** Red-only, pure-black interface that protects dark-adapted eyes. Overrides every other colour choice. */
    val nightVision: Boolean = false,
    val colorSource: ColorSource = ColorSource.CELESTIAL,
    val palette: CosmicPalette = CosmicPalette.DEEP_FIELD,
    val customSeed: Int = 0xFF5B5BD6.toInt(),
    val paletteStyle: PaletteStyle = PaletteStyle.EXPRESSIVE,
    val contrast: ContrastLevel = ContrastLevel.STANDARD,
    // Type
    val fontStyle: FontStyle = FontStyle.CHUNKY,
    val fontEdges: FontEdges = FontEdges.ROUNDED,
    val readingFont: ReadingFont = ReadingFont.NONE,
    // Feel
    val motion: MotionPreference = MotionPreference.SYSTEM,
    val haptics: Boolean = true,
)
