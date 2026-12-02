package dev.vis.cosmos.data.net

import dev.vis.cosmos.BuildConfig
import dev.vis.cosmos.domain.net.NetworkPolicy
import dev.vis.cosmos.domain.net.OpenEndpoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream

/**
 * The app's only HTTP client. Every URL is checked against the network manifest first, so nothing can
 * reach a host that is not listed in [OpenEndpoint]. No cookies, no identifiers, a generic User-Agent.
 */
object OpenDataClient {
    private val userAgent = "Cosmos/${BuildConfig.VERSION_NAME} (Android; open-source astronomy app)"

    suspend fun get(url: String, timeoutMs: Int = 20_000): String = withContext(Dispatchers.IO) {
        NetworkPolicy.requireAllowed(url)
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs * 2
            conn.useCaches = false
            conn.setRequestProperty("User-Agent", userAgent)
            conn.setRequestProperty("Accept-Encoding", "gzip")
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("HTTP $code from ${conn.url.host}")
            val stream = conn.inputStream.let { if (conn.contentEncoding.equals("gzip", true)) GZIPInputStream(it) else it }
            stream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
