package dev.vis.cosmos.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import dev.vis.cosmos.R
import dev.vis.cosmos.domain.model.FontEdges
import dev.vis.cosmos.domain.model.ReadingFont
import androidx.compose.ui.text.font.FontStyle as TextFontStyle
import dev.vis.cosmos.domain.model.FontStyle as AppFontStyle

/**
 * The 30-style Material 3 Expressive type scale (15 baseline + 15 emphasized) on the variable
 * Google Sans Flex, plus the [TelemetryType] numerals used in data tiles.
 *
 * Every style gets its own font instance whose optical size (opsz) matches the style's font size, so a
 * 57 sp display line uses the fine display cut and an 11 sp label the sturdier text cut.
 *
 *  - Baseline styles carry information: regular width, the weight the M3 token asks for.
 *  - Emphasized styles carry the moment (the selected body, the countdown that just hit zero): the M3
 *    token already asks for a heavier weight; here they are also set [EMPHASIS_WIDTH] wider.
 *  - [AppFontStyle] moves the whole scale: CHUNKY is wide and one weight step heavier, TALL is condensed
 *    and slightly larger.  [FontEdges] drives the ROND axis.
 *  - A [ReadingFont] (Lexend, OpenDyslexic) replaces the face everywhere, numerals included.
 */
object CosmosType {
    /** Extra width (wdth axis units) of emphasized styles over their baseline partner. */
    private const val EMPHASIS_WIDTH = 10

    private data class FlexKey(val opsz: Int, val wdth: Int, val rond: Int, val shift: Int)
    private data class Key(val style: AppFontStyle, val edges: FontEdges, val reading: ReadingFont)

    private val families = HashMap<FlexKey, FontFamily>()
    private val typographies = HashMap<Key, Typography>()
    private val telemetries = HashMap<Key, TelemetryType>()

    private val weights = (100..900 step 100).toList()

    private fun flexFamily(key: FlexKey): FontFamily = synchronized(families) {
        families.getOrPut(key) {
            FontFamily(
                weights.flatMap { w ->
                    listOf(TextFontStyle.Normal, TextFontStyle.Italic).map { style ->
                        Font(
                            R.font.google_sans_flex,
                            weight = FontWeight(w),
                            style = style,
                            variationSettings = FontVariation.Settings(
                                FontVariation.Setting("wght", (w + key.shift).coerceIn(1, 1000).toFloat()),
                                FontVariation.Setting("wdth", key.wdth.toFloat()),
                                FontVariation.Setting("ROND", key.rond.toFloat()),
                                FontVariation.Setting("opsz", key.opsz.toFloat()),
                                FontVariation.Setting("slnt", if (style == TextFontStyle.Italic) -10f else 0f),
                            ),
                        )
                    }
                }
            )
        }
    }

