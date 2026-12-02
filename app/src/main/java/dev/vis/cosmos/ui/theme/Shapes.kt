package dev.vis.cosmos.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Material 3 Expressive corner-radius scale, including the three steps Expressive added
 * (LargeIncreased, ExtraLargeIncreased, ExtraExtraLarge). Fully round corners use CircleShape.
 */
object CornerTokens {
    val ExtraSmall = 4.dp
    val Small = 8.dp
    val Medium = 12.dp
    val Large = 16.dp
    val LargeIncreased = 20.dp
    val ExtraLarge = 28.dp
    val ExtraLargeIncreased = 32.dp
    val ExtraExtraLarge = 48.dp
}

val CosmosCornerShapes = Shapes(
    extraSmall = RoundedCornerShape(CornerTokens.ExtraSmall),
    small = RoundedCornerShape(CornerTokens.Small),
    medium = RoundedCornerShape(CornerTokens.Medium),
    large = RoundedCornerShape(CornerTokens.Large),
    extraLarge = RoundedCornerShape(CornerTokens.ExtraLarge),
    largeIncreased = RoundedCornerShape(CornerTokens.LargeIncreased),
    extraLargeIncreased = RoundedCornerShape(CornerTokens.ExtraLargeIncreased),
    extraExtraLarge = RoundedCornerShape(CornerTokens.ExtraExtraLarge),
)

/**
 * Spacing and the nested-tile rule.
 *
 * Tiles sit inside cards, cards inside sheets. For the corners to look concentric, an inner radius must
 * equal the outer radius minus the gap between the two edges. The scale is chosen so that rule lands
 * exactly on M3 corner tokens at every level:
 *
 *     sheet 48 (ExtraExtraLarge)  - 16 padding = card 32 (ExtraLargeIncreased)
 *     card  32 (ExtraLargeIncreased) - 12 padding = tile 20 (LargeIncreased)
 *     tile  20 (LargeIncreased)   -  8 padding = chip 12 (Medium)
 */
object Spacing {
    val XXSmall = 2.dp
    val XSmall = 4.dp
    val Small = 8.dp
    val Medium = 12.dp
    val Large = 16.dp
    val XLarge = 24.dp
    val XXLarge = 32.dp

    /** Gap between sibling tiles in a grid. Small, so a group of tiles reads as one object. */
    val TileGap = 4.dp

    /** Side margin of screen content: 16 on phones, 24 from medium width up (M3 layout guidance). */
    fun screenMargin(expanded: Boolean): Dp = if (expanded) 24.dp else 16.dp
}

/** Material 3 window-width breakpoints. Layouts switch on the window, never on the device type. */
object Breakpoints {
    /** From here up: navigation rail instead of a bottom toolbar, wider margins. */
    val Medium = 600.dp

    /** From here up: two panes (list + detail, sky + telemetry). */
    val Expanded = 840.dp

    /** From here up: a permanent side sheet next to two panes. */
    val Large = 1200.dp
}

object TileTokens {
    val SheetRadius = CornerTokens.ExtraExtraLarge
    val SheetPadding = Spacing.Large
    val CardRadius = CornerTokens.ExtraLargeIncreased
    val CardPadding = Spacing.Medium
    val TileRadius = CornerTokens.LargeIncreased
    val TilePadding = Spacing.Large
    val ChipRadius = CornerTokens.Medium

    /** Radius of something inset by [padding] inside a container of radius [outer]. Never below ExtraSmall. */
    fun nestedRadius(outer: Dp, padding: Dp): Dp = (outer - padding).coerceAtLeast(CornerTokens.ExtraSmall)
}
