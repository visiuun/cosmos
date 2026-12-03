package dev.vis.cosmos.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.vis.cosmos.R
import dev.vis.cosmos.ui.theme.CosmosTheme
import dev.vis.cosmos.ui.theme.StatefulSymbol
import dev.vis.cosmos.ui.theme.SymbolGlyph

/** Space screens leave at the bottom so their own controls and last items stay clear of the floating pill. */
val LocalBottomInset = compositionLocalOf { 0.dp }

/** Where the user is, for screens and sheets that need it. */
val LocalObserver = compositionLocalOf { dev.vis.cosmos.astro.Observer(51.4779, -0.0015) }

/** Opens app settings from any screen's top bar. */
val LocalOpenSettings = compositionLocalOf<() -> Unit> { {} }

/** Height of the pill itself (without its outer margin). */
val PillNavHeight: Dp = 64.dp

data class PillNavItem(val label: String, val icon: SymbolGlyph, val selected: Boolean, val onClick: () -> Unit)

/**
 * Floating pill navigator: a rounded capsule that hovers over the content. The selected destination grows
 * into a filled pill with its label; the others stay as icons. Width and colour changes use spring motion.
 */
@Composable
fun PillNav(items: List<PillNavItem>, modifier: Modifier = Modifier) {
    val night = CosmosTheme.environment.nightVision
    Surface(
        modifier = modifier.height(PillNavHeight),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (night) 1f else 0.94f),
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shadowElevation = 8.dp,
        tonalElevation = 3.dp,
    ) {
        Row(
            Modifier.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items.forEach { PillNavButton(it) }
        }
    }
}

@Composable
private fun PillNavButton(item: PillNavItem) {
    val spatial = MaterialTheme.motionScheme.fastSpatialSpec<IntSize>()
    val haptics = CosmosTheme.haptics
    val bg by animateColorAsState(
        if (item.selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        MaterialTheme.motionScheme.defaultEffectsSpec(), label = "pillBg",
    )
    val fg by animateColorAsState(
        if (item.selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        MaterialTheme.motionScheme.defaultEffectsSpec(), label = "pillFg",
    )
    Surface(
        onClick = {
            if (!item.selected) haptics.tick()
            item.onClick()
        },
        shape = CircleShape,
        color = bg,
        contentColor = fg,
        modifier = Modifier.height(48.dp).semantics {
            role = Role.Tab
            selected = item.selected
        },
    ) {
        Row(
            Modifier.padding(horizontal = if (item.selected) 18.dp else 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatefulSymbol(item.icon, active = item.selected, contentDescription = item.label, tint = fg)
            AnimatedVisibility(
                visible = item.selected,
                enter = expandHorizontally(spatial) + fadeIn(),
                exit = shrinkHorizontally(spatial) + fadeOut(),
            ) {
                Row {
                    Spacer(Modifier.width(8.dp))
                    Text(item.label, style = MaterialTheme.typography.labelLargeEmphasized, maxLines = 1)
                }
            }
        }
    }
}

/** Round settings button for the top-right corner of the full-screen views. */
@Composable
fun SettingsButton(modifier: Modifier = Modifier) {
    val open = LocalOpenSettings.current
    Surface(
        onClick = open,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.padding(start = 8.dp).size(52.dp),
    ) {
        androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
            dev.vis.cosmos.ui.theme.Symbol(dev.vis.cosmos.ui.theme.Symbols.Settings, contentDescription = stringResource(R.string.comp_settings))
        }
    }
}
