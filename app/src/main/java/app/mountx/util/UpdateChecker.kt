package app.mountx.util

import app.mountx.util.AppLogger

import android.content.Context
import app.mountx.BuildConfig
import app.mountx.R
import app.mountx.data.model.UpdateInfo
import app.mountx.root.ModuleManager
import app.mountx.root.RootDetector
import app.mountx.root.RootShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UpdateChecker @Inject constructor(
    private val appPreferences: AppPreferences
) {

    companion object {
        private const val JSDELIVR_URL = "https://cdn.jsdelivr.net/gh/Zy0x/MountX@main/version.json"
        private const val RAW_CDN_URL = "https://raw.githubusercontent.com/Zy0x/MountX/main/version.json"
        private const val GITHUB_API_URL = "https://api.github.com/repos/Zy0x/MountX/releases/latest"
        const val AUTO_CHECK_INTERVAL_MS = 12 * 60 * 60 * 1000L // 12 hours throttle

        internal fun isNewerVersion(remote: String, local: String): Boolean {
            if (remote.isBlank() || local.isBlank()) return false
            val rClean = remote.trim().removePrefix("v")
            val lClean = local.trim().removePrefix("v")
            val rDash = rClean.indexOf('-')
            val lDash = lClean.indexOf('-')
            val rBase = (if (rDash >= 0) rClean.substring(0, rDash) else rClean).split(".").map { it.toIntOrNull() ?: 0 }
            val lBase = (if (lDash >= 0) lClean.substring(0, lDash) else lClean).split(".").map { it.toIntOrNull() ?: 0 }

            val length = maxOf(rBase.size, lBase.size)
            for (i in 0 until length) {
                val r = rBase.getOrElse(i) { 0 }
                val l = lBase.getOrElse(i) { 0 }
                if (r > l) return true
                if (r < l) return false
            }
            // Same base version: stable release > pre-release (e.g. 2.3.0 > 2.3.0-rc1), rc2 > rc1
            val rPre = if (rDash >= 0) rClean.substring(rDash + 1) else null
            val lPre = if (lDash >= 0) lClean.substring(lDash + 1) else null
            if (rPre == null && lPre != null) return true
            if (rPre != null && lPre == null) return false
            if (rPre != null && lPre != null) {
                val rRc = Regex("(?i)^rc\\.?(\\d+)$").matchEntire(rPre)?.groupValues?.getOrNull(1)?.toIntOrNull()
                val lRc = Regex("(?i)^rc\\.?(\\d+)$").matchEntire(lPre)?.groupValues?.getOrNull(1)?.toIntOrNull()
                if (rRc != null && lRc != null) return rRc > lRc
            }
            return false
        }
    }

    /**
     * Checks for app updates.
     * When [force] is false, uses client-side throttling (12 hours) and checks cached static CDN first
     * to eliminate GitHub API rate limits across thousands of concurrent devices.
     */
    suspend fun checkForUpdate(force: Boolean = false): Result<UpdateInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val lastCheck = runCatching { appPreferences.lastUpdateCheckTime.first() }.getOrDefault(0L)
            val now = System.currentTimeMillis()

            if (!force && (now - lastCheck < AUTO_CHECK_INTERVAL_MS) && lastCheck > 0L) {
                return@runCatching UpdateInfo(
                    latestVersion = BuildConfig.VERSION_NAME,
                    downloadUrl = "",
                    changelog = "",
                    isUpdateAvailable = false
                )
            }

            val updateInfo = if (force) {
                // Manual check: Prioritize live GitHub Releases API / fresh raw JSON to bypass edge CDN caching
                runCatching { fetchFromGitHubApi() }.getOrNull()
                    ?: fetchFromStaticCdn("$RAW_CDN_URL?t=$now")
                    ?: fetchFromStaticCdn(JSDELIVR_URL)
                    ?: error("Failed to fetch update info")
            } else {
                // Background check: Prioritize CDN to respect GitHub API rate limits across devices
                fetchFromStaticCdn(JSDELIVR_URL)
                    ?: fetchFromStaticCdn(RAW_CDN_URL)
                    ?: fetchFromGitHubApi()
            }

            // Record successful check timestamp
            runCatching { appPreferences.setLastUpdateCheckTime(now) }
                .onFailure { AppLogger.warn("UpdateChecker", "Failed to save lastUpdateCheckTime: ${it.message}") }
            updateInfo
        }
    }

    /**
     * Downloads the release APK directly, validates it, performs silent root installation,
     * and immediately synchronizes the bundled Magisk/KernelSU/APatch module scripts & daemon.
     */
    suspend fun downloadAndInstallUpdate(
        context: Context,
        info: UpdateInfo,
        onStatus: (String) -> Unit
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            if (!RootShell.isRootAvailable()) {
                error("Root access required for automatic update install")
            }

            withContext(Dispatchers.Main) {
                onStatus(context.getString(R.string.update_downloading_apk, info.latestVersion))
            }

            var apkUrl = info.directApkUrl.takeIf { it.endsWith(".apk", ignoreCase = true) }
            if (apkUrl.isNullOrBlank()) {
                val apiInfo = runCatching { fetchFromGitHubApi() }.getOrNull()
                apkUrl = apiInfo?.directApkUrl?.takeIf { it.endsWith(".apk", ignoreCase = true) }
                    ?: "https://github.com/Zy0x/MountX/releases/download/v${info.latestVersion}/MountX-v${info.latestVersion}.apk"
            }

            val cacheApk = File(context.cacheDir, "mountx_self_update.apk")
            cacheApk.delete()

            val conn = (URL(apkUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                requestMethod = "GET"
                setRequestProperty("User-Agent", "MountX-App")
                connectTimeout = 15_000
                readTimeout = 120_000
            }
            if (conn.responseCode !in 200..299) {
                error("HTTP ${conn.responseCode}")
            }
            conn.inputStream.use { input ->
                FileOutputStream(cacheApk).use { output ->
                    input.copyTo(output)
                }
            }

            val header = ByteArray(2)
            val readLen = FileInputStream(cacheApk).use { it.read(header) }
            if (readLen < 2 || header[0] != 'P'.code.toByte() || header[1] != 'K'.code.toByte() || cacheApk.length() < 512_000L) {
                cacheApk.delete()
                error("Invalid APK archive")
            }

            withContext(Dispatchers.Main) {
                onStatus(context.getString(R.string.update_installing_apk))
            }

            val tmpRootApk = "/data/local/tmp/MountX_self_update.apk"
            val escapedSrc = cacheApk.absolutePath.replace("'", "'\\''")
            val installRes = RootShell.exec(
                "cp -f '$escapedSrc' '$tmpRootApk' && chmod 644 '$tmpRootApk' && pm install -r '$tmpRootApk' 2>&1; rm -f '$tmpRootApk'"
            )
            cacheApk.delete()

            if (!installRes.output.contains("Success", ignoreCase = true)) {
                error(installRes.output.ifBlank { "pm install failed" })
            }

            // Immediately sync bundled module assets from updated package on device if possible
            runCatching {
                ModuleManager.checkAndSyncModuleSilently(context.applicationContext)
                RootDetector.getRootAndModuleInfo(forceRefresh = true)
            }.onFailure { AppLogger.warn("UpdateChecker", "Post-update module sync failed: ${it.message}") }
            true
        }
    }

    private fun fetchFromStaticCdn(endpoint: String): UpdateInfo? {
        return try {
            val url = URL(endpoint)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("User-Agent", "MountX-App")
                connectTimeout = 4000
                readTimeout = 4000
            }

            if (conn.responseCode != 200) return null

            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val version = json.optString("version", "").removePrefix("v")
            val versionCode = json.optInt("versionCode", 0)
            val changelog = json.optString("changelog", "").ifBlank { json.optString("summary", "") }
            val apkUrl = json.optString("apkUrl", "")
            val directApk = json.optString("directApkUrl", "").ifBlank {
                if (apkUrl.endsWith(".apk", ignoreCase = true)) apkUrl
                else if (version.isNotBlank()) "https://github.com/Zy0x/MountX/releases/download/v$version/MountX-v$version.apk"
                else ""
            }

            val currentVersion = BuildConfig.VERSION_NAME
            val isAvailable = isNewerVersion(version, currentVersion) ||
                (versionCode > BuildConfig.VERSION_CODE && versionCode > 0)

            UpdateInfo(
                latestVersion = version,
                downloadUrl = if (apkUrl.isNotBlank()) apkUrl else "https://github.com/Zy0x/MountX/releases/latest",
                changelog = changelog,
                isUpdateAvailable = isAvailable,
                directApkUrl = directApk,
                latestVersionCode = versionCode
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchFromGitHubApi(): UpdateInfo {
        val url = URL(GITHUB_API_URL)
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("Accept", "application/vnd.github.v3+json")
            setRequestProperty("User-Agent", "MountX-App")
            connectTimeout = 7000
            readTimeout = 7000
        }

        if (conn.responseCode != 200) {
            error("GitHub API returned HTTP ${conn.responseCode}")
        }

        val body = conn.inputStream.bufferedReader().use { it.readText() }
        val json = JSONObject(body)

        val tagName = json.optString("tag_name", "").removePrefix("v")
        val changelog = json.optString("body", "")

        var directApkUrl = ""
        val assets = json.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val assetUrl = asset.optString("browser_download_url", "")
                if (assetUrl.endsWith(".apk", ignoreCase = true)) {
                    directApkUrl = assetUrl
                    break
                }
            }
        }

        // Direct users to GitHub latest release page if opening in browser
        val htmlUrl = json.optString("html_url", "")
        val downloadUrl = if (htmlUrl.isNotBlank()) htmlUrl else "https://github.com/Zy0x/MountX/releases/latest"

        val currentVersion = BuildConfig.VERSION_NAME
        val isAvailable = isNewerVersion(tagName, currentVersion)

        return UpdateInfo(
            latestVersion = tagName,
            downloadUrl = downloadUrl,
            changelog = changelog,
            isUpdateAvailable = isAvailable,
            directApkUrl = directApkUrl.ifBlank {
                if (tagName.isNotBlank()) "https://github.com/Zy0x/MountX/releases/download/v$tagName/MountX-v$tagName.apk" else ""
            }
        )
    }
}
