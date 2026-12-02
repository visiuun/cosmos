package dev.vis.cosmos.domain.repository

import dev.vis.cosmos.domain.model.AppearanceSettings
import kotlinx.coroutines.flow.StateFlow

/** User preferences. The UI reads [appearance] and never touches storage directly. */
interface SettingsRepository {
    val appearance: StateFlow<AppearanceSettings>

    /** Applies [transform] to the current settings and persists the result. Safe to call from any thread. */
    fun updateAppearance(transform: (AppearanceSettings) -> AppearanceSettings)
}
