package dev.vis.cosmos.ui.appearance

import android.os.Build
import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.rememberSliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.Morph
import com.materialkolor.hct.Hct
import dev.vis.cosmos.R
import dev.vis.cosmos.domain.model.AppearanceSettings
import dev.vis.cosmos.domain.model.CelestialAccent
import dev.vis.cosmos.domain.model.ColorSource
import dev.vis.cosmos.domain.model.ContrastLevel
import dev.vis.cosmos.domain.model.CosmicPalette
import dev.vis.cosmos.domain.model.FontEdges
import dev.vis.cosmos.domain.model.FontStyle
import dev.vis.cosmos.domain.model.MotionPreference
import dev.vis.cosmos.domain.model.PaletteStyle
import dev.vis.cosmos.domain.model.ReadingFont
import dev.vis.cosmos.domain.model.ThemeMode
import dev.vis.cosmos.domain.net.DataSent
import dev.vis.cosmos.domain.net.OpenEndpoint
import dev.vis.cosmos.ui.components.ButtonGroupChoice
import dev.vis.cosmos.ui.components.ConnectedChoice
import dev.vis.cosmos.ui.components.ControlLabel
import dev.vis.cosmos.ui.components.CosmicLoadingIndicator
import dev.vis.cosmos.ui.components.LoadingKind
import dev.vis.cosmos.ui.components.MoonPhaseBadge
import dev.vis.cosmos.ui.components.SwitchTile
import dev.vis.cosmos.ui.components.TargetPill
import dev.vis.cosmos.ui.components.TelemetrySize
import dev.vis.cosmos.ui.components.TelemetryTile
import dev.vis.cosmos.ui.components.TileCard
import dev.vis.cosmos.ui.components.TileRow
import dev.vis.cosmos.ui.components.TileTone
import dev.vis.cosmos.ui.format.formatClock
import dev.vis.cosmos.ui.theme.CelestialShapes
import dev.vis.cosmos.ui.theme.CornerTokens
import dev.vis.cosmos.ui.theme.CosmosShape
import dev.vis.cosmos.ui.theme.CosmosTheme
import dev.vis.cosmos.ui.theme.Spacing
import dev.vis.cosmos.ui.theme.StatefulSymbol
import dev.vis.cosmos.ui.theme.Symbol
import dev.vis.cosmos.ui.theme.SymbolGlyph
import dev.vis.cosmos.ui.theme.Symbols
import dev.vis.cosmos.ui.theme.TileTokens
import dev.vis.cosmos.ui.theme.Tint
import dev.vis.cosmos.ui.theme.morphBackground
import dev.vis.cosmos.ui.theme.namedStyles
import dev.vis.cosmos.ui.theme.rememberMorph
import dev.vis.cosmos.ui.theme.rememberSystemReduceMotion
import dev.vis.cosmos.ui.theme.tint
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.time.LocalTime
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt

// ---- Labels -----------------------------------------------------------------------------------------------

@get:StringRes
internal val CelestialAccent.label: Int
    get() = when (this) {
        CelestialAccent.DEEP_SKY -> R.string.accent_deep_sky
        CelestialAccent.SUN -> R.string.accent_sun
        CelestialAccent.MERCURY -> R.string.accent_mercury
        CelestialAccent.VENUS -> R.string.accent_venus
        CelestialAccent.EARTH -> R.string.accent_earth
        CelestialAccent.MOON -> R.string.accent_moon
        CelestialAccent.MARS -> R.string.accent_mars
        CelestialAccent.JUPITER -> R.string.accent_jupiter
        CelestialAccent.SATURN -> R.string.accent_saturn
        CelestialAccent.URANUS -> R.string.accent_uranus
        CelestialAccent.NEPTUNE -> R.string.accent_neptune
        CelestialAccent.PLUTO -> R.string.accent_pluto
        CelestialAccent.SATELLITE -> R.string.accent_satellite
        CelestialAccent.AURORA -> R.string.accent_aurora
    }

@get:StringRes
internal val CosmicPalette.label: Int
    get() = when (this) {
        CosmicPalette.DEEP_FIELD -> R.string.palette_deep_field
        CosmicPalette.NEBULA -> R.string.palette_nebula
        CosmicPalette.AURORA -> R.string.palette_aurora
        CosmicPalette.SOLAR_FLARE -> R.string.palette_solar_flare
        CosmicPalette.RED_DWARF -> R.string.palette_red_dwarf
        CosmicPalette.ICE_GIANT -> R.string.palette_ice_giant
        CosmicPalette.PALE_BLUE_DOT -> R.string.palette_pale_blue_dot
        CosmicPalette.EVENT_HORIZON -> R.string.palette_event_horizon
    }

