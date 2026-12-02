package dev.vis.cosmos.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

class NightVisionTest {
    private fun channel(v: Int): Double {
        val c = v / 255.0
        return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    /** WCAG 2 relative luminance. */
    private fun luminance(c: Color): Double {
        val argb = c.toArgb()
        return 0.2126 * channel(argb shr 16 and 0xFF) + 0.7152 * channel(argb shr 8 and 0xFF) + 0.0722 * channel(argb and 0xFF)
    }

    private fun contrast(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    @Test
    fun everyRoleEmitsRedLightOnly() {
        var roles = 0
        NightVisionScheme.mapRoles { c ->
            val argb = c.toArgb()
            assertEquals("green in ${Integer.toHexString(argb)}", 0, argb shr 8 and 0xFF)
            assertEquals("blue in ${Integer.toHexString(argb)}", 0, argb and 0xFF)
            roles++
            c
        }
        assertEquals(48, roles)
    }

    @Test
    fun textMeetsAaOnEverySurfaceAndContainer() {
        val s = NightVisionScheme
        val surfaces = listOf(
            s.background, s.surface, s.surfaceDim, s.surfaceBright, s.surfaceContainerLowest, s.surfaceContainerLow,
            s.surfaceContainer, s.surfaceContainerHigh, s.surfaceContainerHighest, s.surfaceVariant,
        )
        for (surface in surfaces) {
            assertTrue("onSurface on $surface", contrast(s.onSurface, surface) >= 4.5)
            assertTrue("onSurfaceVariant on $surface", contrast(s.onSurfaceVariant, surface) >= 4.5)
            assertTrue("primary on $surface", contrast(s.primary, surface) >= 4.5)
        }
        val pairs = listOf(
            s.onPrimary to s.primary, s.onSecondary to s.secondary, s.onTertiary to s.tertiary, s.onError to s.error,
            s.onPrimaryContainer to s.primaryContainer, s.onSecondaryContainer to s.secondaryContainer,
            s.onTertiaryContainer to s.tertiaryContainer, s.onErrorContainer to s.errorContainer,
            s.inverseOnSurface to s.inverseSurface, s.inversePrimary to s.inverseSurface,
            s.onPrimaryFixed to s.primaryFixed, s.onPrimaryFixed to s.primaryFixedDim,
            s.onSecondaryFixed to s.secondaryFixed, s.onSecondaryFixed to s.secondaryFixedDim,
            s.onTertiaryFixed to s.tertiaryFixed, s.onTertiaryFixed to s.tertiaryFixedDim,
            s.onPrimaryFixedVariant to s.primaryFixedDim, s.onSecondaryFixedVariant to s.secondaryFixedDim,
            s.onTertiaryFixedVariant to s.tertiaryFixedDim,
        )
        for ((on, fill) in pairs) {
            assertTrue("$on on $fill is ${contrast(on, fill)}", contrast(on, fill) >= 4.5)
        }
    }

    @Test
    fun outlinesMeetThreeToOne() {
        val s = NightVisionScheme
        for (surface in listOf(s.surface, s.surfaceContainerHighest, s.surfaceBright, s.primaryContainer)) {
            assertTrue("outline on $surface is ${contrast(s.outline, surface)}", contrast(s.outline, surface) >= 3.0)
        }
    }

    @Test
    fun arbitraryColoursBecomeRedsThatKeepTheirOrder() {
        assertEquals(0xFF000000.toInt(), nightRedArgb(0xFF000000.toInt()))
        assertEquals(0xFFFF0000.toInt(), nightRedArgb(0xFFFFFFFF.toInt()))

        // Dark grey < sapphire < green < gold < near-white, by lightness.
        val ramp = listOf(0xFF101010, 0xFF1565C0, 0xFF2E9E6B, 0xFFD9A441, 0xFFF2F2F2).map { nightRedArgb(it.toInt()) }
        for (argb in ramp) {
            assertEquals(0, argb shr 8 and 0xFF)
            assertEquals(0, argb and 0xFF)
        }
        assertEquals(ramp, ramp.sortedBy { it shr 16 and 0xFF })
        assertEquals(ramp.size, ramp.toSet().size)
    }

    @Test
    fun alphaSurvivesTheRedMapping() {
        assertEquals(0x80, nightRedArgb(0x80FFFFFF.toInt()) ushr 24)
    }
}
