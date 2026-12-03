package dev.vis.cosmos.ui.target

import dev.vis.cosmos.astro.AstroTime
import dev.vis.cosmos.astro.Body
import dev.vis.cosmos.astro.Coordinates
import dev.vis.cosmos.astro.Ephemeris
import dev.vis.cosmos.astro.Horizontal
import dev.vis.cosmos.astro.Observer
import dev.vis.cosmos.astro.Vec3
import dev.vis.cosmos.data.catalog.SkyCatalog
import dev.vis.cosmos.data.satellites.Satellite
import dev.vis.cosmos.domain.model.CelestialAccent
import dev.vis.cosmos.R
import dev.vis.cosmos.ui.format.Str

/** Anything the user can select: in the sky, on the globe or in the solar system. */
sealed interface Target {
    data class Planet(val body: Body) : Target
    data class Star(val index: Int) : Target
    data class DeepSky(val index: Int) : Target
    data class Constellation(val index: Int) : Target
    data class Sat(val id: Int) : Target
}

val Body.accent: CelestialAccent
    get() = when (this) {
        Body.SUN -> CelestialAccent.SUN
        Body.MERCURY -> CelestialAccent.MERCURY
        Body.VENUS -> CelestialAccent.VENUS
        Body.EARTH -> CelestialAccent.EARTH
        Body.MOON -> CelestialAccent.MOON
        Body.MARS -> CelestialAccent.MARS
        Body.JUPITER -> CelestialAccent.JUPITER
        Body.SATURN -> CelestialAccent.SATURN
        Body.URANUS -> CelestialAccent.URANUS
        Body.NEPTUNE -> CelestialAccent.NEPTUNE
        Body.PLUTO -> CelestialAccent.PLUTO
    }

val Target.accent: CelestialAccent
    get() = when (this) {
        is Target.Planet -> body.accent
        is Target.Sat -> CelestialAccent.SATELLITE
        else -> CelestialAccent.DEEP_SKY
    }

/** Looks up names and positions for targets. */
class TargetResolver(val catalog: SkyCatalog, private val satellites: () -> List<Satellite>) {
    fun satellite(id: Int): Satellite? = satellites().firstOrNull { it.id == id }

    fun title(t: Target): String = when (t) {
        is Target.Planet -> t.body.displayName
        is Target.Star -> catalog.starName(t.index)?.display ?: Str.get(R.string.target_hip, catalog.starHip[t.index])
        is Target.DeepSky -> catalog.deepSky[t.index].let { d -> d.name.ifEmpty { d.id } }
        is Target.Constellation -> catalog.constellations[t.index].name
        is Target.Sat -> satellite(t.id)?.displayName ?: Str.get(R.string.target_satellite_fallback, t.id)
    }

    fun subtitle(t: Target): String = when (t) {
        is Target.Planet -> t.body.kind
        is Target.Star -> {
            val n = catalog.starName(t.index)
            val con = n?.constellation?.let { catalog.constellationOf(it)?.name }
            listOfNotNull(Str.or(R.string.target_kind_star, "Star"), n?.designation?.takeIf { it.isNotEmpty() && n.proper.isNotEmpty() }, con).joinToString(separator())
        }
        is Target.DeepSky -> catalog.deepSky[t.index].let { d ->
            listOfNotNull(d.typeLabel, d.id.takeIf { d.name.isNotEmpty() }, catalog.constellationOf(d.constellation)?.name).joinToString(separator())
        }
        is Target.Constellation -> catalog.constellations[t.index].english.let {
            if (it.isEmpty()) Str.or(R.string.target_kind_constellation, "Constellation") else Str.get(R.string.target_constellation_subtitle, it)
        }
        is Target.Sat -> satellite(t.id)?.let { Str.get(R.string.target_satellite_subtitle, it.category.label, it.id) } ?: Str.or(R.string.target_kind_satellite, "Satellite")
    }

    private fun separator(): String = Str.or(R.string.target_subtitle_separator, " · ")

    /** J2000 direction for fixed objects, or null for moving ones. */
    fun j2000(t: Target): Vec3? = when (t) {
        is Target.Star -> catalog.starDirection(t.index)
        is Target.DeepSky -> catalog.deepSky[t.index].direction
        is Target.Constellation -> catalog.constellations[t.index].center
        else -> null
    }

    /** Apparent altitude/azimuth (refracted) for an observer at an instant; null if unknown. */
    fun horizontal(t: Target, time: Long, observer: Observer): Horizontal? {
        return when (t) {
            is Target.Planet -> if (t.body == Body.EARTH) null else Ephemeris.position(t.body, time, observer).horizontal
            is Target.Sat -> {
                val s = satellite(t.id) ?: return null
                val sun = Ephemeris.geocentricEquatorialDate(Body.SUN, time).normalized()
                dev.vis.cosmos.astro.SatelliteMath.look(s.sgp4, time, observer, sun)?.horizontal?.let {
                    Horizontal(it.altitude + Coordinates.refraction(it.altitude), it.azimuth)
                }
            }
            else -> {
                val j = j2000(t) ?: return null
                val p = Coordinates.precession(AstroTime.centuriesTT(time))
                val enu = Coordinates.equatorialToEnu(AstroTime.lst(time, observer.lonRad), observer.latRad) * (p * j)
                val h = Coordinates.enuToHorizontal(enu)
                Horizontal(h.altitude + Coordinates.refraction(h.altitude), h.azimuth)
            }
        }
    }

    /** ENU unit direction (refracted), for pointing at the target in the sky view. */
    fun enu(t: Target, time: Long, observer: Observer): Vec3? = horizontal(t, time, observer)?.let(Coordinates::horizontalToEnu)

    /** Search across planets, named stars, constellations, deep-sky objects and satellites. */
    fun search(query: String, limit: Int = 60): List<Target> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val out = ArrayList<Pair<Int, Target>>()
        fun score(name: String): Int? {
            val n = name.lowercase()
            return when {
                n == q -> 0
                n.startsWith(q) -> 1
                n.split(' ', '-', '(', ')').any { it.startsWith(q) } -> 2
                q.length >= 3 && n.contains(q) -> 3
                else -> null
            }
        }
        for (b in Body.entries) if (b != Body.EARTH) score(b.displayName)?.let { out += it to Target.Planet(b) }
        catalog.constellations.forEachIndexed { i, c ->
            listOf(c.name, c.english, c.abbr).mapNotNull(::score).minOrNull()?.let { out += it to Target.Constellation(i) }
        }
        for ((hip, n) in catalog.names) {
            val idx = catalog.hipToIndex[hip] ?: continue
            val s = listOf(n.proper, n.designation).filter { it.isNotEmpty() }.mapNotNull(::score).minOrNull() ?: continue
            out += (s + if (n.proper.isEmpty()) 2 else 0) to Target.Star(idx)
        }
        catalog.deepSky.forEachIndexed { i, d ->
            listOf(d.id, d.name, d.catalogId).filter { it.isNotEmpty() }.mapNotNull(::score).minOrNull()?.let { out += it to Target.DeepSky(i) }
        }
        var satHits = 0
        for (s in satellites()) {
            if (satHits > 40) break
            val sc = listOfNotNull(score(s.displayName), score(s.name), if (s.id.toString() == q) 0 else null).minOrNull() ?: continue
            out += (sc + if (s.category.ordinal == 0) 0 else 1) to Target.Sat(s.id)
            satHits++
        }
        return out.sortedBy { it.first }.map { it.second }.distinct().take(limit)
    }
}
