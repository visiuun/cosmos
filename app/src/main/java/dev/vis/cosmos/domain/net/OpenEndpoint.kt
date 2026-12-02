package dev.vis.cosmos.domain.net

import java.net.URI
import kotlin.math.roundToLong

/** What a request to an [OpenEndpoint] reveals about you, beyond your IP address. */
enum class DataSent {
    /** A fixed, public URL. The request is the same for every user. */
    NOTHING,

    /** Latitude and longitude rounded to [NetworkPolicy.COORDINATE_DECIMALS] decimals (about 1 km). */
    COARSE_LOCATION,
}

/**
 * The complete list of servers Cosmos may talk to. This is the single source of truth:
 * [NetworkPolicy] refuses any URL that is not on it, and Settings > Privacy & network renders it as is.
 *
 * All four are open, keyless services: no account, no API key, no SDK. Each one is optional and cached,
 * so the app keeps working with the network switched off.
 *
 * @param minRefreshMinutes the shortest interval between two requests for the same resource. The cache
 *   answers everything in between, which is both polite to the service and good for the battery.
 */
enum class OpenEndpoint(
    val host: String,
    val pathPrefix: String,
    val sends: DataSent,
    val minRefreshMinutes: Int,
    val license: String,
    val homepage: String,
) {
    /** Orbital elements (TLE / GP sets) for satellites; positions are then computed on-device with SGP4. */
    CELESTRAK(
        host = "celestrak.org",
        pathPrefix = "/NORAD/elements/",
        sends = DataSent.NOTHING,
        minRefreshMinutes = 6 * 60,
        license = "Public data, CelesTrak terms of use",
        homepage = "https://celestrak.org",
    ),

    /** Cloud cover, humidity, wind aloft and visibility for the stargazing forecast. */
    OPEN_METEO(
        host = "api.open-meteo.com",
        pathPrefix = "/v1/",
        sends = DataSent.COARSE_LOCATION,
        minRefreshMinutes = 60,
        license = "CC BY 4.0",
        homepage = "https://open-meteo.com",
    ),

    /** Planetary Kp index and the aurora oval from the US Space Weather Prediction Center. */
    NOAA_SWPC(
        host = "services.swpc.noaa.gov",
        pathPrefix = "/",
        sends = DataSent.NOTHING,
        minRefreshMinutes = 15,
        license = "US public domain",
        homepage = "https://www.swpc.noaa.gov",
    ),

    /** Turns coordinates into a place name ("Lisbon, Portugal"). Asked once per place, then cached for 30 days. */
    NOMINATIM(
        host = "nominatim.openstreetmap.org",
        pathPrefix = "/reverse",
        sends = DataSent.COARSE_LOCATION,
        minRefreshMinutes = 30 * 24 * 60,
        license = "ODbL, © OpenStreetMap contributors",
        homepage = "https://nominatim.org",
    ),

    /** Checks this app's GitHub repository for a newer release (optional, see Settings). */
    GITHUB_API(
        host = "api.github.com",
        pathPrefix = "/repos/visiuun/cosmos/releases",
        sends = DataSent.NOTHING,
        minRefreshMinutes = 6 * 60,
        license = "GitHub terms",
        homepage = "https://github.com/visiuun/cosmos",
    ),

    /** Downloads a release APK you chose to install. */
    GITHUB_DOWNLOAD(
        host = "github.com",
        pathPrefix = "/visiuun/cosmos/releases/download/",
        sends = DataSent.NOTHING,
        minRefreshMinutes = 0,
        license = "GitHub terms",
        homepage = "https://github.com/visiuun/cosmos/releases",
    ),

    /** GitHub's file storage, where release downloads are redirected. */
    GITHUB_ASSETS(
        host = "release-assets.githubusercontent.com",
        pathPrefix = "/",
        sends = DataSent.NOTHING,
        minRefreshMinutes = 0,
        license = "GitHub terms",
        homepage = "https://github.com/visiuun/cosmos/releases",
    ),
    GITHUB_ASSETS_LEGACY(
        host = "objects.githubusercontent.com",
        pathPrefix = "/",
        sends = DataSent.NOTHING,
        minRefreshMinutes = 0,
        license = "GitHub terms",
        homepage = "https://github.com/visiuun/cosmos/releases",
    );

    val baseUrl: String get() = "https://$host$pathPrefix"

    /** The open data sources (the GitHub hosts serve only app updates). */
    val isDataSource: Boolean get() = this in setOf(CELESTRAK, OPEN_METEO, NOAA_SWPC, NOMINATIM)
}

/** Code-level enforcement of the network manifest. Every outgoing request goes through [requireAllowed]. */
object NetworkPolicy {
    /** Two decimals of a degree is at most 1.1 km: plenty for a weather cell, useless for finding a house. */
    const val COORDINATE_DECIMALS = 2

    /** The endpoint [url] belongs to, or null when the app is not allowed to contact it. */
    fun endpointFor(url: String): OpenEndpoint? {
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true)) return null
        if (uri.rawUserInfo != null) return null
        if (uri.port != -1 && uri.port != 443) return null
        val host = uri.host?.lowercase() ?: return null
        val path = uri.rawPath.orEmpty()
        // Reject encoded or literal traversal so a prefix check cannot be walked out of.
        if (path.contains("..") || path.contains("%2e", ignoreCase = true)) return null
        return OpenEndpoint.entries.firstOrNull { it.host == host && path.startsWith(it.pathPrefix) }
    }

    fun isAllowed(url: String): Boolean = endpointFor(url) != null

    /** @throws SecurityException for any URL outside the manifest. */
    fun requireAllowed(url: String): OpenEndpoint =
        endpointFor(url) ?: throw SecurityException("Blocked request to a host outside the network manifest: $url")

    /** Rounds a coordinate before it is put into a request. Precise coordinates never leave the device. */
    fun coarsen(degrees: Double): Double {
        var scale = 1.0
        repeat(COORDINATE_DECIMALS) { scale *= 10.0 }
        return (degrees * scale).roundToLong() / scale
    }
}