    private val lexend: FontFamily by lazy {
        FontFamily(weights.map { w ->
            Font(R.font.lexend, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
        })
    }

    private val openDyslexic: FontFamily by lazy {
        FontFamily(
            Font(R.font.open_dyslexic_regular, FontWeight.Normal),
            Font(R.font.open_dyslexic_bold, FontWeight.Bold),
        )
    }

    private fun width(style: AppFontStyle, display: Boolean): Int = when (style) {
        AppFontStyle.DEFAULT -> 100
        AppFontStyle.CHUNKY -> if (display) 118 else 125
        AppFontStyle.TALL -> 76
    }

    fun typography(style: AppFontStyle, edges: FontEdges, reading: ReadingFont): Typography = synchronized(typographies) {
        typographies.getOrPut(Key(style, edges, reading)) { buildTypography(style, edges, reading) }
    }

    fun telemetry(style: AppFontStyle, edges: FontEdges, reading: ReadingFont): TelemetryType = synchronized(telemetries) {
        telemetries.getOrPut(Key(style, edges, reading)) { buildTelemetry(style, edges, reading) }
    }

    private fun buildTypography(style: AppFontStyle, edges: FontEdges, reading: ReadingFont): Typography {
        val base = Typography()
        return when (reading) {
            ReadingFont.LEXEND -> base.map { s, _ -> s.copy(fontFamily = lexend) }
            ReadingFont.OPEN_DYSLEXIC -> base.map { s, _ ->
                // OpenDyslexic is wide with tall ascenders: a touch smaller and more line height.
                s.copy(
                    fontFamily = openDyslexic,
                    fontSize = s.fontSize * 0.92f,
                    lineHeight = if (s.lineHeight.isSpecified) s.lineHeight * 1.05f else s.lineHeight,
                    letterSpacing = 0.sp,
                )
            }
            ReadingFont.NONE -> {
                val rond = if (edges == FontEdges.ROUNDED) 100 else 0
                val scale = if (style == AppFontStyle.TALL) 1.04f else 1f
                base.map { s, emphasized ->
                    val size = s.fontSize.value
                    val display = size >= 36f
                    val key = FlexKey(
                        opsz = (size * scale).toInt().coerceIn(6, 144),
                        wdth = width(style, display) + if (emphasized) EMPHASIS_WIDTH else 0,
                        rond = rond,
                        shift = if (style == AppFontStyle.CHUNKY) 100 else 0,
                    )
                    s.copy(
                        fontFamily = flexFamily(key),
                        fontSize = s.fontSize * scale,
                        lineHeight = if (s.lineHeight.isSpecified && style == AppFontStyle.TALL) s.lineHeight * 1.08f else s.lineHeight,
                        letterSpacing = if (style == AppFontStyle.CHUNKY && display) s.letterSpacing.tighten() else s.letterSpacing,
                    )
                }
            }
        }
    }

    private fun buildTelemetry(style: AppFontStyle, edges: FontEdges, reading: ReadingFont): TelemetryType {
        val rond = if (edges == FontEdges.ROUNDED) 100 else 0
        // Numerals are always at least "chunky": they are the loudest thing on a tile.
        val wdth = if (style == AppFontStyle.TALL) 84 else 125

        fun numeral(size: Int, weight: Int): TextStyle {
            val family = when (reading) {
                ReadingFont.LEXEND -> lexend
                ReadingFont.OPEN_DYSLEXIC -> openDyslexic
                ReadingFont.NONE -> flexFamily(FlexKey(opsz = size.coerceIn(6, 144), wdth = wdth, rond = rond, shift = 0))
            }
            val scale = if (reading == ReadingFont.OPEN_DYSLEXIC) 0.86f else 1f
            return TextStyle(
                fontFamily = family,
                fontWeight = FontWeight(weight),
                fontSize = (size * scale).sp,
                lineHeight = (size * scale * 1.04f).sp,
                letterSpacing = if (reading == ReadingFont.NONE) (-size / 64f).sp else 0.sp,
                // Tabular figures: a ticking distance or countdown must not jiggle sideways.
                fontFeatureSettings = "tnum",
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
            )
        }

        val unitBase = typography(style, edges, reading).titleMediumEmphasized
        return TelemetryType(
            hero = numeral(88, 800),
            large = numeral(56, 800),
            medium = numeral(40, 750),
            small = numeral(28, 700),
            unit = unitBase.copy(fontFeatureSettings = "tnum"),
            label = typography(style, edges, reading).labelLargeEmphasized,
        )
    }

    private fun TextUnit.tighten(): TextUnit = if (isSpecified) (value - 0.5f).sp else this

    /** Rebuilds all 30 styles; [f] is told whether the style is one of the 15 emphasized ones. */
    private inline fun Typography.map(f: (TextStyle, emphasized: Boolean) -> TextStyle) = Typography(
        displayLarge = f(displayLarge, false), displayMedium = f(displayMedium, false), displaySmall = f(displaySmall, false),
        headlineLarge = f(headlineLarge, false), headlineMedium = f(headlineMedium, false), headlineSmall = f(headlineSmall, false),
        titleLarge = f(titleLarge, false), titleMedium = f(titleMedium, false), titleSmall = f(titleSmall, false),
        bodyLarge = f(bodyLarge, false), bodyMedium = f(bodyMedium, false), bodySmall = f(bodySmall, false),
        labelLarge = f(labelLarge, false), labelMedium = f(labelMedium, false), labelSmall = f(labelSmall, false),
        displayLargeEmphasized = f(displayLargeEmphasized, true), displayMediumEmphasized = f(displayMediumEmphasized, true),
        displaySmallEmphasized = f(displaySmallEmphasized, true),
        headlineLargeEmphasized = f(headlineLargeEmphasized, true), headlineMediumEmphasized = f(headlineMediumEmphasized, true),
        headlineSmallEmphasized = f(headlineSmallEmphasized, true),
        titleLargeEmphasized = f(titleLargeEmphasized, true), titleMediumEmphasized = f(titleMediumEmphasized, true),
        titleSmallEmphasized = f(titleSmallEmphasized, true),
        bodyLargeEmphasized = f(bodyLargeEmphasized, true), bodyMediumEmphasized = f(bodyMediumEmphasized, true),
        bodySmallEmphasized = f(bodySmallEmphasized, true),
        labelLargeEmphasized = f(labelLargeEmphasized, true), labelMediumEmphasized = f(labelMediumEmphasized, true),
        labelSmallEmphasized = f(labelSmallEmphasized, true),
    )
}

/**
 * Big, chunky, tabular numerals for telemetry tiles (altitude, distance, magnitude, illumination).
 * They sit outside the 30-style scale on purpose: a tile's number is a graphic, sized to its container.
 */
@Immutable
data class TelemetryType(
    /** The one number a whole sheet is about, e.g. the Moon's illumination. */
    val hero: TextStyle,
    /** The number of a wide tile. */
    val large: TextStyle,
    /** The number of a standard half-width tile. */
    val medium: TextStyle,
    /** The number of a compact tile or a widget cell. */
    val small: TextStyle,
    /** The unit that trails a number ("km", "°", "%"). */
    val unit: TextStyle,
    /** The caption above a number ("Altitude"). */
    val label: TextStyle,
)

/** The 15 baseline styles followed by their 15 emphasized partners (string resource of the name, style), for specimens and tests. */
fun Typography.namedStyles(): List<Pair<Int, TextStyle>> = listOf(
    R.string.theme_x_type_display_large to displayLarge,
    R.string.theme_x_type_display_medium to displayMedium,
    R.string.theme_x_type_display_small to displaySmall,
    R.string.theme_x_type_headline_large to headlineLarge,
    R.string.theme_x_type_headline_medium to headlineMedium,
    R.string.theme_x_type_headline_small to headlineSmall,
    R.string.theme_x_type_title_large to titleLarge,
    R.string.theme_x_type_title_medium to titleMedium,
    R.string.theme_x_type_title_small to titleSmall,
    R.string.theme_x_type_body_large to bodyLarge,
    R.string.theme_x_type_body_medium to bodyMedium,
    R.string.theme_x_type_body_small to bodySmall,
    R.string.theme_x_type_label_large to labelLarge,
    R.string.theme_x_type_label_medium to labelMedium,
    R.string.theme_x_type_label_small to labelSmall,
    R.string.theme_x_type_display_large_emphasized to displayLargeEmphasized,
    R.string.theme_x_type_display_medium_emphasized to displayMediumEmphasized,
    R.string.theme_x_type_display_small_emphasized to displaySmallEmphasized,
    R.string.theme_x_type_headline_large_emphasized to headlineLargeEmphasized,
    R.string.theme_x_type_headline_medium_emphasized to headlineMediumEmphasized,
    R.string.theme_x_type_headline_small_emphasized to headlineSmallEmphasized,
    R.string.theme_x_type_title_large_emphasized to titleLargeEmphasized,
    R.string.theme_x_type_title_medium_emphasized to titleMediumEmphasized,
    R.string.theme_x_type_title_small_emphasized to titleSmallEmphasized,
    R.string.theme_x_type_body_large_emphasized to bodyLargeEmphasized,
    R.string.theme_x_type_body_medium_emphasized to bodyMediumEmphasized,
    R.string.theme_x_type_body_small_emphasized to bodySmallEmphasized,
    R.string.theme_x_type_label_large_emphasized to labelLargeEmphasized,
    R.string.theme_x_type_label_medium_emphasized to labelMediumEmphasized,
    R.string.theme_x_type_label_small_emphasized to labelSmallEmphasized,
)
