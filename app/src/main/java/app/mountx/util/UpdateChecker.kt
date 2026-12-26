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
        private val TRUSTED_ASSET_HOSTS = setOf(
            "github.com",
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com"
        )

        internal fun isTrustedUpdateUrl(url: String): Boolean {
            val parsed = runCatching { java.net.URI(url.trim()) }.getOrNull() ?: return false
            if (!parsed.scheme.equals("https", ignoreCase = true)) return false
            val host = parsed.host?.lowercase() ?: return false
            if (host !in TRUSTED_ASSET_HOSTS) return false
            if (host == "github.com") {
                val path = parsed.path ?: return false
                if (!path.startsWith("/Zy0x/MountX/")) return false
            }
            return true
        }

        private fun sha256OfFile(file: File): String {
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    digest.update(buf, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        @Suppress("DEPRECATION")
        private fun readSigningCertSha256(
            pm: android.content.pm.PackageManager,
            apkPath: String?,
            installedPkg: String?
        ): Set<String> {
            val flags = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                android.content.pm.PackageManager.GET_SIGNATURES
            }
            val info = when {
                apkPath != null -> pm.getPackageArchiveInfo(apkPath, flags)
                installedPkg != null -> pm.getPackageInfo(installedPkg, flags)
                else -> null
            } ?: return emptySet()
            val sigs = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                info.signingInfo?.let { si ->
                    if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
                }
            } else {
                info.signatures
            } ?: return emptySet()
            val md = java.security.MessageDigest.getInstance("SHA-256")
            return sigs.map { sig ->
                md.reset()
                md.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
            }.toSet()
        }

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

            val resolvedApkUrl: String = info.directApkUrl.takeIf { it.endsWith(".apk", ignoreCase = true) }
                ?: runCatching { fetchFromGitHubApi() }.getOrNull()
                    ?.directApkUrl?.takeIf { it.endsWith(".apk", ignoreCase = true) }
                ?: "https://github.com/Zy0x/MountX/releases/download/v${info.latestVersion}/MountX-v${info.latestVersion}.apk"
            if (!isTrustedUpdateUrl(resolvedApkUrl)) {
                error("Refusing untrusted update URL")
            }

            val cacheApk = File(context.cacheDir, "mountx_self_update.apk")
            cacheApk.delete()

            var currentUrl: String = resolvedApkUrl
            var conn: HttpURLConnection? = null
            var redirects = 0
            while (true) {
                if (!isTrustedUpdateUrl(currentUrl)) {
                    error("Refusing redirect to untrusted update URL")
                }
                conn?.disconnect()
                conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "MountX-App")
                    connectTimeout = 15_000
                    readTimeout = 120_000
                }
                val code = conn.responseCode
                if (code in listOf(301, 302, 303, 307, 308)) {
                    val loc = conn.getHeaderField("Location") ?: error("Redirect missing Location header")
                    redirects++
                    if (redirects > 5) error("Too many redirects while downloading update")
                    currentUrl = loc
                    continue
                }
                if (code !in 200..299) {
                    error("HTTP $code")
                }
                break
            }
            try {
                conn.inputStream.use { input ->
                    FileOutputStream(cacheApk).use { output ->
                        input.copyTo(output)
                    }
                }
            } finally {
                conn.disconnect()
            }

            val header = ByteArray(2)
            val readLen = FileInputStream(cacheApk).use { it.read(header) }
            if (readLen < 2 || header[0] != 'P'.code.toByte() || header[1] != 'K'.code.toByte() || cacheApk.length() < 512_000L) {
                cacheApk.delete()
                error("Invalid APK archive")
            }

            // Verify downloaded APK signature matches installed MountX certificate before invoking root pm install
            val installedCerts = runCatching {
                readSigningCertSha256(context.packageManager, apkPath = null, installedPkg = context.packageName)
            }.getOrDefault(emptySet())
            val archiveCerts = runCatching {
                readSigningCertSha256(context.packageManager, apkPath = cacheApk.absolutePath, installedPkg = null)
            }.getOrDefault(emptySet())
            if (archiveCerts.isEmpty() || (installedCerts.isNotEmpty() && installedCerts.intersect(archiveCerts).isEmpty())) {
                cacheApk.delete()
                AppLogger.error("UpdateChecker", "Downloaded APK signature mismatch; aborting install")
                error("Update APK signature does not match installed MountX certificate")
            }
            AppLogger.info("UpdateChecker", "Verified update APK signature (${archiveCerts.first().take(12)}…, ${sha256OfFile(cacheApk).take(12)}…)")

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
