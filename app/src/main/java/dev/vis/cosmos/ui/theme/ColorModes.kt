package dev.vis.cosmos.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.hct.Hct
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** Applies [f] to every colour role. Inline, so [f] may be a composable call such as an animation. */
inline fun ColorScheme.mapRoles(f: (Color) -> Color): ColorScheme = ColorScheme(
    primary = f(primary),
    onPrimary = f(onPrimary),
    primaryContainer = f(primaryContainer),
    onPrimaryContainer = f(onPrimaryContainer),
    inversePrimary = f(inversePrimary),
    secondary = f(secondary),
    onSecondary = f(onSecondary),
    secondaryContainer = f(secondaryContainer),
    onSecondaryContainer = f(onSecondaryContainer),
    tertiary = f(tertiary),
    onTertiary = f(onTertiary),
    tertiaryContainer = f(tertiaryContainer),
    onTertiaryContainer = f(onTertiaryContainer),
    background = f(background),
    onBackground = f(onBackground),
    surface = f(surface),
    onSurface = f(onSurface),
    surfaceVariant = f(surfaceVariant),
    onSurfaceVariant = f(onSurfaceVariant),
    surfaceTint = f(surfaceTint),
    inverseSurface = f(inverseSurface),
    inverseOnSurface = f(inverseOnSurface),
    error = f(error),
    onError = f(onError),
    errorContainer = f(errorContainer),
    onErrorContainer = f(onErrorContainer),
    outline = f(outline),
    outlineVariant = f(outlineVariant),
    scrim = f(scrim),
    surfaceBright = f(surfaceBright),
    surfaceDim = f(surfaceDim),
    surfaceContainer = f(surfaceContainer),
    surfaceContainerHigh = f(surfaceContainerHigh),
    surfaceContainerHighest = f(surfaceContainerHighest),
    surfaceContainerLow = f(surfaceContainerLow),
    surfaceContainerLowest = f(surfaceContainerLowest),
    primaryFixed = f(primaryFixed),
    primaryFixedDim = f(primaryFixedDim),
    onPrimaryFixed = f(onPrimaryFixed),
    onPrimaryFixedVariant = f(onPrimaryFixedVariant),
    secondaryFixed = f(secondaryFixed),
    secondaryFixedDim = f(secondaryFixedDim),
    onSecondaryFixed = f(onSecondaryFixed),
    onSecondaryFixedVariant = f(onSecondaryFixedVariant),
    tertiaryFixed = f(tertiaryFixed),
    tertiaryFixedDim = f(tertiaryFixedDim),
    onTertiaryFixed = f(onTertiaryFixed),
    onTertiaryFixedVariant = f(onTertiaryFixedVariant),
)

/**
 * True-black variant for OLED panels: pure black backgrounds, neutral containers pulled toward black.
 *
 * Only the neutral surface ladder is dimmed. Accent containers (primary, secondary, tertiary) are left
 * alone: their "on" colours are tuned against them, so dimming one side of the pair would cost contrast.
 */
fun ColorScheme.toOled(): ColorScheme {
    fun dim(c: Color, f: Float) = lerp(c, Color.Black, f)
    return copy(
        background = Color.Black,
        surface = Color.Black,
        surfaceDim = Color.Black,
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = dim(surfaceContainerLow, 0.65f),
        surfaceContainer = dim(surfaceContainer, 0.55f),
        surfaceContainerHigh = dim(surfaceContainerHigh, 0.45f),
        surfaceContainerHighest = dim(surfaceContainerHighest, 0.4f),
        surfaceBright = dim(surfaceBright, 0.4f),
        surfaceVariant = dim(surfaceVariant, 0.4f),
        inverseOnSurface = Color.Black,
    )
}

/**
 * Dark orange and amber containers read as brown. In dark themes, warm containers are swapped for their
 * bright "fixed dim" tone (golden pills with dark text) so the Sun and Saturn stay golden.
 */
fun ColorScheme.unbrown(): ColorScheme {
    val hsv = FloatArray(3)
    fun brownish(c: Color): Boolean {
        rgbToHsv(c, hsv)
        return hsv[0] in 20f..66f && hsv[1] > 0.18f && hsv[2] < 0.55f
    }
    var s = this
    if (brownish(primaryContainer)) s = s.copy(primaryContainer = primaryFixedDim, onPrimaryContainer = onPrimaryFixed)
    if (brownish(secondaryContainer)) s = s.copy(secondaryContainer = secondaryFixedDim, onSecondaryContainer = onSecondaryFixed)
    if (brownish(tertiaryContainer)) s = s.copy(tertiaryContainer = tertiaryFixedDim, onTertiaryContainer = onTertiaryFixed)
    return s
}

/** Hue (0..360), saturation and value of [c]. Pure Kotlin so colour logic stays unit-testable off-device. */
internal fun rgbToHsv(c: Color, out: FloatArray) {
    val r = c.red
    val g = c.green
    val b = c.blue
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val delta = max - min
    val hue = when {
        delta == 0f -> 0f
        max == r -> 60f * (((g - b) / delta) % 6f)
        max == g -> 60f * (((b - r) / delta) + 2f)
        else -> 60f * (((r - g) / delta) + 4f)
    }
    out[0] = if (hue < 0f) hue + 360f else hue
    out[1] = if (max == 0f) 0f else delta / max
    out[2] = max
}

