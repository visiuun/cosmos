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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.vis.cosmos.R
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
            Text(stringResource(R.string.time_machine), style = MaterialTheme.typography.headlineSmallEmphasized)
            Text(
                stringResource(R.string.fmt_day_time, Fmt.date(now), Fmt.clock(context, now)),
                style = CosmosTheme.telemetry.small,
                color = MaterialTheme.colorScheme.primary,
            )
            val diff = now - System.currentTimeMillis()
            Text(
                if (abs(diff) < 60_000) stringResource(R.string.time_now)
                else if (diff > 0) stringResource(R.string.time_in_future, Fmt.duration(diff))
                else stringResource(R.string.time_in_past, Fmt.duration(-diff)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            ControlLabel(stringResource(R.string.time_drag_hint))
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
                Text(stringResource(R.string.time_minus_two_days), style = MaterialTheme.typography.labelSmall)
                Text((if (scrub >= 0) "+" else "−") + stringResource(R.string.fmt_hours_short, Fmt.decimal(abs(scrub).toDouble(), 1)), style = MaterialTheme.typography.labelSmall)
                Text(stringResource(R.string.time_plus_two_days), style = MaterialTheme.typography.labelSmall)
            }

            ControlLabel(stringResource(R.string.time_jump_to))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
                val tonight = today.atTime(22, 0).atZone(zone).toInstant().toEpochMilli()
                Chip(stringResource(R.string.time_now)) { clock.resetToNow(); base = System.currentTimeMillis(); scrub = 0f }
                Chip(stringResource(R.string.time_tonight, Fmt.clock(context, tonight))) { jump(tonight) }
                Chip(stringResource(R.string.time_sunset)) {
                    RiseSet.forBody(Body.SUN, now - 2 * HOUR, observer).set?.let(::jump)
                }
                Chip(stringResource(R.string.time_sunrise)) {
                    RiseSet.forBody(Body.SUN, now, observer).rise?.let(::jump)
                }
                Chip(stringResource(R.string.time_full_moon)) { jump(Ephemeris.nextMoonPhase(now, 0.5)) }
                Chip(stringResource(R.string.time_new_moon)) { jump(Ephemeris.nextMoonPhase(now, 0.0)) }
                Chip(stringResource(R.string.time_minus_hour)) { jump(now - HOUR) }
                Chip(stringResource(R.string.time_plus_hour)) { jump(now + HOUR) }
                Chip(stringResource(R.string.time_minus_day)) { jump(now - DAY) }
                Chip(stringResource(R.string.time_plus_day)) { jump(now + DAY) }
                Chip(stringResource(R.string.time_minus_year)) { jump(now - 365 * DAY - DAY / 4) }
                Chip(stringResource(R.string.time_plus_year)) { jump(now + 365 * DAY + DAY / 4) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { showDate = true }) { Text(stringResource(R.string.time_pick_date)) }
                FilledTonalButton(onClick = { showTime = true }) { Text(stringResource(R.string.time_pick_time)) }
            }

            ControlLabel(stringResource(R.string.time_speed))
            val speeds = listOf(0.0, 1.0, 60.0, 3600.0, 86_400.0)
            ConnectedChoice(
                options = speeds,
                selected = speeds.minByOrNull { abs(it - state.rate) } ?: 1.0,
                onSelect = { r -> clock.setRate(r) },
                label = {
                    stringResource(
                        when (it) {
                            0.0 -> R.string.time_speed_pause
                            1.0 -> R.string.time_speed_real
                            60.0 -> R.string.time_speed_minute
                            3600.0 -> R.string.time_speed_hour
                            else -> R.string.time_speed_day
                        },
                    )
                },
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
                }) { Text(stringResource(R.string.time_go)) }
            },
            dismissButton = { TextButton(onClick = { showDate = false }) { Text(stringResource(R.string.time_cancel)) } },
        ) { DatePicker(picker) }
    }
    if (showTime) {
        val current = Instant.ofEpochMilli(now).atZone(zone)
        val picker = rememberTimePickerState(current.hour, current.minute, android.text.format.DateFormat.is24HourFormat(context))
        AlertDialog(
            onDismissRequest = { showTime = false },
            title = { Text(stringResource(R.string.time_pick_time)) },
            text = { TimeInput(picker) },
            confirmButton = {
                TextButton(onClick = {
                    val d: LocalDate = current.toLocalDate()
                    jump(d.atTime(picker.hour, picker.minute).atZone(zone).toInstant().toEpochMilli())
                    showTime = false
                }) { Text(stringResource(R.string.time_go)) }
            },
            dismissButton = { TextButton(onClick = { showTime = false }) { Text(stringResource(R.string.time_cancel)) } },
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
