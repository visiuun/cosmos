package dev.vis.cosmos.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.hct.Hct
import dev.vis.cosmos.domain.model.CelestialAccent
import dev.vis.cosmos.domain.model.CosmicPalette
import dev.vis.cosmos.domain.model.PaletteStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SchemeGenTest {
    private fun hue(c: Color) = Hct.fromInt(c.toArgb()).hue
    private fun chroma(c: Color) = Hct.fromInt(c.toArgb()).chroma
    private fun tone(c: Color) = Hct.fromInt(c.toArgb()).tone
    private fun hueDistance(a: Double, b: Double) = abs(a - b).let { if (it > 180) 360 - it else it }

    private fun scheme(accent: CelestialAccent, dark: Boolean, style: PaletteStyle = PaletteStyle.EXPRESSIVE) =
        SchemeGen.scheme(accent.tint.spec(style, 0.0), dark)

    @Test
    fun everyBodyAndPaletteBuildsInBothThemesAndAllStyles() {
        for (style in PaletteStyle.entries) for (dark in listOf(false, true)) {
            for (accent in CelestialAccent.entries) SchemeGen.scheme(accent.tint.spec(style, 0.0), dark)
            for (palette in CosmicPalette.entries) SchemeGen.scheme(palette.tint.spec(style, 0.0), dark)
        }
    }

    @Test
    fun tertiaryCarriesTheAccentColour() {
        for (accent in CelestialAccent.entries) {
            val accentHue = Hct.fromInt(accent.tint.accent!!).hue
            val tertiary = scheme(accent, dark = true).tertiary
            assertTrue("$accent: accent hue $accentHue, tertiary hue ${hue(tertiary)}", hueDistance(accentHue, hue(tertiary)) < 28.0)
        }
    }

    @Test
    fun earthIsBlueMarsIsRedOrangeSaturnIsGold() {
        val earth = hue(scheme(CelestialAccent.EARTH, true).primary)
        val mars = hue(scheme(CelestialAccent.MARS, true).primary)
        val saturn = hue(scheme(CelestialAccent.SATURN, true).primary)
        assertTrue("earth $earth", earth in 220.0..290.0)
        assertTrue("mars $mars", mars in 15.0..60.0)
        assertTrue("saturn $saturn", saturn in 60.0..105.0)
    }

    @Test
    fun greyBodiesStayGrey() {
        for (accent in listOf(CelestialAccent.MOON, CelestialAccent.MERCURY)) {
            for (style in PaletteStyle.entries) {
                val c = chroma(scheme(accent, true, style).primary)
                assertTrue("$accent $style chroma $c", c < 20.0)
            }
        }
    }

    @Test
    fun bodiesAreToldApartByTheirPrimaryColour() {
        val primaries = CelestialAccent.entries.map { scheme(it, dark = true).primary.toArgb() }
        assertEquals(primaries.size, primaries.toSet().size)
    }

    @Test
    fun higherContrastPushesTextFurtherFromTheSurface() {
        val tint = CelestialAccent.EARTH.tint
        val standard = SchemeGen.scheme(tint.spec(PaletteStyle.BALANCED, 0.0), dark = true)
        val high = SchemeGen.scheme(tint.spec(PaletteStyle.BALANCED, 1.0), dark = true)
        assertNotEquals(standard.onSurfaceVariant, high.onSurfaceVariant)
        assertTrue(tone(high.onSurfaceVariant) > tone(standard.onSurfaceVariant))
    }

    @Test
    fun oledSurfacesArePureBlackAndKeepTheirOrder() {
        val oled = scheme(CelestialAccent.DEEP_SKY, dark = true).toOled()
        assertEquals(Color.Black, oled.surface)
        assertEquals(Color.Black, oled.background)
        val ladder = listOf(oled.surfaceContainerLow, oled.surfaceContainer, oled.surfaceContainerHigh, oled.surfaceContainerHighest)
        assertEquals(ladder, ladder.sortedBy { tone(it) })
    }

    private fun luminance(c: Color): Double {
        fun channel(v: Float): Double = if (v <= 0.04045f) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
        return 0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)
    }

    private fun contrast(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    @Test
    fun textOnContainersStaysReadableInEveryThemeIncludingOled() {
        for (accent in CelestialAccent.entries) for (style in PaletteStyle.entries) {
            val light = scheme(accent, dark = false, style)
            val dark = scheme(accent, dark = true, style)
            val variants = mapOf("light" to light, "dark" to dark.unbrown(), "oled" to dark.toOled().unbrown())
            for ((name, s) in variants) {
                val pairs = listOf(
                    "primaryContainer" to (s.onPrimaryContainer to s.primaryContainer),
                    "secondaryContainer" to (s.onSecondaryContainer to s.secondaryContainer),
                    "tertiaryContainer" to (s.onTertiaryContainer to s.tertiaryContainer),
                    "primary" to (s.onPrimary to s.primary),
                    "surface" to (s.onSurface to s.surface),
                    "surfaceContainerHighest" to (s.onSurface to s.surfaceContainerHighest),
                    "surfaceVariantText" to (s.onSurfaceVariant to s.surfaceContainerHighest),
                )
                for ((role, pair) in pairs) {
                    val ratio = contrast(pair.first, pair.second)
                    assertTrue("$accent $style $name $role is $ratio", ratio >= 4.5)
                }
            }
        }
    }

    @Test
    fun theNestedTileRuleLandsOnCornerTokens() {
        assertEquals(TileTokens.CardRadius, TileTokens.nestedRadius(TileTokens.SheetRadius, TileTokens.SheetPadding))
        assertEquals(TileTokens.TileRadius, TileTokens.nestedRadius(TileTokens.CardRadius, TileTokens.CardPadding))
        assertEquals(TileTokens.ChipRadius, TileTokens.nestedRadius(TileTokens.TileRadius, Spacing.Small))
        assertEquals(CornerTokens.ExtraLargeIncreased, TileTokens.CardRadius)
        assertEquals(CornerTokens.LargeIncreased, TileTokens.TileRadius)
    }

    @Test
    fun theShapeLibraryHasAll35MaterialShapes() {
        assertEquals(35, CosmosShape.entries.size)
        assertEquals(35, CosmosShape.entries.map { it.label }.toSet().size)
    }
}
