package dev.vis.cosmos.di

import android.content.Context
import dev.vis.cosmos.data.SimClock
import dev.vis.cosmos.data.catalog.SkyCatalog
import dev.vis.cosmos.data.conditions.ConditionsRepository
import dev.vis.cosmos.data.location.LocationRepository
import dev.vis.cosmos.data.satellites.SatelliteRepository
import dev.vis.cosmos.data.satellites.SatelliteTracker
import dev.vis.cosmos.data.sensors.OrientationProvider
import dev.vis.cosmos.data.settings.PrefsSettingsRepository
import dev.vis.cosmos.domain.repository.SettingsRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Hand-written dependency container: the one place where data-layer implementations are created and
 * wired together. "by lazy" gives singletons created on first use; no DI framework, no codegen.
 */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext

    /** Outlives every screen; used for loading, syncing and propagation. */
    val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val settings: SettingsRepository by lazy { PrefsSettingsRepository(appContext) }
    val clock: SimClock by lazy { SimClock() }
    val location: LocationRepository by lazy { LocationRepository(appContext, applicationScope) }
    val orientation: OrientationProvider by lazy { OrientationProvider(appContext) }
    val conditions: ConditionsRepository by lazy { ConditionsRepository(appContext) }
    val alerts: dev.vis.cosmos.data.alerts.AlertsRepository by lazy { dev.vis.cosmos.data.alerts.AlertsRepository(appContext) }
    val satellites: SatelliteTracker by lazy { SatelliteTracker(applicationScope, clock, SatelliteRepository(appContext)) }

    /** Star, constellation and deep-sky catalogs, loaded once in the background at start-up. */
    val catalog = CompletableDeferred<SkyCatalog>()

    fun warmUp() {
        applicationScope.launch(Dispatchers.IO) {
            catalog.complete(SkyCatalog.load(appContext))
        }
        satellites.start()
        applicationScope.launch { dev.vis.cosmos.data.alerts.Alerts.schedule(appContext) }
    }
}
