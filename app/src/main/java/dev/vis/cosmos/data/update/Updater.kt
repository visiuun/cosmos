package dev.vis.cosmos.data.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.edit
import dev.vis.cosmos.BuildConfig
import dev.vis.cosmos.R
import dev.vis.cosmos.ui.format.Str
import dev.vis.cosmos.domain.net.NetworkPolicy
import dev.vis.cosmos.domain.net.OpenEndpoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

data class Release(val version: String, val notes: String, val apkUrl: String, val size: Long, val pageUrl: String)

/**
 * Self-update from GitHub Releases. The latest release must carry a signed APK; Android only installs it
 * if it is signed with the same key as the installed app. Every request, including each redirect hop,
 * is checked against the network manifest.
 */
object Updater {
    const val REPO = "visiuun/cosmos"
    const val REPO_URL = "https://github.com/$REPO"
    private const val PREFS = "cosmos_update"

    val currentVersion: String get() = BuildConfig.VERSION_NAME

    fun autoCheck(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("auto", true)

    fun setAutoCheck(context: Context, on: Boolean) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean("auto", on) }

    /** True if an automatic check is due (at most every 6 hours). */
    fun checkDue(context: Context): Boolean {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return autoCheck(context) && System.currentTimeMillis() - p.getLong("last", 0L) > OpenEndpoint.GITHUB_API.minRefreshMinutes * 60_000L
    }

    /** Opens [url], following up to five redirects, each of which must also be on the manifest. */
    private fun open(url: String): HttpURLConnection {
        var current = url
        repeat(6) {
            NetworkPolicy.requireAllowed(current)
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "Cosmos/${BuildConfig.VERSION_NAME}")
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val next = conn.getHeaderField("Location") ?: throw IOException("Redirect without a location")
                conn.disconnect()
                current = URL(URL(current), next).toString()
            } else {
                return conn
            }
        }
        throw IOException("Too many redirects")
    }

    /** Returns the latest release if it is newer than the running build, otherwise null. */
    suspend fun check(context: Context): Release? = withContext(Dispatchers.IO) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putLong("last", System.currentTimeMillis()) }
        val conn = open("https://api.github.com/repos/$REPO/releases/latest")
        try {
            if (conn.responseCode == 404) return@withContext null
            if (conn.responseCode !in 200..299) throw IOException(Str.get(R.string.update_github_status, conn.responseCode))
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val version = json.optString("tag_name").removePrefix("v").removePrefix("V")
            val assets = json.optJSONArray("assets") ?: return@withContext null
            val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
                .firstOrNull { it.optString("name").endsWith(".apk", ignoreCase = true) } ?: return@withContext null
            if (!isNewer(version, currentVersion)) return@withContext null
            Release(version, plainText(json.optString("body")), apk.getString("browser_download_url"), apk.optLong("size"), json.optString("html_url", REPO_URL))
        } finally {
            conn.disconnect()
        }
    }

    /** Release notes are Markdown; show them as plain text with bullets. */
    private fun plainText(md: String): String = md.lines()
        .map { line ->
            line.trim()
                .replace(Regex("""^#{1,6}\s*"""), "")
                .replace(Regex("""^[-*+]\s+"""), "• ")
                .replace(Regex("""\*\*|__|`"""), "")
                .replace(Regex("""\[([^\]]+)]\([^)]*\)"""), "$1")
        }
        .joinToString("\n")
        .replace(Regex("\n{3,}"), "\n\n")
        .trim()

    /** Compares dotted versions numerically: 1.10.0 > 1.9.2. Suffixes like "-beta" are ignored. */
    fun isNewer(candidate: String, current: String): Boolean {
        fun parts(v: String) = v.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val a = parts(candidate)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    suspend fun download(context: Context, release: Release, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "cosmos-${release.version}.apk")
        val conn = open(release.apkUrl)
        try {
            if (conn.responseCode !in 200..299) throw IOException(Str.get(R.string.update_download_failed, conn.responseCode))
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: release.size
            conn.inputStream.use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        file
    }

    fun canInstall(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    /** Hands the APK to the system installer, which shows its own confirmation screen. */
    suspend fun install(context: Context, apk: File) = withContext(Dispatchers.IO) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            apk.inputStream().use { input ->
                session.openWrite("base.apk", 0, apk.length()).use { out ->
                    input.copyTo(out)
                    session.fsync(out)
                }
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val status = PendingIntent.getBroadcast(context, id, Intent(context, InstallReceiver::class.java), flags)
            session.commit(status.intentSender)
        }
    }
}

/** Receives installer status; brings up the system confirmation dialog when it is needed. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -999) == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION")
            val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
            context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
