package dev.vis.cosmos.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.vis.cosmos.ui.theme.CosmosTheme
import dev.vis.cosmos.ui.theme.Spacing
import dev.vis.cosmos.ui.theme.Symbol
import dev.vis.cosmos.ui.theme.SymbolGlyph
import dev.vis.cosmos.ui.theme.TileTokens

/** Which container colour a tile takes. One emphasized tile per card is plenty. */
enum class TileTone { NEUTRAL, PRIMARY, SECONDARY, TERTIARY }

enum class TelemetrySize { HERO, LARGE, MEDIUM, SMALL }

/**
 * The outer card of a nested-tile group: a 32 dp container whose 12 dp padding makes the 20 dp tiles
 * inside it concentric (see [TileTokens]). Put [TileRow]s and [TelemetryTile]s in [content].
 */
@Composable
fun TileCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    icon: SymbolGlyph? = null,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(TileTokens.CardRadius),
        color = containerColor,
    ) {
        Column(
            modifier = Modifier.padding(TileTokens.CardPadding),
            verticalArrangement = Arrangement.spacedBy(Spacing.TileGap),
        ) {
            if (title != null) {
                Row(
                    modifier = Modifier
                        .padding(start = Spacing.Small, end = Spacing.Small, top = Spacing.XSmall, bottom = Spacing.Small)
                        .semantics { heading() },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (icon != null) {
                        Symbol(icon, contentDescription = null, size = 20.dp, tint = MaterialTheme.colorScheme.primary, fill = 1f)
                        Spacer(Modifier.width(Spacing.Small))
                    }
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            content()
        }
    }
}

/** A row of tiles of equal height, separated by the small tile gap so the group reads as one object. */
@Composable
fun TileRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(Spacing.TileGap),
        content = content,
    )
}

/**
 * One number, loud: a caption, a chunky tabular numeral that shrinks to fit rather than wrapping, an
 * optional unit and an optional supporting line.
 *
 * @param spoken what TalkBack should say instead of "[label] [value] [unit]", for values that read badly
 *   as written ("-12.6" should be "magnitude minus 12.6").
 */
@Composable
fun TelemetryTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    unit: String? = null,
    supporting: String? = null,
    icon: SymbolGlyph? = null,
    size: TelemetrySize = TelemetrySize.MEDIUM,
    tone: TileTone = TileTone.NEUTRAL,
    spoken: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val container = when (tone) {
        TileTone.NEUTRAL -> scheme.surfaceContainerHighest
        TileTone.PRIMARY -> scheme.primaryContainer
        TileTone.SECONDARY -> scheme.secondaryContainer
        TileTone.TERTIARY -> scheme.tertiaryContainer
    }
    val content = when (tone) {
        TileTone.NEUTRAL -> scheme.onSurface
        TileTone.PRIMARY -> scheme.onPrimaryContainer
        TileTone.SECONDARY -> scheme.onSecondaryContainer
        TileTone.TERTIARY -> scheme.onTertiaryContainer
    }
    val telemetry = CosmosTheme.telemetry
    val numeral: TextStyle = when (size) {
        TelemetrySize.HERO -> telemetry.hero
        TelemetrySize.LARGE -> telemetry.large
        TelemetrySize.MEDIUM -> telemetry.medium
        TelemetrySize.SMALL -> telemetry.small
    }
    val description = spoken ?: listOfNotNull(label, value, unit, supporting).joinToString(" ")
    // Symbols ("°", "%") are part of the number and are set with it; words ("km") trail it, smaller.
    val attached = unit != null && unit.none { it.isLetter() }
    val numeralText = if (attached) value + unit else value
    val secondary = when (tone) {
        TileTone.NEUTRAL -> scheme.onSurfaceVariant
        else -> content
    }

    Surface(
        modifier = modifier
            .fillMaxHeight()
            .clearAndSetSemantics { contentDescription = description },
        shape = RoundedCornerShape(TileTokens.TileRadius),
        color = container,
        contentColor = content,
    ) {
        Column(
            modifier = Modifier.padding(TileTokens.TilePadding),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    Symbol(icon, contentDescription = null, size = 18.dp, tint = secondary)
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    label,
                    style = telemetry.label,
                    color = secondary,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    // Long captions ("Illumination", translated labels) shrink before they truncate.
                    autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = telemetry.label.fontSize, stepSize = 0.5.sp),
                )
            }
            Spacer(Modifier.height(Spacing.Medium))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    numeralText,
                    modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
                    style = numeral,
                    maxLines = 1,
                    softWrap = false,
                    autoSize = TextAutoSize.StepBased(
                        minFontSize = (numeral.fontSize.value * 0.45f).sp,
                        maxFontSize = numeral.fontSize,
                        stepSize = 1.sp,
                    ),
                )
                if (unit != null && !attached) {
                    Text(
                        unit,
                        modifier = Modifier.padding(start = 4.dp).alignByBaseline(),
                        style = telemetry.unit,
                        maxLines = 1,
                    )
                }
            }
            if (supporting != null) {
                Text(
                    supporting,
                    modifier = Modifier.padding(top = Spacing.XSmall),
                    style = MaterialTheme.typography.bodySmall,
                    color = secondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
