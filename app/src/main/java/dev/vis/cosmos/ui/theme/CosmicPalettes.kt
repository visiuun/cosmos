package dev.vis.cosmos.ui.theme

import androidx.compose.ui.graphics.Color
import dev.vis.cosmos.domain.model.CelestialAccent
import dev.vis.cosmos.domain.model.CosmicPalette
import dev.vis.cosmos.domain.model.PaletteStyle

/**
 * The colour identity of a celestial body or a fixed palette: a [seed] that becomes the primary and
 * neutral palettes, an [accent] that becomes the tertiary palette, and optionally a pinned [chroma]
 * for bodies that are honestly grey.
 */
data class Tint(val seed: Int, val accent: Int? = null, val chroma: Double? = null) {
    val seedColor: Color get() = Color(seed)
    val accentColor: Color get() = Color(accent ?: seed)

    fun spec(style: PaletteStyle, contrast: Double): SchemeGen.Spec =
        SchemeGen.Spec(seed = seed, style = style, accent = accent, primaryChroma = chroma, contrast = contrast)
}

private fun argb(rgb: Long): Int = (0xFF000000L or rgb).toInt()

/**
 * Seeds are taken from true-colour imagery of each body, nudged where the real colour is too dull to
 * carry a UI (Venus is nearly white, Uranus nearly grey-cyan).
 */
val CelestialAccent.tint: Tint
    get() = when (this) {
        // Indigo night with a nebula-magenta accent: the default when nothing is selected.
        CelestialAccent.DEEP_SKY -> Tint(argb(0x3F3D9E), accent = argb(0xD0469B))
        // Photosphere amber with a chromosphere orange.
        CelestialAccent.SUN -> Tint(argb(0xFFB300), accent = argb(0xFF6D00))
        // Sun-baked grey rock, barely warm.
        CelestialAccent.MERCURY -> Tint(argb(0x8C8680), accent = argb(0xC9A27A), chroma = 8.0)
        // Sulphur-cream cloud tops.
        CelestialAccent.VENUS -> Tint(argb(0xE3C07A), accent = argb(0xD98A4E))
        // Ocean sapphire with a continental green.
        CelestialAccent.EARTH -> Tint(argb(0x1565C0), accent = argb(0x2E9E6B))
        // Regolith silver with the faintest earthshine gold.
        CelestialAccent.MOON -> Tint(argb(0xB8BEC9), accent = argb(0xD9C58A), chroma = 10.0)
        // Iron-oxide terracotta with a dust-storm sand.
        CelestialAccent.MARS -> Tint(argb(0xC1502E), accent = argb(0xE0A070))
        // Ammonia-cloud tan with the Great Red Spot.
        CelestialAccent.JUPITER -> Tint(argb(0xC99B6B), accent = argb(0xB5482D))
        // Ring gold with a pale ring-ice cream.
        CelestialAccent.SATURN -> Tint(argb(0xD9A441), accent = argb(0xC7B88A))
        // Methane cyan.
        CelestialAccent.URANUS -> Tint(argb(0x5CCFD9), accent = argb(0x7FA8FF))
        // Deep azure with a bright storm-cloud cyan.
        CelestialAccent.NEPTUNE -> Tint(argb(0x3454D1), accent = argb(0x6FD3DC))
        // Tholin brown-pink with the pale nitrogen-ice heart.
        CelestialAccent.PLUTO -> Tint(argb(0xB08E7A), accent = argb(0xE8D9C4), chroma = 18.0)
        // Spacecraft steel with solar-panel gold.
        CelestialAccent.SATELLITE -> Tint(argb(0x5C7C99), accent = argb(0xFFA940))
        // Oxygen green (557.7 nm) with nitrogen violet.
        CelestialAccent.AURORA -> Tint(argb(0x2BD9A0), accent = argb(0x9A6BFF))
    }

val CosmicPalette.tint: Tint
    get() = when (this) {
        CosmicPalette.DEEP_FIELD -> Tint(argb(0x3F3D9E), accent = argb(0xD0469B))
        CosmicPalette.NEBULA -> Tint(argb(0xB13FA8), accent = argb(0x35C7D6))
        CosmicPalette.AURORA -> Tint(argb(0x2BD9A0), accent = argb(0x9A6BFF))
        CosmicPalette.SOLAR_FLARE -> Tint(argb(0xFF7A1A), accent = argb(0xFFD24A))
        CosmicPalette.RED_DWARF -> Tint(argb(0xB3261E), accent = argb(0xFF9E5E))
        CosmicPalette.ICE_GIANT -> Tint(argb(0x35B8D6), accent = argb(0x4C6FFF))
        CosmicPalette.PALE_BLUE_DOT -> Tint(argb(0x7FA6D9), accent = argb(0xE3C9A0))
        // Almost no colour at all, lit by an accretion-disc orange.
        CosmicPalette.EVENT_HORIZON -> Tint(argb(0x6B6B70), accent = argb(0xFF8A3D), chroma = 6.0)
    }