// ---- Night vision -----------------------------------------------------------------------------------------
//
// The eye's rod cells, which do the seeing at a dark site, are almost blind to deep red. An interface that
// emits only red light can be read without bleaching them, so the Milky Way is still there when you look up.
// That only works if green and blue are exactly zero, not merely small. The mode has three parts:
//  - [NightVisionScheme], a hand-built colour scheme for everything Material draws;
//  - [nightRedArgb], which turns any other colour (a planet swatch, a spectral star colour) into the
//    red of matching lightness;
//  - [nightVisionFilter], a colour-matrix safety net for content that is not ours to recolour.

private fun red(channel: Int) = Color(red = channel, green = 0, blue = 0)

/**
 * Red-on-black scheme for dark-adapted eyes.
 *
 * Pure red on black tops out at a contrast ratio of 5.25:1, which leaves very little room: a text colour
 * can be at most a shade under full red, and a container at most a faint glow, before a pairing drops
 * under the 4.5:1 that body text needs. The values below are chosen so that every text role meets 4.5:1
 * on every surface and container it can sit on, and outlines meet 3:1 (checked in NightVisionTest).
 *
 * Hue no longer distinguishes anything (an error looks like any other accent, and hierarchy between
 * text levels has to come from size and weight), so states in this app always carry an icon or a label.
 */
val NightVisionScheme: ColorScheme = ColorScheme(
    // Fills that carry text: at or near full red, with black on top.
    primary = red(0xFF), onPrimary = Color.Black,
    secondary = red(0xF0), onSecondary = Color.Black,
    tertiary = red(0xF8), onTertiary = Color.Black,
    error = red(0xFF), onError = Color.Black,
    inverseSurface = red(0xFF), inverseOnSurface = Color.Black, inversePrimary = red(0x20),
    primaryFixed = red(0xFF), primaryFixedDim = red(0xF0), onPrimaryFixed = Color.Black, onPrimaryFixedVariant = Color.Black,
    secondaryFixed = red(0xF8), secondaryFixedDim = red(0xF0), onSecondaryFixed = Color.Black, onSecondaryFixedVariant = Color.Black,
    tertiaryFixed = red(0xFF), tertiaryFixedDim = red(0xF0), onTertiaryFixed = Color.Black, onTertiaryFixedVariant = Color.Black,
    // Backgrounds: the panel is off.
    background = Color.Black, onBackground = red(0xFF),
    surface = Color.Black, onSurface = red(0xFF),
    surfaceDim = Color.Black, surfaceContainerLowest = Color.Black,
    // Containers: a ladder of faint glows, capped so full-red text stays readable on the brightest one.
    surfaceContainerLow = red(0x12),
    surfaceContainer = red(0x18),
    surfaceContainerHigh = red(0x1E),
    surfaceContainerHighest = red(0x24),
    surfaceBright = red(0x28),
    surfaceVariant = red(0x24), onSurfaceVariant = red(0xF8),
    primaryContainer = red(0x28), onPrimaryContainer = red(0xFF),
    secondaryContainer = red(0x20), onSecondaryContainer = red(0xFF),
    tertiaryContainer = red(0x24), onTertiaryContainer = red(0xFF),
    errorContainer = red(0x28), onErrorContainer = red(0xFF),
    surfaceTint = red(0xFF),
    outline = red(0xC8), outlineVariant = red(0x50),
    scrim = Color.Black,
)

/** L* of pure red (255, 0, 0): the brightest this mode can get. */
private const val RED_MAX_LSTAR = 53.24

/**
 * The pure red whose lightness stands in for [argb]'s: black stays black, white becomes full red and
 * everything in between keeps its order. Alpha is preserved; green and blue are always zero.
 */
fun nightRedArgb(argb: Int): Int {
    val tone = Hct.fromInt(argb or 0xFF000000.toInt()).tone
    val lstar = min(1.0, tone / 100.0) * RED_MAX_LSTAR
    // CIE L* -> relative luminance Y, then the red channel that alone produces Y (Y = 0.2126 * R_linear).
    val y = if (lstar > 8.0) ((lstar + 16.0) / 116.0).pow(3.0) else lstar / 903.3
    val linear = min(1.0, y / 0.2126)
    val encoded = if (linear <= 0.0031308) linear * 12.92 else 1.055 * linear.pow(1.0 / 2.4) - 0.055
    val red = (encoded * 255.0).roundToInt().coerceIn(0, 255)
    return (argb and 0xFF000000.toInt()) or (red shl 16)
}

fun Color.toNightRed(): Color = Color(nightRedArgb(toArgb()))

/**
 * Red passes through unchanged; green and blue are replaced by their luminance, moved into the red
 * channel. Scheme colours (already pure red) are untouched, while a white star label or a full-colour
 * nebula photo turns into the red image of the same brightness.
 */
val NightVisionMatrix = ColorMatrix(
    floatArrayOf(
        1f, 0.7152f, 0.0722f, 0f, 0f,
        0f, 0f, 0f, 0f, 0f,
        0f, 0f, 0f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    )
)

/**
 * Safety net for night vision: filters everything drawn inside this node to red. Put it on the root of
 * each window (the activity content, and the content of every sheet and dialog). The GL sky applies the
 * same matrix in its final shader pass.
 */
fun Modifier.nightVisionFilter(enabled: Boolean): Modifier =
    if (!enabled) this else graphicsLayer { colorFilter = ColorFilter.colorMatrix(NightVisionMatrix) }
