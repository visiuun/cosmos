package dev.vis.cosmos.domain.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkPolicyTest {
    @Test
    fun theFourOpenServicesAreReachable() {
        assertEquals(OpenEndpoint.CELESTRAK, NetworkPolicy.endpointFor("https://celestrak.org/NORAD/elements/gp.php?GROUP=stations&FORMAT=tle"))
        assertEquals(OpenEndpoint.OPEN_METEO, NetworkPolicy.endpointFor("https://api.open-meteo.com/v1/forecast?latitude=38.72&longitude=-9.14"))
        assertEquals(OpenEndpoint.NOAA_SWPC, NetworkPolicy.endpointFor("https://services.swpc.noaa.gov/products/noaa-planetary-k-index.json"))
        assertEquals(OpenEndpoint.NOMINATIM, NetworkPolicy.endpointFor("https://nominatim.openstreetmap.org/reverse?lat=38.72&lon=-9.14&format=jsonv2"))
        for (endpoint in OpenEndpoint.entries) assertTrue(NetworkPolicy.isAllowed(endpoint.baseUrl))
        assertTrue(NetworkPolicy.isAllowed("https://api.github.com/repos/visiuun/cosmos/releases/latest"))
        assertFalse(NetworkPolicy.isAllowed("https://api.github.com/repos/someone/else/releases/latest"))
        assertFalse(NetworkPolicy.isAllowed("https://github.com/someone/else/releases/download/v1/x.apk"))
    }

    @Test
    fun anythingElseIsBlocked() {
        val blocked = listOf(
            "http://celestrak.org/NORAD/elements/gp.php",                 // plain HTTP
            "https://celestrak.org.evil.example/NORAD/elements/",         // suffix trick
            "https://evil.example/?u=https://celestrak.org/NORAD/elements/",
            "https://user@celestrak.org/NORAD/elements/",                 // credentials in the URL
            "https://celestrak.org:8443/NORAD/elements/",                 // unusual port
            "https://celestrak.org/satcat/search.php",                    // right host, wrong path
            "https://celestrak.org/NORAD/elements/../../satcat/",         // traversal
            "https://celestrak.org/NORAD/elements/%2e%2e/secret",
            "https://nominatim.openstreetmap.org/search?q=home",          // only reverse geocoding is allowed
            "https://www.google-analytics.com/collect",
            "https://firebaseinstallations.googleapis.com/",
            "ftp://celestrak.org/NORAD/elements/",
            "not a url",
            "",
        )
        for (url in blocked) assertFalse(url, NetworkPolicy.isAllowed(url))
        assertNull(NetworkPolicy.endpointFor("https://example.com"))
        assertThrows(SecurityException::class.java) { NetworkPolicy.requireAllowed("https://example.com") }
    }

    @Test
    fun hostsAreMatchedCaseInsensitively() {
        assertTrue(NetworkPolicy.isAllowed("HTTPS://API.Open-Meteo.com/v1/forecast"))
    }

    @Test
    fun coordinatesAreRoundedBeforeTheyLeaveTheDevice() {
        assertEquals(38.72, NetworkPolicy.coarsen(38.722252), 0.0)
        assertEquals(-9.14, NetworkPolicy.coarsen(-9.139337), 0.0)
        assertEquals(0.0, NetworkPolicy.coarsen(0.004), 0.0)
        assertEquals(-33.87, NetworkPolicy.coarsen(-33.868820), 0.0)
    }

    @Test
    fun onlyWeatherAndPlaceNamesEverSeeALocation() {
        val located = OpenEndpoint.entries.filter { it.sends == DataSent.COARSE_LOCATION }.toSet()
        assertEquals(setOf(OpenEndpoint.OPEN_METEO, OpenEndpoint.NOMINATIM), located)
    }
}
