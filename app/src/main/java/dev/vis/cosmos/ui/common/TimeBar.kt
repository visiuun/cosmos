package dev.vis.cosmos.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.vis.cosmos.R
import dev.vis.cosmos.data.SimClock
import dev.vis.cosmos.ui.format.Fmt
import dev.vis.cosmos.ui.theme.CosmosTheme
import dev.vis.cosmos.ui.theme.Symbol
import dev.vis.cosmos.ui.theme.Symbols
import kotlinx.coroutines.delay

/** Simulated seconds per real second, from fastest rewind through pause to fastest forward. */
private val RATES = doubleArrayOf(
    -2_629_800.0, -604_800.0, -86_400.0, -21_600.0, -3_600.0, -600.0, -60.0, -10.0, -1.0,
    0.0,
    1.0, 10.0, 60.0, 600.0, 3_600.0, 21_600.0, 86_400.0, 604_800.0, 2_629_800.0,
)

private fun rateIndex(rate: Double): Int {
    var best = 0
    for (i in RATES.indices) if (kotlin.math.abs(RATES[i] - rate) < kotlin.math.abs(RATES[best] - rate)) best = i
    return best
}

/** The current simulated time, refreshed ten times a second. */
@Composable
fun rememberSimTime(clock: SimClock): Long {
    val t by produceState(clock.now(), clock) {
        while (true) {
            value = clock.now()
            delay(100)
        }
    }
    return t
}

/**
 * The time machine: a floating pill with rewind, the simulated date and time (tap to pause or resume),
 * fast-forward, and a "Now" button whenever the view is not showing the present.
 */
@Composable
fun TimeBar(clock: SimClock, modifier: Modifier = Modifier) {
    var sheet by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    if (sheet) TimeMachineSheet(clock, dev.vis.cosmos.ui.components.LocalObserver.current) { sheet = false }
    val state by clock.state.collectAsState()
    val now = rememberSimTime(clock)
    val context = LocalContext.current
    val haptics = CosmosTheme.haptics
    val scheme = MaterialTheme.colorScheme
    val timeText = Fmt.dayAndTime(context, now)
    val description = stringResource(R.string.time_bar_description, timeText, Fmt.rate(state.rate))
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = scheme.surfaceContainerHigh.copy(alpha = 0.92f),
        contentColor = scheme.onSurface,
        shadowElevation = 6.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
            IconButton(onClick = {
                haptics.tick()
                clock.setRate(RATES[(rateIndex(state.rate) - 1).coerceAtLeast(0)])
            }) { Symbol(Symbols.FastRewind, contentDescription = stringResource(R.string.time_slower)) }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .widthIn(min = 132.dp)
                    .clickable {
                        haptics.tick()
                        sheet = true
                    }
                    .semantics { contentDescription = description }
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            ) {
                Text(
                    timeText,
                    style = MaterialTheme.typography.labelLargeEmphasized.copy(fontFeatureSettings = "tnum"),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
                Text(
                    if (state.live) stringResource(R.string.time_live) else Fmt.rate(state.rate),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (state.live) scheme.primary else scheme.tertiary,
                    maxLines = 1,
                )
            }
            IconButton(onClick = {
                haptics.tick()
                clock.setRate(RATES[(rateIndex(state.rate) + 1).coerceAtMost(RATES.lastIndex)])
            }) { Symbol(Symbols.FastForward, contentDescription = stringResource(R.string.time_faster)) }
            AnimatedVisibility(
                visible = !state.live,
                enter = expandHorizontally() + fadeIn(),
                exit = shrinkHorizontally() + fadeOut(),
            ) {
                Row {
                    Spacer(Modifier.width(2.dp))
                    FilledTonalButton(onClick = {
                        haptics.confirm()
                        clock.resetToNow()
                    }) { Text(stringResource(R.string.time_now)) }
                }
            }
        }
    }
}
