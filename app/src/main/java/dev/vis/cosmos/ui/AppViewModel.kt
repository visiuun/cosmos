package dev.vis.cosmos.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.vis.cosmos.CosmosApplication
import dev.vis.cosmos.astro.Body
import dev.vis.cosmos.data.catalog.SkyCatalog
import dev.vis.cosmos.data.conditions.SkyConditions
import dev.vis.cosmos.di.AppContainer
import dev.vis.cosmos.domain.model.AppearanceSettings
import dev.vis.cosmos.domain.model.CelestialAccent
import dev.vis.cosmos.render.GlobeController
import dev.vis.cosmos.render.SkyController
import dev.vis.cosmos.render.SolarController
import dev.vis.cosmos.ui.target.Target
import dev.vis.cosmos.ui.target.TargetResolver
import dev.vis.cosmos.ui.target.accent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class Destination { SKY, EARTH, PLANETS, TONIGHT }

/**
 * App-wide state: settings, the loaded catalogs, the selected target, and the controllers that the
 * three GPU views share with the UI (kept here so they survive configuration changes).
 */
class AppViewModel(val container: AppContainer) : ViewModel() {
    val appearance: StateFlow<AppearanceSettings> = container.settings.appearance
    val clock = container.clock
    val location = container.location.location
    val satellites = container.satellites.satellites

    val sky = SkyController()
    val updates = UpdateController(container.appContext, viewModelScope)
    val globe = GlobeController()
    val solar = SolarController()

    private val _resolver = MutableStateFlow<TargetResolver?>(null)
    val resolver: StateFlow<TargetResolver?> = _resolver.asStateFlow()

    private val _catalog = MutableStateFlow<SkyCatalog?>(null)
    val catalog: StateFlow<SkyCatalog?> = _catalog.asStateFlow()

    private val _target = MutableStateFlow<Target?>(null)
    val target: StateFlow<Target?> = _target.asStateFlow()

    private val _destination = MutableStateFlow(Destination.SKY)
    val destination: StateFlow<Destination> = _destination.asStateFlow()

    private val _accent = MutableStateFlow(CelestialAccent.DEEP_SKY)
    val accent: StateFlow<CelestialAccent> = _accent.asStateFlow()

    private val _conditions = MutableStateFlow(container.conditions.cached())
    val conditions: StateFlow<SkyConditions?> = _conditions.asStateFlow()

    init {
        viewModelScope.launch {
            val cat = container.catalog.await()
            _catalog.value = cat
            _resolver.value = TargetResolver(cat) { container.satellites.satellites.value }
        }
        viewModelScope.launch {
            location.collect { loc ->
                sky.observer = loc.observer
                globe.observer = loc.observer
                container.orientation.updateDeclination(loc.observer)
                _conditions.value = container.conditions.refresh(loc.observer) ?: _conditions.value
            }
        }
    }

    fun navigate(d: Destination) {
        _destination.value = d
        _accent.value = when (d) {
            Destination.EARTH -> CelestialAccent.EARTH
            Destination.PLANETS -> if (solar.overview) CelestialAccent.SUN else solar.focus.accent
            else -> _target.value?.accent ?: CelestialAccent.DEEP_SKY
        }
    }

    fun select(t: Target?) {
        _target.value = t
        sky.selectedSatelliteId = (t as? Target.Sat)?.id ?: -1
        if (t is Target.Sat) globe.selectedSatelliteId = t.id
        if (t != null) _accent.value = t.accent
    }

    /** Selects [t] and opens the sky view pointed at it. */
    fun findInSky(t: Target) {
        select(t)
        _destination.value = Destination.SKY
    }

    fun showOnGlobe(id: Int) {
        globe.selectedSatelliteId = id
        globe.followSelected = true
        globe.targetDistance = 2.6
        _target.value = Target.Sat(id)
        navigate(Destination.EARTH)
    }

    fun flyTo(body: Body?) {
        solar.focusOn(body)
        _accent.value = body?.accent ?: CelestialAccent.SUN
        _destination.value = Destination.PLANETS
    }

    fun setAccent(a: CelestialAccent) {
        _accent.value = a
    }

    fun updateAppearance(transform: (AppearanceSettings) -> AppearanceSettings) = container.settings.updateAppearance(transform)

    fun refreshConditions() {
        viewModelScope.launch {
            _conditions.value = container.conditions.refresh(location.value.observer, force = true) ?: _conditions.value
        }
    }

    suspend fun refreshSatellites(): Boolean = container.satellites.forceRefresh()

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as CosmosApplication
                AppViewModel(app.container)
            }
        }
    }
}
