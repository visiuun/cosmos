package dev.vis.cosmos.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.hct.Hct
import com.materialkolor.palettes.TonalPalette
import com.materialkolor.scheme.DynamicScheme
import com.materialkolor.scheme.SchemeExpressive
import com.materialkolor.scheme.SchemeTonalSpot
import com.materialkolor.scheme.SchemeVibrant
import dev.vis.cosmos.domain.model.PaletteStyle
import kotlin.math.max
import kotlin.math.min

/**
 * Full Material 3 colour schemes from a single seed, built on the HCT tonal palettes of
 * material-color-utilities (2025 "Expressive" colour spec), including the M3 contrast levels.
 *
 * On top of the stock algorithm a [Spec] can:
 *  - replace the tertiary palette with an [Spec.accent] (Earth's sapphire gets a continental green,
 *    Mars's terracotta a dusty sand), so each body has a recognisable two-colour identity;
 *  - pin the primary chroma with [Spec.primaryChroma], which keeps the Moon and Mercury grey instead of
 *    letting the scheme inflate a faint tint into a saturated colour.
 */
object SchemeGen {

    data class Spec(
        val seed: Int,
        val style: PaletteStyle,
        val accent: Int? = null,
        val primaryChroma: Double? = null,
        val contrast: Double = 0.0,
    )

    private val cache = object : LinkedHashMap<Pair<Spec, Boolean>, ColorScheme>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Pair<Spec, Boolean>, ColorScheme>?) = size > 96
    }

    fun scheme(spec: Spec, dark: Boolean): ColorScheme = synchronized(cache) {
        cache.getOrPut(spec to dark) { build(spec, dark) }
    }

    /** Spec for a user-picked colour: keeps saturated seeds vivid instead of muddy, and near-greys grey. */
    fun customSpec(seed: Int, style: PaletteStyle, contrast: Double = 0.0): Spec {
        val c = Hct.fromInt(seed).chroma
        val chroma = when (style) {
            PaletteStyle.BALANCED -> max(32.0, min(c, 56.0))
            PaletteStyle.VIBRANT -> max(74.0, min(c, 96.0))
            PaletteStyle.EXPRESSIVE -> max(48.0, min(c, 64.0))
        }
        return Spec(seed, style, primaryChroma = if (c < 12) c + 6 else chroma, contrast = contrast)
    }

    private fun build(spec: Spec, dark: Boolean): ColorScheme {
        val hct = Hct.fromInt(spec.seed)
        val v = ColorSpec.SpecVersion.SPEC_2025
        val base: DynamicScheme = when (spec.style) {
            PaletteStyle.BALANCED -> SchemeTonalSpot(hct, dark, spec.contrast, v)
            PaletteStyle.VIBRANT -> SchemeVibrant(hct, dark, spec.contrast, v)
            PaletteStyle.EXPRESSIVE -> SchemeExpressive(hct, dark, spec.contrast, v)
        }
        val primary = spec.primaryChroma
            ?.let { TonalPalette.fromHueAndChroma(base.primaryPalette.hue, it) }
            ?: base.primaryPalette
        val tertiary = spec.accent
            ?.let { Hct.fromInt(it) }
            ?.let { TonalPalette.fromHueAndChroma(it.hue, max(it.chroma, 36.0)) }
            ?: base.tertiaryPalette
        // A body that is honestly grey (the Moon, Mercury) gets a grey interface: the stock variants would
        // otherwise rotate the secondary hue and tint the neutrals more strongly than the pinned primary.
        val grey = spec.primaryChroma?.takeIf { it < 16.0 }
        val secondary = grey
            ?.let { TonalPalette.fromHueAndChroma(primary.hue, min(base.secondaryPalette.chroma, it + 4.0)) }
            ?: base.secondaryPalette
        val neutral = grey
            ?.let { TonalPalette.fromHueAndChroma(primary.hue, min(base.neutralPalette.chroma, it * 0.4)) }
            ?: base.neutralPalette
        val neutralVariant = grey
            ?.let { TonalPalette.fromHueAndChroma(primary.hue, min(base.neutralVariantPalette.chroma, it * 0.7)) }
            ?: base.neutralVariantPalette
        return DynamicScheme(
            sourceColorHct = hct,
            variant = base.variant,
            isDark = dark,
            contrastLevel = spec.contrast,
            primaryPalette = primary,
            secondaryPalette = secondary,
            tertiaryPalette = tertiary,
            neutralPalette = neutral,
            neutralVariantPalette = neutralVariant,
            platform = DynamicScheme.Platform.PHONE,
            specVersion = v,
            errorPalette = base.errorPalette,
        ).toColorScheme()
    }

    private fun DynamicScheme.toColorScheme(): ColorScheme = ColorScheme(
        primary = Color(primary), onPrimary = Color(onPrimary),
        primaryContainer = Color(primaryContainer), onPrimaryContainer = Color(onPrimaryContainer),
        inversePrimary = Color(inversePrimary),
        secondary = Color(secondary), onSecondary = Color(onSecondary),
        secondaryContainer = Color(secondaryContainer), onSecondaryContainer = Color(onSecondaryContainer),
        tertiary = Color(tertiary), onTertiary = Color(onTertiary),
        tertiaryContainer = Color(tertiaryContainer), onTertiaryContainer = Color(onTertiaryContainer),
        background = Color(background), onBackground = Color(onBackground),
        surface = Color(surface), onSurface = Color(onSurface),
        surfaceVariant = Color(surfaceVariant), onSurfaceVariant = Color(onSurfaceVariant),
        surfaceTint = Color(surfaceTint),
        inverseSurface = Color(inverseSurface), inverseOnSurface = Color(inverseOnSurface),
        error = Color(error), onError = Color(onError),
        errorContainer = Color(errorContainer), onErrorContainer = Color(onErrorContainer),
        outline = Color(outline), outlineVariant = Color(outlineVariant),
        scrim = Color(scrim),
        surfaceBright = Color(surfaceBright), surfaceDim = Color(surfaceDim),
        surfaceContainer = Color(surfaceContainer), surfaceContainerHigh = Color(surfaceContainerHigh),
        surfaceContainerHighest = Color(surfaceContainerHighest), surfaceContainerLow = Color(surfaceContainerLow),
        surfaceContainerLowest = Color(surfaceContainerLowest),
        primaryFixed = Color(primaryFixed), primaryFixedDim = Color(primaryFixedDim),
        onPrimaryFixed = Color(onPrimaryFixed), onPrimaryFixedVariant = Color(onPrimaryFixedVariant),
        secondaryFixed = Color(secondaryFixed), secondaryFixedDim = Color(secondaryFixedDim),
        onSecondaryFixed = Color(onSecondaryFixed), onSecondaryFixedVariant = Color(onSecondaryFixedVariant),
        tertiaryFixed = Color(tertiaryFixed), tertiaryFixedDim = Color(tertiaryFixedDim),
        onTertiaryFixed = Color(onTertiaryFixed), onTertiaryFixedVariant = Color(onTertiaryFixedVariant),
    )
}
