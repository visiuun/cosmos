package dev.vis.cosmos.ui.theme

import android.app.Activity
import android.content.Context
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import dev.vis.cosmos.domain.model.AppearanceSettings
import dev.vis.cosmos.domain.model.CelestialAccent
import dev.vis.cosmos.domain.model.ColorSource
import dev.vis.cosmos.domain.model.FontEdges
import dev.vis.cosmos.domain.model.FontStyle
import dev.vis.cosmos.domain.model.ReadingFont
import dev.vis.cosmos.domain.model.ThemeMode

/** Facts about the active theme that components need but a ColorScheme cannot tell them. */
@Immutable
data class CosmosEnvironment(
    val isDark: Boolean = true,
    /** Dark theme with true-black surfaces. */
    val oled: Boolean = false,
    /** Red-only mode. Anything that picks a colour outside the scheme must run it through [tinted]. */
    val nightVision: Boolean = false,
    /** The body the colours currently follow. */
    val accent: CelestialAccent = CelestialAccent.DEEP_SKY,
) {
    /** Default GRAD axis for symbols: light strokes on dark backgrounds glow, so they are drawn lighter. */
    val symbolGrade: Float get() = if (isDark) -25f else 0f

    /** Passes [color] through unchanged, or as the red of the same lightness in night vision. */
    fun tinted(color: Color): Color = if (nightVision) color.toNightRed() else color
}

val LocalCosmosEnvironment = staticCompositionLocalOf { CosmosEnvironment() }
val LocalMotionTokens = staticCompositionLocalOf { MotionTokens(CosmosMotion.Expressive, reduced = false) }
val LocalTelemetryType = staticCompositionLocalOf {
    CosmosType.telemetry(FontStyle.CHUNKY, FontEdges.ROUNDED, ReadingFont.NONE)
}
val LocalHaptics = staticCompositionLocalOf<CosmosHaptics> { error("CosmosTheme is missing") }

/** Accessors for the parts of the theme that go beyond MaterialTheme, in the same style as MaterialTheme.x. */
object CosmosTheme {
    val environment: CosmosEnvironment
        @Composable @ReadOnlyComposable get() = LocalCosmosEnvironment.current
    val motion: MotionTokens
        @Composable @ReadOnlyComposable get() = LocalMotionTokens.current
    val telemetry: TelemetryType
        @Composable @ReadOnlyComposable get() = LocalTelemetryType.current
    val haptics: CosmosHaptics
        @Composable @ReadOnlyComposable get() = LocalHaptics.current
}

/** Whether [this] resolves to a dark theme. Night vision is always dark. */
@Composable
fun AppearanceSettings.resolveDark(): Boolean = nightVision || when (theme) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

/** The colour scheme [settings] asks for while looking at [accent], without animation. */
fun targetScheme(context: Context, settings: AppearanceSettings, accent: CelestialAccent, dark: Boolean): ColorScheme {
    if (settings.nightVision) return NightVisionScheme
    val contrast = settings.contrast.value
    val style = settings.paletteStyle
    val base = when {
        settings.colorSource == ColorSource.MATERIAL_YOU && Build.VERSION.SDK_INT >= 31 ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        settings.colorSource == ColorSource.CUSTOM ->
            SchemeGen.scheme(SchemeGen.customSpec(settings.customSeed, style, contrast), dark)
        settings.colorSource == ColorSource.PALETTE ->
            SchemeGen.scheme(settings.palette.tint.spec(style, contrast), dark)
        else -> SchemeGen.scheme(accent.tint.spec(style, contrast), dark)
    }
    if (!dark) return base
    return (if (settings.oled) base.toOled() else base).unbrown()
}

/**
 * The app theme: MaterialExpressiveTheme with
 *  - a colour scheme from the active celestial body, the wallpaper, a fixed palette or a custom seed, in
 *    light, dark, OLED-black or night-vision red, with every role animating when it changes;
 *  - the 30-style type scale on Google Sans Flex (or Lexend / OpenDyslexic) plus telemetry numerals;
 *  - the M3 Expressive corner scale;
 *  - the expressive motion scheme, or the reduced one when the user or the system asks for less motion.
 *
 * @param accent the body the interface is currently about. Only used with [ColorSource.CELESTIAL].
 */
@Composable
fun CosmosTheme(
    settings: AppearanceSettings,
    accent: CelestialAccent = CelestialAccent.DEEP_SKY,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val dark = settings.resolveDark()
    val reduced = CosmosMotion.isReduced(settings.motion, rememberSystemReduceMotion())
    val motion = remember(reduced) { MotionTokens(CosmosMotion.scheme(reduced), reduced) }

    val target = remember(
        settings.nightVision, settings.colorSource, settings.palette, settings.customSeed,
        settings.paletteStyle, settings.contrast, settings.oled, accent, dark,
    ) { targetScheme(context, settings, accent, dark) }
    val scheme = animateColorScheme(target, motion.colorSweep())

    val typography = remember(settings.fontStyle, settings.fontEdges, settings.readingFont) {
        CosmosType.typography(settings.fontStyle, settings.fontEdges, settings.readingFont)
    }
    val telemetry = remember(settings.fontStyle, settings.fontEdges, settings.readingFont) {
        CosmosType.telemetry(settings.fontStyle, settings.fontEdges, settings.readingFont)
    }
    val environment = remember(dark, settings.oled, settings.nightVision, accent) {
        CosmosEnvironment(
            isDark = dark,
            oled = dark && (settings.oled || settings.nightVision),
            nightVision = settings.nightVision,
            accent = accent,
        )
    }
    val haptics = rememberCosmosHaptics(settings.haptics)

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }

    CompositionLocalProvider(
        LocalCosmosEnvironment provides environment,
        LocalMotionTokens provides motion,
        LocalTelemetryType provides telemetry,
        LocalHaptics provides haptics,
    ) {
        MaterialExpressiveTheme(
            colorScheme = scheme,
            motionScheme = motion.scheme,
            shapes = CosmosCornerShapes,
            typography = typography,
            content = content,
        )
    }
}

/** Animates every role of [target], so selecting Mars sweeps terracotta through the whole interface. */
@Composable
fun animateColorScheme(target: ColorScheme, spec: AnimationSpec<Color>): ColorScheme =
    target.mapRoles { animateColorAsState(it, spec, label = "role").value }

/**
 * Outline for surfaces that float over content (toolbars, FABs, chips over the sky).
 *
 * Normally a floating surface separates itself by tone and shadow. In night vision neither exists:
 * containers are a faint glow on black and shadows are invisible, so the edge is drawn instead.
 */
@Composable
fun Modifier.floatingOutline(shape: Shape): Modifier =
    if (CosmosTheme.environment.nightVision) border(1.dp, MaterialTheme.colorScheme.outline, shape) else this
