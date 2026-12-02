package dev.vis.cosmos.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.vis.cosmos.ui.theme.CosmosTheme
import dev.vis.cosmos.ui.theme.Spacing
import dev.vis.cosmos.ui.theme.StatefulSymbol
import dev.vis.cosmos.ui.theme.SymbolGlyph
import dev.vis.cosmos.ui.theme.TileTokens

/**
 * One option of a single-choice group. Unchecked buttons sit on the highest surface container so the
 * group reads as a row of buttons on any card, including on pure black.
 */
@Composable
private fun ChoiceButton(
    text: String,
    checked: Boolean,
    onChoose: () -> Unit,
    modifier: Modifier = Modifier,
    icon: SymbolGlyph? = null,
    shapes: ToggleButtonShapes = ToggleButtonDefaults.shapesFor(ToggleButtonDefaults.MinHeight),
    interactionSource: MutableInteractionSource? = null,
) {
    val haptics = CosmosTheme.haptics
    ToggleButton(
        checked = checked,
        onCheckedChange = {
            if (!checked) {
                haptics.tick()
                onChoose()
            }
        },
        modifier = modifier.semantics { role = Role.RadioButton },
        shapes = shapes,
        colors = ToggleButtonDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        interactionSource = interactionSource,
    ) {
        if (icon != null) {
            StatefulSymbol(icon, active = checked, contentDescription = null, size = 20.dp)
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text,
            maxLines = 1,
            softWrap = false,
            // Shrinks before it clips: the chunky face is wide, and so are some translations.
            autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 14.sp, stepSize = 0.5.sp),
            style = if (checked) MaterialTheme.typography.labelLargeEmphasized else MaterialTheme.typography.labelLarge,
        )
    }
}

/**
 * A single-choice connected button group (the M3 Expressive replacement for segmented buttons): the
 * buttons share one outline, the checked one turns fully round, and the pressed one squares off.
 * Use it for a setting with two to four values.
 */
@Composable
fun <T> ConnectedChoice(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    icon: ((T) -> SymbolGlyph)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        options.forEachIndexed { index, option ->
            ChoiceButton(
                text = label(option),
                checked = option == selected,
                onChoose = { onSelect(option) },
                modifier = Modifier.weight(1f),
                icon = icon?.invoke(option),
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
            )
        }
    }
}

/**
 * A single-choice standard button group: separate buttons that react to each other. The pressed button
 * widens and its neighbours give way, and options that do not fit move into an overflow menu.
 * Use it where the options are destinations or modes rather than values of one setting.
 */
@Composable
fun <T> ButtonGroupChoice(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    icon: ((T) -> SymbolGlyph)? = null,
) {
    ButtonGroup(
        overflowIndicator = { menuState -> ButtonGroupDefaults.OverflowIndicator(menuState) },
        modifier = modifier.fillMaxWidth().selectableGroup(),
    ) {
        options.forEach { option ->
            customItem(
                {
                    val interactions = remember { MutableInteractionSource() }
                    ChoiceButton(
                        text = label(option),
                        checked = option == selected,
                        onChoose = { onSelect(option) },
                        modifier = Modifier.weight(1f).animateWidth(interactions),
                        icon = icon?.invoke(option),
                        interactionSource = interactions,
                    )
                },
                { menuState ->
                    DropdownMenuItem(
                        text = { Text(label(option)) },
                        onClick = {
                            onSelect(option)
                            menuState.dismiss()
                        },
                    )
                },
            )
        }
    }
}

/** A switch with a title and a supporting line, on its own tile. The whole tile toggles. */
@Composable
fun SwitchTile(
    title: String,
    supporting: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    icon: SymbolGlyph? = null,
    enabled: Boolean = true,
) {
    val haptics = CosmosTheme.haptics
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(TileTokens.TileRadius),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Row(
            modifier = Modifier
                .toggleable(
                    value = checked,
                    enabled = enabled,
                    role = Role.Switch,
                    onValueChange = {
                        haptics.toggle(it)
                        onCheckedChange(it)
                    },
                )
                .padding(horizontal = TileTokens.TilePadding, vertical = Spacing.Medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                StatefulSymbol(icon, active = checked, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(Spacing.Medium))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(supporting, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(Spacing.Medium))
            Switch(checked = checked, onCheckedChange = null, enabled = enabled)
        }
    }
}

/** A small caption above a control inside a card. */
@Composable
fun ControlLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier.padding(start = Spacing.Small, top = Spacing.Medium, bottom = Spacing.XSmall),
        style = MaterialTheme.typography.labelLargeEmphasized,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