// ---- Preview ----------------------------------------------------------------------------------------------

/** Position in the lunar month, 0 = new, 0.5 = full, to the lit fraction of the disc. */
private fun illuminationAt(phase: Float): Float = ((1.0 - cos(2.0 * PI * phase)) / 2.0).toFloat()

@StringRes
private fun phaseName(phase: Float): Int = when {
    phase < 0.02f || phase > 0.98f -> R.string.phase_new
    phase < 0.23f -> R.string.phase_waxing_crescent
    phase < 0.27f -> R.string.phase_first_quarter
    phase < 0.48f -> R.string.phase_waxing_gibbous
    phase < 0.52f -> R.string.phase_full
    phase < 0.73f -> R.string.phase_waning_gibbous
    phase < 0.77f -> R.string.phase_last_quarter
    else -> R.string.phase_waning_crescent
}

/**
 * A telemetry sheet in miniature, the way one will open for any body: badge, plain-language summary and
 * nested tiles with chunky numerals. The numbers are fixed samples; only the Moon's phase is interactive.
 */
@Composable
internal fun SpecimenSection(accent: CelestialAccent, modifier: Modifier = Modifier) {
    var phase by rememberSaveable { mutableFloatStateOf(0.345f) }
    val isMoon = accent == CelestialAccent.MOON
    val illumination = illuminationAt(phase)
    val percent = (illumination * 100f).roundToInt()
    val phaseLabel = stringResource(phaseName(phase))
    val haptics = CosmosTheme.haptics
    val integers = remember { NumberFormat.getIntegerInstance() }
    val decimals = remember { NumberFormat.getNumberInstance().apply { minimumFractionDigits = 1; maximumFractionDigits = 1 } }
    val context = LocalContext.current
    val setTime = remember(context) { formatClock(LocalTime.of(4, 12), DateFormat.is24HourFormat(context)) }

    TileCard(modifier = modifier) {
        Row(
            modifier = Modifier.padding(Spacing.Small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isMoon) {
                MoonPhaseBadge(
                    illumination = illumination,
                    waxing = phase < 0.5f,
                    contentDescription = pluralStringResource(R.plurals.specimen_phase_spoken, percent, phaseLabel, percent),
                    size = 76.dp,
                )
            } else {
                BodyBadge(accent, size = 76.dp)
            }
            Spacer(Modifier.width(Spacing.Large))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(accent.label),
                    style = MaterialTheme.typography.headlineMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (isMoon) phaseLabel else stringResource(R.string.specimen_sample),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        Text(
            stringResource(if (isMoon) R.string.specimen_summary else R.string.specimen_summary_generic),
            modifier = Modifier.padding(start = Spacing.Small, end = Spacing.Small, bottom = Spacing.Medium),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TileRow {
            if (isMoon) {
                TelemetryTile(
                    label = stringResource(R.string.tile_illumination),
                    value = integers.format(percent),
                    unit = stringResource(R.string.unit_percent),
                    icon = Symbols.Brightness2,
                    size = TelemetrySize.LARGE,
                    tone = TileTone.PRIMARY,
                    modifier = Modifier.weight(1f),
                )
            } else {
                TelemetryTile(
                    label = stringResource(R.string.tile_sets),
                    value = setTime.digits,
                    unit = setTime.period,
                    icon = Symbols.WbTwilight,
                    size = TelemetrySize.LARGE,
                    tone = TileTone.PRIMARY,
                    modifier = Modifier.weight(1f),
                )
            }
            TelemetryTile(
                label = stringResource(R.string.tile_altitude),
                value = integers.format(47),
                unit = stringResource(R.string.unit_degrees),
                supporting = stringResource(R.string.tile_altitude_supporting),
                icon = Symbols.Height,
                size = TelemetrySize.LARGE,
                modifier = Modifier.weight(1f),
            )
        }
        TileRow {
            TelemetryTile(
                label = stringResource(R.string.tile_distance),
                value = integers.format(384_400),
                unit = stringResource(R.string.unit_km),
                icon = Symbols.Straighten,
                modifier = Modifier.weight(1.35f),
            )
            TelemetryTile(
                label = stringResource(R.string.tile_magnitude),
                // U+2212, the real minus sign: same width as the tabular digits next to it.
                value = "−" + decimals.format(12.6),
                icon = Symbols.Flare,
                tone = TileTone.TERTIARY,
                spoken = stringResource(R.string.spoken_magnitude),
                modifier = Modifier.weight(1f),
            )
        }
        if (isMoon) {
            ControlLabel(stringResource(R.string.specimen_phase))
            val description = pluralStringResource(R.plurals.specimen_phase_spoken, percent, phaseLabel, percent)
            val slider = rememberSliderState(value = phase)
            Slider(
                state = slider,
                onValueChange = {
                    // One tick per day of the lunar month.
                    if ((it * 28).toInt() != (phase * 28).toInt()) haptics.tick()
                    slider.value = it
                    phase = it
                },
                modifier = Modifier
                    .padding(horizontal = Spacing.Small)
                    .semantics { stateDescription = description },
            )
        }
    }
}

/** The body's library shape on its own colour, turning slowly: the generic counterpart of the Moon badge. */
@Composable
private fun BodyBadge(accent: CelestialAccent, size: Dp) {
    val environment = CosmosTheme.environment
    val shape = CelestialShapes.of(accent)
    val morph = rememberMorph(CosmosShape.CIRCLE, shape)
    val progress by animateFloatAsState(1f, CosmosTheme.motion.morph(), label = "bodyBadge")
    val color = environment.tinted(accent.tint.seedColor)
    Box(
        Modifier
            .size(size)
            .clearAndSetSemantics { }
            .morphBackground(morph, color) { progress }
    )
}

@Composable
internal fun LoadingSection(modifier: Modifier = Modifier) {
    TileCard(modifier = modifier, title = stringResource(R.string.loading_title), icon = Symbols.Sync) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.Small),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CosmicLoadingIndicator(LoadingKind.EPHEMERIS, stringResource(R.string.loading_ephemeris))
            CosmicLoadingIndicator(LoadingKind.ORBIT_SYNC, stringResource(R.string.loading_orbits), contained = true)
            CosmicLoadingIndicator(LoadingKind.CATALOG, stringResource(R.string.loading_catalog))
        }
        val orbits = stringResource(R.string.loading_orbits)
        LinearWavyProgressIndicator(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.Small, vertical = Spacing.Medium)
                .semantics { contentDescription = orbits },
        )
    }
}

