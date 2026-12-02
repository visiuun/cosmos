package dev.vis.cosmos.ui.settings

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import dev.vis.cosmos.ui.components.ConnectedChoice
import dev.vis.cosmos.ui.components.ControlLabel
import dev.vis.cosmos.ui.components.SwitchTile
import dev.vis.cosmos.ui.components.TileCard
import dev.vis.cosmos.ui.theme.CosmosTheme
import dev.vis.cosmos.ui.theme.Symbol
import dev.vis.cosmos.ui.theme.Symbols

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
                title = { Text("Settings") },
                subtitle = { Text("Cosmos ${Updater.currentVersion}") },
                navigationIcon = { IconButton(onClick = onBack) { Symbol(Symbols.ArrowBack, contentDescription = "Back") } },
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
    TileCard(modifier, title = "Notifications", icon = Symbols.Notifications) {
        Text(
            "Everything is worked out on your phone from orbits and ephemerides. Pick what you want to hear about.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
        if (!granted && Build.VERSION.SDK_INT >= 33 && s.any) {
            Button(onClick = { ensure() }, modifier = Modifier.padding(8.dp)) { Text("Allow notifications") }
        }
        SwitchTile("ISS and space stations", "When the ISS or Tiangong will cross your sky in sunlight while it is dark where you are", s.passes,
            { on -> ensure(); repo.update { it.copy(passes = on) } }, icon = Symbols.SatelliteAlt)
        if (s.passes) {
            SwitchTile("Bright satellites too", "Hubble and about 150 other satellites you can see with the naked eye", s.brightSatellites,
                { on -> repo.update { it.copy(brightSatellites = on) } }, icon = Symbols.Flare)
            ControlLabel("Warn me before a pass")
            ConnectedChoice(
                options = listOf(5, 10, 15, 30),
                selected = s.passLeadMinutes,
                onSelect = { m -> repo.update { it.copy(passLeadMinutes = m) } },
                label = { "$it min" },
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }
        SwitchTile("Meteor showers", "The evening of each major shower's peak, with how much the Moon will interfere", s.meteors,
            { on -> ensure(); repo.update { it.copy(meteors = on) } }, icon = Symbols.AutoAwesome)
        SwitchTile("Planets and the Moon", "Close approaches you can see after dark, like the Moon next to Jupiter", s.planets,
            { on -> ensure(); repo.update { it.copy(planets = on) } }, icon = Symbols.Planet)
        SwitchTile("Oppositions and elongations", "When a planet is at its best of the year: Jupiter or Saturn at opposition, Mercury or Venus furthest from the Sun", s.planetEvents,
            { on -> ensure(); repo.update { it.copy(planetEvents = on) } }, icon = Symbols.Orbit)
        SwitchTile("Aurora", "When the planetary K index means auroras may reach your latitude", s.aurora,
            { on -> ensure(); repo.update { it.copy(aurora = on) } }, icon = Symbols.Bolt)
        SwitchTile("Full and new moon", "On the day of each full moon and new moon", s.moon,
            { on -> ensure(); repo.update { it.copy(moon = on) } }, icon = Symbols.Brightness2)
        SwitchTile("Dark sky tonight", "At 17:00 on nights with at least 90 minutes of full darkness and no Moon, with the Milky Way core's hours", s.darkSky,
            { on -> ensure(); repo.update { it.copy(darkSky = on) } }, icon = Symbols.DarkMode)
        SwitchTile("Clear skies tonight", "At 17:00 when the forecast after dark is mostly clear", s.clearSky,
            { on -> ensure(); repo.update { it.copy(clearSky = on) } }, icon = Symbols.PartlyCloudyNight)
        Column(Modifier.padding(4.dp)) {
            FilledTonalButton(onClick = {
                ensure()
                Alerts.post(context, AlertChannel.PASSES, "The ISS passes over in 10 minutes", "Rises in the WSW, 62° high at best, sets in the ENE. This is a test notification.", 1)
                sent = true
            }) { Text("Send a test notification") }
            if (sent && !repo.permissionGranted()) {
                Text("Notifications are blocked for Cosmos in Android settings.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable
private fun AppearanceCard(settings: AppearanceSettings, onUpdate: ((AppearanceSettings) -> AppearanceSettings) -> Unit, modifier: Modifier) {
    val haptics = CosmosTheme.haptics
    TileCard(modifier, title = "Appearance", icon = Symbols.Palette) {
        ConnectedChoice(
            options = ThemeMode.entries, selected = settings.theme, onSelect = { m -> onUpdate { it.copy(theme = m) } },
            label = { when (it) { ThemeMode.SYSTEM -> "System"; ThemeMode.LIGHT -> "Light"; ThemeMode.DARK -> "Dark" } },
            icon = { when (it) { ThemeMode.SYSTEM -> Symbols.Routine; ThemeMode.LIGHT -> Symbols.LightMode; ThemeMode.DARK -> Symbols.DarkMode } },
            modifier = Modifier.padding(bottom = 8.dp),
        )
        SwitchTile("Pure black", "True-black backgrounds in the dark theme", settings.oled, { on -> onUpdate { it.copy(oled = on) } }, icon = Symbols.Contrast, enabled = !settings.nightVision)
        SwitchTile("Night vision", "Red-only screen that keeps your eyes adapted to the dark. Also in the sky view's toolbar", settings.nightVision,
            { on -> onUpdate { it.copy(nightVision = on) } }, icon = Symbols.NightSightAuto)
        ControlLabel("Colours")
        ConnectedChoice(
            options = listOf(ColorSource.CELESTIAL, ColorSource.MATERIAL_YOU, ColorSource.PALETTE),
            selected = if (settings.colorSource == ColorSource.CUSTOM) ColorSource.PALETTE else settings.colorSource,
            onSelect = { c -> onUpdate { it.copy(colorSource = c) } },
            label = { when (it) { ColorSource.CELESTIAL -> "Follow the sky"; ColorSource.MATERIAL_YOU -> "Wallpaper"; else -> "Fixed" } },
        )
        Text(
            when (settings.colorSource) {
                ColorSource.CELESTIAL -> "The interface takes the colours of what you look at: sapphire for Earth, terracotta for Mars, gold for Saturn."
                ColorSource.MATERIAL_YOU -> "Material You colours from your wallpaper (Android 12 and newer)."
                else -> "One palette everywhere."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(8.dp),
        )
        if (settings.colorSource == ColorSource.PALETTE || settings.colorSource == ColorSource.CUSTOM) {
            ConnectedChoice(
                options = listOf(CosmicPalette.DEEP_FIELD, CosmicPalette.NEBULA, CosmicPalette.AURORA, CosmicPalette.SOLAR_FLARE),
                selected = settings.palette,
                onSelect = { p -> haptics.tick(); onUpdate { it.copy(palette = p, colorSource = ColorSource.PALETTE) } },
                label = { it.name.lowercase().replace('_', ' ').replaceFirstChar(Char::uppercase) },
            )
        }
        ControlLabel("Text")
        ConnectedChoice(
            options = ReadingFont.entries, selected = settings.readingFont, onSelect = { f -> onUpdate { it.copy(readingFont = f) } },
            label = { when (it) { ReadingFont.NONE -> "Sans Flex"; ReadingFont.LEXEND -> "Lexend"; ReadingFont.OPEN_DYSLEXIC -> "OpenDyslexic" } },
        )
        if (settings.readingFont == ReadingFont.NONE) {
            ConnectedChoice(
                options = FontStyle.entries, selected = settings.fontStyle, onSelect = { f -> onUpdate { it.copy(fontStyle = f) } },
                label = { when (it) { FontStyle.DEFAULT -> "Regular"; FontStyle.CHUNKY -> "Chunky"; FontStyle.TALL -> "Tall" } },
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        ControlLabel("Motion")
        ConnectedChoice(
            options = MotionPreference.entries, selected = settings.motion, onSelect = { m -> onUpdate { it.copy(motion = m) } },
            label = { when (it) { MotionPreference.SYSTEM -> "System"; MotionPreference.FULL -> "Expressive"; MotionPreference.REDUCED -> "Reduced" } },
        )
        SwitchTile("Haptic feedback", "Ticks on controls and pulses while you find a target", settings.haptics, { on -> onUpdate { it.copy(haptics = on) } }, icon = Symbols.Vibration)
    }
}

@Composable
private fun AboutCard(modifier: Modifier) {
    val context = LocalContext.current
    TileCard(modifier, title = "About", icon = Symbols.Info) {
        Text(
            "Cosmos ${Updater.currentVersion} by visiuun. Free and open source under CC BY-NC 4.0.\n\n" +
                "Stars: HYG database (CC BY-SA 4.0). Constellations: Stellarium. Deep-sky objects: OpenNGC (CC BY-SA 4.0). " +
                "Orbits: CelesTrak. Planet textures: Solar System Scope (CC BY 4.0). Milky Way: ESO/S. Brunier (CC BY 4.0). " +
                "Weather: Open-Meteo (CC BY 4.0). Aurora: NOAA SWPC. Place names © OpenStreetMap contributors. " +
                "Fonts: Google Sans Flex, Lexend, OpenDyslexic (SIL OFL). Icons: Material Symbols (Apache 2.0).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(8.dp),
        )
        FilledTonalButton(
            onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Updater.REPO_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
            modifier = Modifier.padding(8.dp),
        ) {
            Symbol(Symbols.Code, contentDescription = null)
            Text("  Source on GitHub")
        }
    }
}
