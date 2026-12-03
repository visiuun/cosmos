package dev.vis.cosmos.ui.settings

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.vis.cosmos.R
import dev.vis.cosmos.data.alerts.AlertChannel
import dev.vis.cosmos.data.alerts.Alerts
import dev.vis.cosmos.data.update.Updater
import dev.vis.cosmos.domain.model.AppearanceSettings
import dev.vis.cosmos.domain.model.ColorSource
import dev.vis.cosmos.domain.model.CosmicPalette
import dev.vis.cosmos.domain.model.FontStyle
import dev.vis.cosmos.domain.model.MotionPreference
import dev.vis.cosmos.domain.model.ReadingFont
import dev.vis.cosmos.domain.model.ThemeMode
import dev.vis.cosmos.ui.AppViewModel
import dev.vis.cosmos.ui.DataSection
import dev.vis.cosmos.ui.UpdatesCard
import dev.vis.cosmos.ui.appearance.PrivacySection
import dev.vis.cosmos.ui.appearance.label
import dev.vis.cosmos.ui.components.ConnectedChoice
import dev.vis.cosmos.ui.components.ControlLabel
import dev.vis.cosmos.ui.components.SwitchTile
import dev.vis.cosmos.ui.components.TileCard
import dev.vis.cosmos.ui.theme.CosmosTheme
import dev.vis.cosmos.ui.theme.Spacing
import dev.vis.cosmos.ui.theme.Symbol
import dev.vis.cosmos.ui.theme.Symbols
import dev.vis.cosmos.ui.theme.TileTokens

/** App settings: notifications first, then appearance, location and data, updates, privacy and about. */
@Composable
fun SettingsScreen(vm: AppViewModel, onBack: () -> Unit) {
    val settings by vm.appearance.collectAsStateWithLifecycle()
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                subtitle = { Text(stringResource(R.string.settings_subtitle_version, Updater.currentVersion)) },
                navigationIcon = { IconButton(onClick = onBack) { Symbol(Symbols.ArrowBack, contentDescription = stringResource(R.string.settings_back)) } },
                scrollBehavior = scroll,
            )
        },
    ) { insets ->
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = insets.calculateTopPadding() + 8.dp, bottom = insets.calculateBottomPadding() + 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize(),
        ) {
            val column = Modifier.fillMaxWidth().widthIn(max = 640.dp)
            item("alerts") { NotificationsCard(vm, column) }
            item("look") { AppearanceCard(settings, vm::updateAppearance, column) }
            if (Build.VERSION.SDK_INT >= 33) item("language") { LanguageCard(column) }
            item("data") { DataSection(vm, column) }
            item("updates") { UpdatesCard(vm, column) }
            item("privacy") { PrivacySection(column) }
            item("about") { AboutCard(column) }
        }
    }
}