// ---- Accent -----------------------------------------------------------------------------------------------

@Composable
internal fun AccentSection(accent: CelestialAccent, onAccentChange: (CelestialAccent) -> Unit, modifier: Modifier = Modifier) {
    TileCard(modifier = modifier, title = stringResource(R.string.accent_title), icon = Symbols.TravelExplore) {
        Text(
            stringResource(R.string.accent_supporting),
            modifier = Modifier.padding(start = Spacing.Small, end = Spacing.Small, bottom = Spacing.Small),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.Small),
            verticalArrangement = Arrangement.spacedBy(Spacing.Small),
        ) {
            CelestialAccent.entries.forEach { option ->
                TargetPill(
                    label = stringResource(option.label),
                    accent = option,
                    selected = option == accent,
                    onClick = { onAccentChange(option) },
                )
            }
        }
    }
}

// ---- Theme ------------------------------------------------------------------------------------------------

@Composable
internal fun ThemeSection(
    settings: AppearanceSettings,
    onUpdate: ((AppearanceSettings) -> AppearanceSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    TileCard(modifier = modifier, title = stringResource(R.string.theme_title), icon = Symbols.BrightnessMedium) {
        ConnectedChoice(
            options = ThemeMode.entries,
            selected = settings.theme,
            onSelect = { mode -> onUpdate { it.copy(theme = mode) } },
            label = {
                stringResource(
                    when (it) {
                        ThemeMode.SYSTEM -> R.string.theme_system
                        ThemeMode.LIGHT -> R.string.theme_light
                        ThemeMode.DARK -> R.string.theme_dark
                    }
                )
            },
            icon = {
                when (it) {
                    ThemeMode.SYSTEM -> Symbols.Routine
                    ThemeMode.LIGHT -> Symbols.LightMode
                    ThemeMode.DARK -> Symbols.DarkMode
                }
            },
            modifier = Modifier.padding(bottom = Spacing.Small),
        )
        SwitchTile(
            title = stringResource(R.string.oled_title),
            supporting = stringResource(R.string.oled_supporting),
            checked = settings.oled,
            onCheckedChange = { on -> onUpdate { it.copy(oled = on) } },
            icon = Symbols.Contrast,
            enabled = !settings.nightVision,
        )
        SwitchTile(
            title = stringResource(R.string.night_vision_title),
            supporting = stringResource(R.string.night_vision_supporting),
            checked = settings.nightVision,
            onCheckedChange = { on -> onUpdate { it.copy(nightVision = on) } },
            icon = Symbols.NightSightAuto,
        )
    }
}

// ---- Colour -----------------------------------------------------------------------------------------------

@Composable
internal fun ColorSection(
    settings: AppearanceSettings,
    onUpdate: ((AppearanceSettings) -> AppearanceSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = CosmosTheme.haptics
    TileCard(modifier = modifier, title = stringResource(R.string.color_title), icon = Symbols.Palette) {
        if (settings.nightVision) Note(stringResource(R.string.color_night_vision_note))

        ConnectedChoice(
            options = ColorSource.entries,
            selected = settings.colorSource,
            onSelect = { source -> onUpdate { it.copy(colorSource = source) } },
            label = {
                stringResource(
                    when (it) {
                        ColorSource.CELESTIAL -> R.string.color_source_celestial
                        ColorSource.MATERIAL_YOU -> R.string.color_source_material_you
                        ColorSource.PALETTE -> R.string.color_source_palette
                        ColorSource.CUSTOM -> R.string.color_source_custom
                    }
                )
            },
        )
        if (settings.colorSource == ColorSource.MATERIAL_YOU && Build.VERSION.SDK_INT < 31) {
            Note(stringResource(R.string.color_source_material_you_unavailable))
        }

        AnimatedVisibility(
            visible = settings.colorSource == ColorSource.PALETTE,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(top = Spacing.Medium).selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.Small),
                verticalArrangement = Arrangement.spacedBy(Spacing.Small),
            ) {
                CosmicPalette.entries.forEach { palette ->
                    PaletteChip(
                        label = stringResource(palette.label),
                        tint = palette.tint,
                        selected = palette == settings.palette,
                        onClick = {
                            haptics.tick()
                            onUpdate { it.copy(palette = palette) }
                        },
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = settings.colorSource == ColorSource.CUSTOM,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column {
                ControlLabel(stringResource(R.string.custom_hue))
                // The slider owns the hue while it is on screen: converting a seed back to a hue is lossy
                // (not every hue reaches chroma 64 at tone 50), which would make the thumb jitter.
                // 70 steps between 0 and 355 are 5 degree detents: enough resolution for a hue, and each
                // one is a haptic tick.
                val slider = rememberSliderState((Hct.fromInt(settings.customSeed).hue / 5.0).roundToInt() * 5f, 70, 0f..355f)
                Slider(
                    state = slider,
                    onValueChange = { h ->
                        val snapped = (h / 5f).roundToInt() * 5
                        if (snapped != slider.value.roundToInt()) {
                            haptics.tick()
                            onUpdate { it.copy(customSeed = Hct.from(snapped.toDouble(), 64.0, 50.0).toInt()) }
                        }
                        slider.value = h
                    },
                    modifier = Modifier.padding(horizontal = Spacing.Small),
                )
            }
        }

        ControlLabel(stringResource(R.string.palette_style_title))
        // A standard (unconnected) button group: neighbours give way as the pressed button widens.
        ButtonGroupChoice(
            options = PaletteStyle.entries,
            selected = settings.paletteStyle,
            onSelect = { style -> onUpdate { it.copy(paletteStyle = style) } },
            label = {
                stringResource(
                    when (it) {
                        PaletteStyle.BALANCED -> R.string.palette_style_balanced
                        PaletteStyle.VIBRANT -> R.string.palette_style_vibrant
                        PaletteStyle.EXPRESSIVE -> R.string.palette_style_expressive
                    }
                )
            },
        )

        ControlLabel(stringResource(R.string.contrast_title))
        ConnectedChoice(
            options = ContrastLevel.entries,
            selected = settings.contrast,
            onSelect = { level -> onUpdate { it.copy(contrast = level) } },
            label = {
                stringResource(
                    when (it) {
                        ContrastLevel.STANDARD -> R.string.contrast_standard
                        ContrastLevel.MEDIUM -> R.string.contrast_medium
                        ContrastLevel.HIGH -> R.string.contrast_high
                    }
                )
            },
        )

        Spacer(Modifier.height(Spacing.Medium))
        TileRow {
            val scheme = MaterialTheme.colorScheme
            RoleSwatch(stringResource(R.string.role_primary), scheme.primary, scheme.onPrimary, scheme.primaryContainer, Modifier.weight(1f))
            RoleSwatch(stringResource(R.string.role_secondary), scheme.secondary, scheme.onSecondary, scheme.secondaryContainer, Modifier.weight(1f))
            RoleSwatch(stringResource(R.string.role_tertiary), scheme.tertiary, scheme.onTertiary, scheme.tertiaryContainer, Modifier.weight(1f))
        }
    }
}

@Composable
private fun Note(text: String) {
    Row(
        modifier = Modifier.padding(horizontal = Spacing.Small, vertical = Spacing.Small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Symbol(Symbols.Info, contentDescription = null, size = 18.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(Spacing.Small))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A role's fill with its container underneath: enough to see a palette's identity at a glance. */
@Composable
private fun RoleSwatch(label: String, fill: Color, onFill: Color, container: Color, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, shape = RoundedCornerShape(TileTokens.TileRadius), color = container) {
        Column {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(TileTokens.TileRadius),
                color = fill,
                contentColor = onFill,
            ) {
                Text(
                    label,
                    modifier = Modifier.padding(horizontal = Spacing.Medium, vertical = Spacing.Large),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    maxLines = 1,
                    softWrap = false,
                    autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 14.sp, stepSize = 0.5.sp),
                )
            }
            Spacer(Modifier.height(Spacing.XLarge))
        }
    }
}

@Composable
private fun PaletteChip(label: String, tint: Tint, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val environment = CosmosTheme.environment
    val seed = environment.tinted(tint.seedColor)
    val accent = environment.tinted(tint.accentColor)
    Surface(
        modifier = Modifier
            .clip(CircleShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        shape = CircleShape,
        color = if (selected) scheme.secondaryContainer else scheme.surfaceContainerHighest,
        contentColor = if (selected) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
    ) {
        Row(
            modifier = Modifier.padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(28.dp).drawBehind {
                    drawCircle(seed)
                    // The accent takes the lower-right third, like a terminator across a disc.
                    drawArc(accent, startAngle = -30f, sweepAngle = 150f, useCenter = false, size = Size(size.width, size.height))
                }
            )
            Spacer(Modifier.width(10.dp))
            Text(
                label,
                style = if (selected) MaterialTheme.typography.labelLargeEmphasized else MaterialTheme.typography.labelLarge,
                maxLines = 1,
            )
        }
    }
}

// ---- Typography -------------------------------------------------------------------------------------------

@Composable
internal fun TypeSection(
    settings: AppearanceSettings,
    onUpdate: ((AppearanceSettings) -> AppearanceSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showScale by rememberSaveable { mutableStateOf(false) }
    val flex = settings.readingFont == ReadingFont.NONE
    TileCard(modifier = modifier, title = stringResource(R.string.type_title), icon = Symbols.TextFields) {
        ControlLabel(stringResource(R.string.reading_font_title), Modifier.padding(top = 0.dp))
        ConnectedChoice(
            options = ReadingFont.entries,
            selected = settings.readingFont,
            onSelect = { font -> onUpdate { it.copy(readingFont = font) } },
            label = {
                stringResource(
                    when (it) {
                        ReadingFont.NONE -> R.string.reading_font_none
                        ReadingFont.LEXEND -> R.string.reading_font_lexend
                        ReadingFont.OPEN_DYSLEXIC -> R.string.reading_font_open_dyslexic
                    }
                )
            },
        )
        // Letter shape and corners are axes of Google Sans Flex; the reading fonts do not have them.
        AnimatedVisibility(visible = flex, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column {
                ControlLabel(stringResource(R.string.font_style_title))
                ConnectedChoice(
                    options = FontStyle.entries,
                    selected = settings.fontStyle,
                    onSelect = { style -> onUpdate { it.copy(fontStyle = style) } },
                    label = {
                        stringResource(
                            when (it) {
                                FontStyle.DEFAULT -> R.string.font_style_default
                                FontStyle.CHUNKY -> R.string.font_style_chunky
                                FontStyle.TALL -> R.string.font_style_tall
                            }
                        )
                    },
                )
                ControlLabel(stringResource(R.string.font_edges_title))
                ConnectedChoice(
                    options = FontEdges.entries,
                    selected = settings.fontEdges,
                    onSelect = { edges -> onUpdate { it.copy(fontEdges = edges) } },
                    label = {
                        stringResource(
                            when (it) {
                                FontEdges.SHARP -> R.string.font_edges_sharp
                                FontEdges.ROUNDED -> R.string.font_edges_rounded
                            }
                        )
                    },
                )
            }
        }

        TextButton(onClick = { showScale = !showScale }, modifier = Modifier.padding(top = Spacing.Small)) {
            StatefulSymbol(Symbols.FormatSize, active = showScale, contentDescription = null, size = 20.dp)
            Spacer(Modifier.width(Spacing.Small))
            Text(stringResource(if (showScale) R.string.type_scale_hide else R.string.type_scale_show))
        }
        AnimatedVisibility(visible = showScale, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            val sample = stringResource(R.string.type_scale_sample)
            Column(
                modifier = Modifier.padding(horizontal = Spacing.Small),
                verticalArrangement = Arrangement.spacedBy(Spacing.Medium),
            ) {
                MaterialTheme.typography.namedStyles().forEach { (name, style) ->
                    Column {
                        Text(stringResource(name), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(sample, style = style, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
                    }
                }
            }
        }
    }
}

// ---- Shape ------------------------------------------------------------------------------------------------

@Composable
internal fun ShapeSection(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val motion = CosmosTheme.motion
    val haptics = CosmosTheme.haptics
    val scope = rememberCoroutineScope()
    var from by rememberSaveable { mutableStateOf(CosmosShape.COOKIE_9) }
    var to by rememberSaveable { mutableStateOf(CosmosShape.COOKIE_9) }
    val morph = remember(from, to) { Morph(from.polygon, to.polygon) }
    val progress = remember { Animatable(1f) }

    TileCard(modifier = modifier, title = stringResource(R.string.shape_title), icon = Symbols.Shapes) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.Small).padding(bottom = Spacing.Medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(96.dp)
                    .clearAndSetSemantics { }
                    .morphBackground(morph, scheme.primary) { progress.value }
            )
            Spacer(Modifier.width(Spacing.Large))
            Column {
                Text(stringResource(to.label), style = MaterialTheme.typography.titleLargeEmphasized, color = scheme.onSurface)
                Text(stringResource(R.string.shape_supporting), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.Small, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(Spacing.Small),
        ) {
            CosmosShape.entries.forEach { shape ->
                val selected = shape == to
                val shapeName = stringResource(shape.label)
                Box(
                    Modifier
                        .size(48.dp)
                        .selectable(
                            selected = selected,
                            role = Role.RadioButton,
                            interactionSource = null,
                            indication = null,
                            onClick = {
                                if (shape == to) return@selectable
                                haptics.tick()
                                // Undispatched: the snap and the new pair land in the same frame, so the
                                // preview never flashes the wrong shape before the morph starts.
                                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                    progress.snapTo(0f)
                                    from = to
                                    to = shape
                                    progress.animateTo(1f, motion.morph())
                                }
                            },
                        )
                        .semantics { contentDescription = shapeName }
                        .background(if (selected) scheme.primary else scheme.primary.copy(alpha = 0.24f), shape.polygon.toShape())
                )
            }
        }

        ControlLabel(stringResource(R.string.shape_corners))
        val corners = listOf(
            CornerTokens.ExtraSmall, CornerTokens.Small, CornerTokens.Medium, CornerTokens.Large,
            CornerTokens.LargeIncreased, CornerTokens.ExtraLarge, CornerTokens.ExtraLargeIncreased, CornerTokens.ExtraExtraLarge,
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.Small),
            verticalArrangement = Arrangement.spacedBy(Spacing.Small),
        ) {
            corners.forEach { radius ->
                // Only the top-start corner is rounded, so 48 dp stays readable on a 64 dp swatch.
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .background(scheme.secondaryContainer, RoundedCornerShape(topStart = radius, topEnd = 4.dp, bottomEnd = 4.dp, bottomStart = 4.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        radius.value.roundToInt().toString(),
                        style = CosmosTheme.telemetry.small.copy(fontSize = MaterialTheme.typography.titleLarge.fontSize),
                        color = scheme.onSecondaryContainer,
                    )
                }
            }
        }
    }
}

// ---- Motion and feel --------------------------------------------------------------------------------------

@Composable
internal fun MotionSection(
    settings: AppearanceSettings,
    onUpdate: ((AppearanceSettings) -> AppearanceSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    TileCard(modifier = modifier, title = stringResource(R.string.motion_title), icon = Symbols.Animation) {
        ConnectedChoice(
            options = MotionPreference.entries,
            selected = settings.motion,
            onSelect = { preference -> onUpdate { it.copy(motion = preference) } },
            label = {
                stringResource(
                    when (it) {
                        MotionPreference.SYSTEM -> R.string.motion_system
                        MotionPreference.FULL -> R.string.motion_full
                        MotionPreference.REDUCED -> R.string.motion_reduced
                    }
                )
            },
        )
        if (settings.motion == MotionPreference.SYSTEM && rememberSystemReduceMotion()) {
            Note(stringResource(R.string.motion_system_reduced_note))
        }
        Spacer(Modifier.height(Spacing.Small))
        SwitchTile(
            title = stringResource(R.string.haptics_title),
            supporting = stringResource(R.string.haptics_supporting),
            checked = settings.haptics,
            onCheckedChange = { on -> onUpdate { it.copy(haptics = on) } },
            icon = Symbols.Vibration,
        )
        TargetLockDemo()
        SymbolsDemo()
    }
}

/** The guidance ring's lock-on, in isolation: the spring and the haptic that will mark an aligned target. */
@Composable
private fun TargetLockDemo() {
    val scheme = MaterialTheme.colorScheme
    val motion = CosmosTheme.motion
    val haptics = CosmosTheme.haptics
    val scope = rememberCoroutineScope()
    val ring = remember { Animatable(1f) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(TileTokens.TileRadius),
        color = scheme.surfaceContainerHighest,
    ) {
        Row(
            modifier = Modifier.padding(TileTokens.TilePadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val ringColor = scheme.primary
            val dotColor = scheme.tertiary
            Box(
                Modifier
                    .size(72.dp)
                    .clearAndSetSemantics { }
                    .drawBehind {
                        drawCircle(dotColor, radius = 5.dp.toPx())
                        drawCircle(dotColor.copy(alpha = 0.25f), radius = 11.dp.toPx())
                    }
                    .graphicsLayer {
                        scaleX = ring.value
                        scaleY = ring.value
                        // Far out the ring is faint; it becomes solid as it closes in.
                        alpha = (1.9f - ring.value).coerceIn(0.25f, 1f)
                    }
                    .drawBehind {
                        val stroke = 3.dp.toPx()
                        drawCircle(ringColor, radius = 22.dp.toPx(), style = Stroke(stroke))
                        // Four ticks, like a reticle.
                        val inner = 26.dp.toPx()
                        val outer = 32.dp.toPx()
                        val c = center
                        drawLine(ringColor, Offset(c.x, c.y - inner), Offset(c.x, c.y - outer), stroke)
                        drawLine(ringColor, Offset(c.x, c.y + inner), Offset(c.x, c.y + outer), stroke)
                        drawLine(ringColor, Offset(c.x - inner, c.y), Offset(c.x - outer, c.y), stroke)
                        drawLine(ringColor, Offset(c.x + inner, c.y), Offset(c.x + outer, c.y), stroke)
                    }
            )
            Spacer(Modifier.width(Spacing.Large))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.motion_lock_demo), style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
                Text(
                    stringResource(R.string.motion_lock_demo_supporting),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                FilledTonalButton(
                    onClick = {
                        scope.launch {
                            ring.snapTo(1.6f)
                            haptics.lock()
                            ring.animateTo(1f, motion.targetLock())
                        }
                    },
                    modifier = Modifier.padding(top = Spacing.Small),
                ) {
                    Symbol(Symbols.CenterFocusStrong, contentDescription = null, size = 20.dp)
                    Spacer(Modifier.width(Spacing.Small))
                    Text(stringResource(R.string.motion_lock_demo_action))
                }
            }
        }
    }
}

@Composable
private fun SymbolsDemo() {
    val items: List<Pair<SymbolGlyph, Int>> = listOf(
        Symbols.Planet to R.string.symbol_planet,
        Symbols.SatelliteAlt to R.string.symbol_satellite,
        Symbols.Explore to R.string.symbol_explore,
        Symbols.Layers to R.string.symbol_layers,
        Symbols.Star to R.string.symbol_star,
        Symbols.Schedule to R.string.symbol_schedule,
    )
    var active by rememberSaveable { mutableIntStateOf(0) }
    val haptics = CosmosTheme.haptics
    ControlLabel(stringResource(R.string.symbols_title))
    Text(
        stringResource(R.string.symbols_supporting),
        modifier = Modifier.padding(horizontal = Spacing.Small),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = Spacing.XSmall),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        items.forEachIndexed { index, (glyph, label) ->
            val checked = active == index
            IconToggleButton(
                checked = checked,
                onCheckedChange = {
                    haptics.tick()
                    active = if (checked) -1 else index
                },
            ) {
                StatefulSymbol(glyph, active = checked, contentDescription = stringResource(label), size = 28.dp)
            }
        }
    }
}

// ---- Privacy and network ----------------------------------------------------------------------------------

@Composable
internal fun PrivacySection(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    TileCard(modifier = modifier, title = stringResource(R.string.privacy_title), icon = Symbols.Shield) {
        Text(
            stringResource(R.string.privacy_supporting),
            modifier = Modifier.padding(start = Spacing.Small, end = Spacing.Small, bottom = Spacing.Medium),
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
        )
        OpenEndpoint.entries.filter { it.isDataSource || it == OpenEndpoint.GITHUB_API }.forEach { endpoint ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(TileTokens.TileRadius),
                color = scheme.surfaceContainerHighest,
            ) {
                Column(Modifier.padding(TileTokens.TilePadding)) {
                    Text(if (endpoint == OpenEndpoint.GITHUB_API) "github.com" else endpoint.host, style = MaterialTheme.typography.titleMediumEmphasized, color = scheme.onSurface)
                    Text(
                        stringResource(
                            when (endpoint) {
                                OpenEndpoint.CELESTRAK -> R.string.endpoint_celestrak
                                OpenEndpoint.OPEN_METEO -> R.string.endpoint_open_meteo
                                OpenEndpoint.NOAA_SWPC -> R.string.endpoint_noaa_swpc
                                OpenEndpoint.NOMINATIM -> R.string.endpoint_nominatim
                                else -> R.string.endpoint_github
                            }
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(Spacing.Small))
                    val coarse = endpoint.sends == DataSent.COARSE_LOCATION
                    EndpointFact(
                        if (coarse) Symbols.LocationOn else Symbols.Lock,
                        stringResource(if (coarse) R.string.endpoint_sends_coarse_location else R.string.endpoint_sends_nothing),
                    )
                    val minutes = endpoint.minRefreshMinutes
                    EndpointFact(
                        Symbols.Update,
                        when {
                            minutes == 0 -> stringResource(R.string.privacy_x_refresh_on_demand)
                            minutes >= 24 * 60 -> (minutes / (24 * 60)).let { pluralStringResource(R.plurals.endpoint_refresh_days, it, it) }
                            minutes >= 60 -> stringResource(R.string.endpoint_refresh_hours, minutes / 60)
                            else -> stringResource(R.string.endpoint_refresh_minutes, minutes)
                        },
                    )
                    EndpointFact(Symbols.Policy, endpoint.licenseLabel())
                }
            }
        }
    }
}

@Composable
private fun EndpointFact(icon: SymbolGlyph, text: String) {
    Row(modifier = Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Symbol(icon, contentDescription = null, size = 16.dp, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(Spacing.Small))
        Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** The endpoint's licence or terms in the UI language; plain licence names (CC BY 4.0) stay as they are. */
@Composable
private fun OpenEndpoint.licenseLabel(): String = when (this) {
    OpenEndpoint.CELESTRAK -> stringResource(R.string.privacy_x_license_celestrak)
    OpenEndpoint.NOAA_SWPC -> stringResource(R.string.privacy_x_license_us_public_domain)
    OpenEndpoint.NOMINATIM -> stringResource(R.string.privacy_x_license_osm)
    OpenEndpoint.GITHUB_API, OpenEndpoint.GITHUB_DOWNLOAD, OpenEndpoint.GITHUB_ASSETS, OpenEndpoint.GITHUB_ASSETS_LEGACY ->
        stringResource(R.string.privacy_x_license_github)
    OpenEndpoint.OPEN_METEO -> license
}
