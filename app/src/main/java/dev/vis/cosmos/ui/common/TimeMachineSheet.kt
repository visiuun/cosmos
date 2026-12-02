package dev.vis.cosmos.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.vis.cosmos.astro.Body
import dev.vis.cosmos.astro.Ephemeris
import dev.vis.cosmos.astro.Observer
import dev.vis.cosmos.astro.RiseSet
import dev.vis.cosmos.data.SimClock
import dev.vis.cosmos.ui.components.ConnectedChoice
import dev.vis.cosmos.ui.components.ControlLabel
import dev.vis.cosmos.ui.format.Fmt
import dev.vis.cosmos.ui.theme.CosmosTheme
import dev.vis.cosmos.ui.theme.TileTokens
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.abs
import kotlin.math.roundToInt

private const val HOUR = 3600_000L
private const val DAY = 24 * HOUR

/**
 * The time machine in full: a scrubber that travels up to two days either way, one-tap jumps (tonight,
 * sunset, sunrise, next full moon, ±hour/day/year), exact date and time pickers, and playback speed.
 */
@Composable
fun TimeMachineSheet(clock: SimClock, observer: Observer, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val haptics = CosmosTheme.haptics
    val state by clock.state.collectAsState()
    val now = rememberSimTime(clock)
    val zone = ZoneId.systemDefault()
    var base by remember { mutableLongStateOf(clock.now()) }
    var scrub by remember { mutableFloatStateOf(0f) }
    var showDate by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }

    fun jump(t: Long) {
        haptics.confirm()
        clock.setTime(t)
        base = t
        scrub = 0f
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = TileTokens.SheetRadius, topEnd = TileTokens.SheetRadius),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).navigationBarsPadding().padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Time machine", style = MaterialTheme.typography.headlineSmallEmphasized)
            Text(
                Fmt.date(now) + ", " + Fmt.clock(context, now),
                style = CosmosTheme.telemetry.small,
                color = MaterialTheme.colorScheme.primary,
            )
            val diff = now - System.currentTimeMillis()
            Text(
                if (abs(diff) < 60_000) "Now" else if (diff > 0) "${Fmt.duration(diff)} in the future" else "${Fmt.duration(-diff)} in the past",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            ControlLabel("Drag to travel up to two days")
            Slider(
                value = scrub,
                onValueChange = { v ->
                    if ((v * 2).roundToInt() != (scrub * 2).roundToInt()) haptics.tick()
                    scrub = v
                    clock.setRate(0.0)
                    clock.setTime(base + (v * HOUR).toLong())
                },
                valueRange = -48f..48f,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("−2 days", style = MaterialTheme.typography.labelSmall)
                Text("${if (scrub >= 0) "+" else "−"}${Fmt.decimal(abs(scrub).toDouble(), 1)} h", style = MaterialTheme.typography.labelSmall)
                Text("+2 days", style = MaterialTheme.typography.labelSmall)
            }

            ControlLabel("Jump to")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
                Chip("Now") { clock.resetToNow(); base = System.currentTimeMillis(); scrub = 0f }
                Chip("Tonight 22:00") { jump(today.atTime(22, 0).atZone(zone).toInstant().toEpochMilli()) }
                Chip("Sunset") {
                    RiseSet.forBody(Body.SUN, now - 2 * HOUR, observer).set?.let(::jump)
                }
                Chip("Sunrise") {
                    RiseSet.forBody(Body.SUN, now, observer).rise?.let(::jump)
                }
                Chip("Full moon") { jump(Ephemeris.nextMoonPhase(now, 0.5)) }
                Chip("New moon") { jump(Ephemeris.nextMoonPhase(now, 0.0)) }
                Chip("−1 h") { jump(now - HOUR) }
                Chip("+1 h") { jump(now + HOUR) }
                Chip("−1 day") { jump(now - DAY) }
                Chip("+1 day") { jump(now + DAY) }
                Chip("−1 year") { jump(now - 365 * DAY - DAY / 4) }
                Chip("+1 year") { jump(now + 365 * DAY + DAY / 4) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { showDate = true }) { Text("Pick a date") }
                FilledTonalButton(onClick = { showTime = true }) { Text("Pick a time") }
            }

            ControlLabel("Speed")
            val speeds = listOf(0.0, 1.0, 60.0, 3600.0, 86_400.0)
            ConnectedChoice(
                options = speeds,
                selected = speeds.minByOrNull { abs(it - state.rate) } ?: 1.0,
                onSelect = { r -> clock.setRate(r) },
                label = { when (it) { 0.0 -> "Pause"; 1.0 -> "Real"; 60.0 -> "1 min/s"; 3600.0 -> "1 h/s"; else -> "1 day/s" } },
            )
            Spacer(Modifier.width(1.dp))
        }
    }

    if (showDate) {
        val current = Instant.ofEpochMilli(now).atZone(zone)
        val picker = rememberDatePickerState(initialSelectedDateMillis = current.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { showDate = false },
            confirmButton = {
                TextButton(onClick = {
                    picker.selectedDateMillis?.let { utcMidnight ->
                        val date = Instant.ofEpochMilli(utcMidnight).atZone(ZoneOffset.UTC).toLocalDate()
                        jump(date.atTime(current.toLocalTime()).atZone(zone).toInstant().toEpochMilli())
                    }
                    showDate = false
                }) { Text("Go") }
            },
            dismissButton = { TextButton(onClick = { showDate = false }) { Text("Cancel") } },
        ) { DatePicker(picker) }
    }
    if (showTime) {
        val current = Instant.ofEpochMilli(now).atZone(zone)
        val picker = rememberTimePickerState(current.hour, current.minute, android.text.format.DateFormat.is24HourFormat(context))
        AlertDialog(
            onDismissRequest = { showTime = false },
            title = { Text("Pick a time") },
            text = { TimeInput(picker) },
            confirmButton = {
                TextButton(onClick = {
                    val d: LocalDate = current.toLocalDate()
                    jump(d.atTime(picker.hour, picker.minute).atZone(zone).toInstant().toEpochMilli())
                    showTime = false
                }) { Text("Go") }
            },
            dismissButton = { TextButton(onClick = { showTime = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Chip(label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) { Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) }
}