@Composable
private fun NotificationsCard(vm: AppViewModel, modifier: Modifier) {
    val context = LocalContext.current
    val repo = vm.container.alerts
    val s by repo.settings.collectAsStateWithLifecycle()
    var granted by remember { mutableStateOf(repo.permissionGranted()) }
    var sent by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    fun ensure() {
        if (!granted && Build.VERSION.SDK_INT >= 33) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    val testTitle = stringResource(R.string.settings_test_notification_title)
    val testText = stringResource(R.string.settings_test_notification_text)
    TileCard(modifier, title = stringResource(R.string.settings_notifications_title), icon = Symbols.Notifications) {
        Text(
            stringResource(R.string.settings_notifications_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
        if (!granted && Build.VERSION.SDK_INT >= 33 && s.any) {
            Button(onClick = { ensure() }, modifier = Modifier.padding(8.dp)) { Text(stringResource(R.string.settings_notifications_allow)) }
        }
        SwitchTile(stringResource(R.string.settings_alert_passes_title), stringResource(R.string.settings_alert_passes_summary), s.passes,
            { on -> ensure(); repo.update { it.copy(passes = on) } }, icon = Symbols.SatelliteAlt)
        if (s.passes) {
            SwitchTile(stringResource(R.string.settings_alert_bright_title), stringResource(R.string.settings_alert_bright_summary), s.brightSatellites,
                { on -> repo.update { it.copy(brightSatellites = on) } }, icon = Symbols.Flare)
            ControlLabel(stringResource(R.string.settings_alert_lead_title))
            ConnectedChoice(
                options = listOf(5, 10, 15, 30),
                selected = s.passLeadMinutes,
                onSelect = { m -> repo.update { it.copy(passLeadMinutes = m) } },
                label = { stringResource(R.string.settings_alert_lead_minutes, it) },
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }
        SwitchTile(stringResource(R.string.settings_alert_meteors_title), stringResource(R.string.settings_alert_meteors_summary), s.meteors,
            { on -> ensure(); repo.update { it.copy(meteors = on) } }, icon = Symbols.AutoAwesome)
        SwitchTile(stringResource(R.string.settings_alert_planets_title), stringResource(R.string.settings_alert_planets_summary), s.planets,
            { on -> ensure(); repo.update { it.copy(planets = on) } }, icon = Symbols.Planet)
        SwitchTile(stringResource(R.string.settings_alert_planet_events_title), stringResource(R.string.settings_alert_planet_events_summary), s.planetEvents,
            { on -> ensure(); repo.update { it.copy(planetEvents = on) } }, icon = Symbols.Orbit)
        SwitchTile(stringResource(R.string.settings_alert_aurora_title), stringResource(R.string.settings_alert_aurora_summary), s.aurora,
            { on -> ensure(); repo.update { it.copy(aurora = on) } }, icon = Symbols.Bolt)
        SwitchTile(stringResource(R.string.settings_alert_moon_title), stringResource(R.string.settings_alert_moon_summary), s.moon,
            { on -> ensure(); repo.update { it.copy(moon = on) } }, icon = Symbols.Brightness2)
        SwitchTile(stringResource(R.string.settings_alert_dark_sky_title), stringResource(R.string.settings_alert_dark_sky_summary), s.darkSky,
            { on -> ensure(); repo.update { it.copy(darkSky = on) } }, icon = Symbols.DarkMode)
        SwitchTile(stringResource(R.string.settings_alert_clear_sky_title), stringResource(R.string.settings_alert_clear_sky_summary), s.clearSky,
            { on -> ensure(); repo.update { it.copy(clearSky = on) } }, icon = Symbols.PartlyCloudyNight)
        Column(Modifier.padding(4.dp)) {
            FilledTonalButton(onClick = {
                ensure()
                Alerts.post(context, AlertChannel.PASSES, testTitle, testText, 1)
                sent = true
            }) { Text(stringResource(R.string.settings_test_notification)) }
            if (sent && !repo.permissionGranted()) {
                Text(stringResource(R.string.settings_notifications_blocked), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable
private fun AppearanceCard(settings: AppearanceSettings, onUpdate: ((AppearanceSettings) -> AppearanceSettings) -> Unit, modifier: Modifier) {
    val haptics = CosmosTheme.haptics
    TileCard(modifier, title = stringResource(R.string.appearance_title), icon = Symbols.Palette) {
        ConnectedChoice(
            options = ThemeMode.entries, selected = settings.theme, onSelect = { m -> onUpdate { it.copy(theme = m) } },
            label = { stringResource(when (it) { ThemeMode.SYSTEM -> R.string.theme_system; ThemeMode.LIGHT -> R.string.theme_light; ThemeMode.DARK -> R.string.theme_dark }) },
            icon = { when (it) { ThemeMode.SYSTEM -> Symbols.Routine; ThemeMode.LIGHT -> Symbols.LightMode; ThemeMode.DARK -> Symbols.DarkMode } },
            modifier = Modifier.padding(bottom = 8.dp),
        )
        SwitchTile(stringResource(R.string.oled_title), stringResource(R.string.oled_supporting), settings.oled, { on -> onUpdate { it.copy(oled = on) } }, icon = Symbols.Contrast, enabled = !settings.nightVision)
        SwitchTile(stringResource(R.string.night_vision_title), stringResource(R.string.settings_night_vision_summary), settings.nightVision,
            { on -> onUpdate { it.copy(nightVision = on) } }, icon = Symbols.NightSightAuto)
        ControlLabel(stringResource(R.string.settings_colours_label))
        ConnectedChoice(
            options = listOf(ColorSource.CELESTIAL, ColorSource.MATERIAL_YOU, ColorSource.PALETTE),
            selected = if (settings.colorSource == ColorSource.CUSTOM) ColorSource.PALETTE else settings.colorSource,
            onSelect = { c -> onUpdate { it.copy(colorSource = c) } },
            label = { stringResource(when (it) { ColorSource.CELESTIAL -> R.string.settings_color_follow_sky; ColorSource.MATERIAL_YOU -> R.string.settings_color_wallpaper; else -> R.string.settings_color_fixed }) },
        )
        Text(
            stringResource(
                when (settings.colorSource) {
                    ColorSource.CELESTIAL -> R.string.settings_color_follow_sky_summary
                    ColorSource.MATERIAL_YOU -> R.string.settings_color_wallpaper_summary
                    else -> R.string.settings_color_fixed_summary
                }
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(8.dp),
        )
        if (settings.colorSource == ColorSource.PALETTE || settings.colorSource == ColorSource.CUSTOM) {
            ConnectedChoice(
                options = listOf(CosmicPalette.DEEP_FIELD, CosmicPalette.NEBULA, CosmicPalette.AURORA, CosmicPalette.SOLAR_FLARE),
                selected = settings.palette,
                onSelect = { p -> haptics.tick(); onUpdate { it.copy(palette = p, colorSource = ColorSource.PALETTE) } },
                label = { stringResource(it.label) },
            )
        }
        ControlLabel(stringResource(R.string.settings_text_label))
        ConnectedChoice(
            options = ReadingFont.entries, selected = settings.readingFont, onSelect = { f -> onUpdate { it.copy(readingFont = f) } },
            label = { stringResource(when (it) { ReadingFont.NONE -> R.string.reading_font_none; ReadingFont.LEXEND -> R.string.reading_font_lexend; ReadingFont.OPEN_DYSLEXIC -> R.string.reading_font_open_dyslexic }) },
        )
        if (settings.readingFont == ReadingFont.NONE) {
            ConnectedChoice(
                options = FontStyle.entries, selected = settings.fontStyle, onSelect = { f -> onUpdate { it.copy(fontStyle = f) } },
                label = { stringResource(when (it) { FontStyle.DEFAULT -> R.string.font_style_default; FontStyle.CHUNKY -> R.string.font_style_chunky; FontStyle.TALL -> R.string.font_style_tall }) },
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        ControlLabel(stringResource(R.string.settings_motion_label))
        ConnectedChoice(
            options = MotionPreference.entries, selected = settings.motion, onSelect = { m -> onUpdate { it.copy(motion = m) } },
            label = { stringResource(when (it) { MotionPreference.SYSTEM -> R.string.motion_system; MotionPreference.FULL -> R.string.motion_full; MotionPreference.REDUCED -> R.string.motion_reduced }) },
        )
        SwitchTile(stringResource(R.string.haptics_title), stringResource(R.string.settings_haptics_summary), settings.haptics, { on -> onUpdate { it.copy(haptics = on) } }, icon = Symbols.Vibration)
    }
}

@Composable
private fun AboutCard(modifier: Modifier) {
    val context = LocalContext.current
    TileCard(modifier, title = stringResource(R.string.settings_about_title), icon = Symbols.Info) {
        Text(
            stringResource(R.string.settings_about_body, Updater.currentVersion),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(8.dp),
        )
        FilledTonalButton(
            onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Updater.REPO_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
            modifier = Modifier.padding(8.dp),
        ) {
            Symbol(Symbols.Code, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.settings_about_source))
        }
    }
}

/**
 * Opens Android's per-app language screen (Android 13+), which lists the languages the app ships
 * (generated from res/ by the build). The subtitle shows the language the app is using now.
 */
@RequiresApi(33)
@Composable
private fun LanguageCard(modifier: Modifier) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val current = locale.getDisplayName(locale).replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
    TileCard(modifier, title = stringResource(R.string.settings_language_title), icon = Symbols.Language) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(TileTokens.TileRadius),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
        ) {
            Row(
                modifier = Modifier
                    .clickable {
                        runCatching {
                            context.startActivity(
                                Intent(android.provider.Settings.ACTION_APP_LOCALE_SETTINGS, Uri.fromParts("package", context.packageName, null))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }
                    .padding(horizontal = TileTokens.TilePadding, vertical = Spacing.Medium),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Symbol(Symbols.Language, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(Spacing.Medium))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_language_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        current.ifBlank { stringResource(R.string.settings_language_system) },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(Spacing.Medium))
                Symbol(Symbols.OpenInNew, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
