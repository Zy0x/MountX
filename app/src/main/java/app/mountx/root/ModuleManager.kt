package app.mountx.root

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Environment
import app.mountx.R
import app.mountx.data.model.RootSolution
import app.mountx.util.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Manager for installing, enabling, and exporting MountX Magisk/KernelSU/APatch modules.
 */
object ModuleManager {

    private const val TAG = "ModuleManager"
    private const val MODULE_DIR = "/data/adb/modules/MountX"
    private const val ALT_MODULE_DIR = "/data/adb/modules/Mountify"

    /**
     * Checks if the module directory exists but is disabled via 'disable' flag.
     */
    suspend fun isModuleDisabled(): Boolean = withContext(Dispatchers.IO) {
        val check = RootShell.exec("[ -d '$MODULE_DIR' -a -f '$MODULE_DIR/disable' ] && echo 1 || echo 0")
        check.output.trim() == "1"
    }

    /**
     * Re-enables a disabled module by deleting the disable/remove markers.
     */
    suspend fun enableModule(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            RootShell.exec("rm -f $MODULE_DIR/disable $MODULE_DIR/remove $ALT_MODULE_DIR/disable $ALT_MODULE_DIR/remove")
            RootDetector.getRootAndModuleInfo(forceRefresh = true)
            AppLogger.success(TAG, "Module re-enabled successfully")
        }
    }

    /**
     * Recursively copies assets from an assets subfolder into a local target directory.
     */
    private fun copyAssetFolderRecursively(context: Context, assetPath: String, targetDir: File) {
        val items = context.assets.list(assetPath) ?: emptyArray()
        if (items.isEmpty()) {
            // It's a file
            context.assets.open(assetPath).use { input ->
                FileOutputStream(targetDir).use { output ->
                    input.copyTo(output)
                }
            }
        } else {
            // It's a directory
            targetDir.mkdirs()
            for (item in items) {
                val subAsset = if (assetPath.isEmpty()) item else "$assetPath/$item"
                val subTarget = File(targetDir, item)
                copyAssetFolderRecursively(context, subAsset, subTarget)
            }
        }
    }

    /**
     * Recursively writes files from an assets subfolder into a ZipOutputStream.
     */
    private fun zipAssetFolderRecursively(context: Context, assetPath: String, zos: ZipOutputStream, zipPrefix: String = "") {
        val items = context.assets.list(assetPath) ?: emptyArray()
        if (items.isEmpty()) {
            // File
            val entryName = if (zipPrefix.isEmpty()) assetPath.substringAfterLast("/") else zipPrefix
            zos.putNextEntry(ZipEntry(entryName))
            context.assets.open(assetPath).use { it.copyTo(zos) }
            zos.closeEntry()
        } else {
            // Directory
            for (item in items) {
                val subAsset = if (assetPath.isEmpty()) item else "$assetPath/$item"
                val subPrefix = if (zipPrefix.isEmpty()) item else "$zipPrefix/$item"
                zipAssetFolderRecursively(context, subAsset, zos, subPrefix)
            }
        }
    }

    /**
     * Directly installs the module files into /data/adb/modules/MountX via Root.
     * This provides instant zero-reboot activation for active tools and persists on boot.
     */
    suspend fun installModuleDirectly(context: Context): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cacheDir = File(context.cacheDir, "module_staging")
            cacheDir.deleteRecursively()
            cacheDir.mkdirs()

            // Copy entire module assets folder recursively
            copyAssetFolderRecursively(context, "module", cacheDir)

            // Staging dir to root destination
            val stagingPath = cacheDir.absolutePath
            val installCmd = """
                mkdir -p $MODULE_DIR
                # 1. Preserve existing user configuration if already present
                [ -f "$MODULE_DIR/config.conf" ] && cp -f "$MODULE_DIR/config.conf" /data/local/tmp/mountx_cfg.bak 2>/dev/null || true
                [ -f "$MODULE_DIR/gamelist.conf" ] && cp -f "$MODULE_DIR/gamelist.conf" /data/local/tmp/mountx_game.bak 2>/dev/null || true
                [ -f "$MODULE_DIR/mountpoints.conf" ] && cp -f "$MODULE_DIR/mountpoints.conf" /data/local/tmp/mountx_mp.bak 2>/dev/null || true

                # 1b. Gracefully terminate running background watchdog daemon before file sync
                # This ensures the shell interpreter does not read corrupted byte offsets during file replacement
                if [ -f "/dev/.mountx_service.pid" ]; then
                    _old_pid=$(cat /dev/.mountx_service.pid 2>/dev/null | tr -d ' \r\t\n')
                    [ -n "${'$'}_old_pid" ] && kill -9 "${'$'}_old_pid" 2>/dev/null || true
                    rm -f /dev/.mountx_service.pid 2>/dev/null || true
                fi
                for _sp in ${'$'}(pgrep -f "$MODULE_DIR/service.sh" 2>/dev/null) ${'$'}(pgrep -f "$ALT_MODULE_DIR/service.sh" 2>/dev/null); do
                    case "${'$'}_sp" in ""|"${'$'}${'$'}"|"${'$'}PPID") continue ;; esac
                    kill -9 "${'$'}_sp" 2>/dev/null || true
                done

                cp -rf $stagingPath/* $MODULE_DIR/

                # 2. Restore preserved user configuration, or populate active/detected external partition on fresh install
                _had_cfg=0
                if [ -f /data/local/tmp/mountx_cfg.bak ]; then
                    cp -f /data/local/tmp/mountx_cfg.bak "$MODULE_DIR/config.conf"
                    rm -f /data/local/tmp/mountx_cfg.bak
                    _had_cfg=1
                fi
                [ -f /data/local/tmp/mountx_game.bak ] && { cp -f /data/local/tmp/mountx_game.bak "$MODULE_DIR/gamelist.conf"; rm -f /data/local/tmp/mountx_game.bak; } || true
                [ -f /data/local/tmp/mountx_mp.bak ] && { cp -f /data/local/tmp/mountx_mp.bak "$MODULE_DIR/mountpoints.conf"; rm -f /data/local/tmp/mountx_mp.bak; } || true

                if [ "${'$'}_had_cfg" -eq 0 ] && [ -f "$MODULE_DIR/config.conf" ]; then
                    _act_dev=${'$'}(awk '$2 == "/data/sdext2" { print $1; exit }' /proc/mounts 2>/dev/null)
                    if [ -n "${'$'}_act_dev" ] && [ -b "${'$'}_act_dev" ]; then
                        _act_fs=${'$'}(awk '$2 == "/data/sdext2" { print $3; exit }' /proc/mounts 2>/dev/null)
                        sed -i "s|^SD_BLOCK=.*|SD_BLOCK=${'$'}_act_dev|" "$MODULE_DIR/config.conf" 2>/dev/null || true
                        [ -n "${'$'}_act_fs" ] && sed -i "s|^FS_TYPE=.*|FS_TYPE=${'$'}_act_fs|" "$MODULE_DIR/config.conf" 2>/dev/null || true
                    fi
                fi

                # 3. Zero-Residue Policy: Purge installation-only files and legacy artifacts
                rm -rf $MODULE_DIR/META-INF $MODULE_DIR/webroot 2>/dev/null || true
                rm -f $MODULE_DIR/customize.sh $MODULE_DIR/MountX.apk /data/adb/modules_update/MountX/MountX.apk 2>/dev/null || true
                rm -f $MODULE_DIR/*.bak* $MODULE_DIR/*.tmp $MODULE_DIR/mountx_watchdog.log 2>/dev/null || true
                rm -rf /data/adb/modules/Mountify /data/adb/modules_update/Mountify 2>/dev/null || true
                rm -f /data/local/tmp/MountX* /data/local/tmp/mountx* 2>/dev/null || true

                rm -f $MODULE_DIR/disable $MODULE_DIR/remove
                chmod -R 755 $MODULE_DIR
                chmod 644 $MODULE_DIR/module.prop $MODULE_DIR/config.conf $MODULE_DIR/banner.png $MODULE_DIR/action_icon.png $MODULE_DIR/sepolicy.rule 2>/dev/null || true
                chmod 755 $MODULE_DIR/service.sh $MODULE_DIR/uninstall.sh $MODULE_DIR/post-fs-data.sh $MODULE_DIR/action.sh 2>/dev/null || true
                if [ -d "$MODULE_DIR/bin" ]; then
                    chmod -R 755 "$MODULE_DIR/bin" 2>/dev/null || true
                    if [ -f "$MODULE_DIR/bin/busybox" ]; then
                        chmod 755 "$MODULE_DIR/bin/busybox" 2>/dev/null || true
                        for tool in fstrim awk flock blkid losetup fdisk tar; do
                            [ ! -e "$MODULE_DIR/bin/${'$'}tool" ] && ln -sf "$MODULE_DIR/bin/busybox" "$MODULE_DIR/bin/${'$'}tool" 2>/dev/null || true
                        done
                    fi
                    if [ -x "/system/bin/make_f2fs" ] && [ ! -e "$MODULE_DIR/bin/mkfs.f2fs" ]; then
                        ln -sf "/system/bin/make_f2fs" "$MODULE_DIR/bin/mkfs.f2fs" 2>/dev/null || true
                    fi
                fi
                chcon -R u:object_r:magisk_file:s0 $MODULE_DIR 2>/dev/null || chcon -R u:object_r:adb_data_file:s0 $MODULE_DIR 2>/dev/null || true

                # 4. Zero-Reboot Live Daemon Relaunch (detached stdin/stdout/stderr so libsu returns immediately)
                if [ -f "$MODULE_DIR/service.sh" ]; then
                    if command -v setsid >/dev/null 2>&1; then
                        setsid /system/bin/sh "$MODULE_DIR/service.sh" </dev/null >/dev/null 2>&1 &
                    else
                        nohup /system/bin/sh "$MODULE_DIR/service.sh" </dev/null >/dev/null 2>&1 &
                    fi
                fi
            """.trimIndent()

            val res = RootShell.exec(installCmd)
            cacheDir.deleteRecursively()

            if (!res.isSuccess) {
                throw IllegalStateException(context.getString(app.mountx.R.string.module_err_copy_files, res.stderr.joinToString(" ")))
            }

            // Also execute Magisk / KSU / APatch CLI if available for registry sync
            val rootInfo = RootDetector.getRootAndModuleInfo(forceRefresh = true)
            when (rootInfo.rootSolution) {
                RootSolution.MAGISK -> {
                    RootShell.exec("magisk --post-fs-data 2>/dev/null || true")
                }
                RootSolution.KERNELSU -> {
                    RootShell.exec("KSUD_BIN=${'$'}(command -v ksud 2>/dev/null || ([ -x /data/adb/ksud ] && echo /data/adb/ksud) || ([ -x /data/adb/ksu/bin/ksud ] && echo /data/adb/ksu/bin/ksud)); [ -n \"${'$'}KSUD_BIN\" ] && \"${'$'}KSUD_BIN\" module enable MountX 2>/dev/null || true")
                }
                RootSolution.APATCH -> {
                    RootShell.exec("APD_BIN=${'$'}(command -v apd 2>/dev/null || ([ -x /data/adb/apd ] && echo /data/adb/apd)); [ -n \"${'$'}APD_BIN\" ] && \"${'$'}APD_BIN\" module enable MountX 2>/dev/null || true")
                }
                else -> {}
            }

            RootDetector.getRootAndModuleInfo(forceRefresh = true)
            AppLogger.success(TAG, "MountX module installed and activated directly via Root")
            context.getString(R.string.module_install_direct_success)
        }
    }

    internal fun shouldSyncBundledModule(
        installedVersionCode: Int,
        currentVersionCode: Int,
        binExists: Boolean,
        bundledSizes: Map<String, Long>,
        installedSizes: Map<String, Long>,
        bundledHashes: Map<String, String> = emptyMap(),
        installedHashes: Map<String, String> = emptyMap()
    ): Boolean {
        if (!binExists || installedVersionCode < currentVersionCode) return true
        if (installedVersionCode > currentVersionCode) return false
        if (bundledHashes.isNotEmpty() && installedHashes.isNotEmpty()) {
            val hashChanged = bundledHashes.any { (name, bundledHash) ->
                bundledHash.isNotEmpty() && bundledHash != (installedHashes[name] ?: "")
            }
            if (hashChanged) return true
        }
        return bundledSizes.any { (name, bundledSize) ->
            bundledSize > 0L && bundledSize != (installedSizes[name] ?: 0L)
        }
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * Checks if the module is installed in /data/adb/modules/MountX.
     * If installed but outdated (versionCode < app versionCode) or modified/broken,
     * quietly synchronizes the module files and reloads service.sh without requiring reboot.
     */
    suspend fun checkAndSyncModuleSilently(context: Context): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val propPath = "$MODULE_DIR/module.prop"
            val exists = RootShell.exists(propPath)
            if (!exists) {
                // Also check ALT_MODULE_DIR
                if (RootShell.exists("$ALT_MODULE_DIR/module.prop")) {
                    installModuleDirectly(context)
                    return@runCatching true
                }
                return@runCatching false
            }

            val propOut = RootShell.execForOutput("cat \"$propPath\" 2>/dev/null")
            val installedVersionCode = propOut.lines()
                .firstOrNull { it.startsWith("versionCode=") }
                ?.substringAfter("=")
                ?.trim()
                ?.toIntOrNull() ?: 0

            val currentVersionCode = app.mountx.BuildConfig.VERSION_CODE
            val propLines = propOut.lines().map { it.trim() }
            val hasMediaMetadata = propLines.any { it == "banner=banner.png" } &&
                propLines.any { it == "actionIcon=action_icon.png" }
            val binExists = hasMediaMetadata &&
                RootShell.exists("$MODULE_DIR/bin/busybox") &&
                RootShell.exists("$MODULE_DIR/post-fs-data.sh") &&
                RootShell.exists("$MODULE_DIR/service.sh") &&
                RootShell.exists("$MODULE_DIR/sepolicy.rule") &&
                RootShell.exists("$MODULE_DIR/action.sh") &&
                RootShell.exists("$MODULE_DIR/uninstall.sh") &&
                RootShell.exists("$MODULE_DIR/banner.png") &&
                RootShell.exists("$MODULE_DIR/action_icon.png")
            val hasInstallerResidue = RootShell.exists("$MODULE_DIR/customize.sh") ||
                RootShell.exists("$MODULE_DIR/META-INF") ||
                RootShell.exists("$MODULE_DIR/MountX.apk") ||
                RootShell.exists("$MODULE_DIR/webroot") ||
                RootShell.exec("ls \"$MODULE_DIR\"/*.bak* \"$MODULE_DIR\"/*.tmp >/dev/null 2>&1").isSuccess

            if (hasInstallerResidue) {
                AppLogger.info(TAG, "Purging legacy installer residue from module directory (Zero-Residue Policy)")
                RootShell.exec("rm -rf $MODULE_DIR/META-INF $MODULE_DIR/webroot $MODULE_DIR/customize.sh $MODULE_DIR/MountX.apk /data/adb/modules_update/MountX/MountX.apk $MODULE_DIR/*.bak* $MODULE_DIR/*.tmp $MODULE_DIR/mountx_watchdog.log /data/local/tmp/MountX* /data/local/tmp/mountx* 2>/dev/null || true")
            }

            // Sync script and visual asset edits even without versionCode bump, but NEVER downgrade a newer flashed module.
            val trackedScripts = listOf("service.sh", "post-fs-data.sh", "sepolicy.rule", "action.sh", "uninstall.sh", "banner.png", "action_icon.png")
            val bundledBytes = if (installedVersionCode <= currentVersionCode) {
                trackedScripts.associateWith { script ->
                    runCatching {
                        context.assets.open("module/$script").use { it.readBytes() }
                    }.getOrNull()
                }
            } else {
                emptyMap()
            }
            val bundledSizes = bundledBytes.mapValues { (_, bytes) -> bytes?.size?.toLong() ?: 0L }
            val bundledHashes = bundledBytes.mapValues { (_, bytes) -> bytes?.let(::sha256Hex) ?: "" }

            val installedSizes: Map<String, Long>
            val installedHashes: Map<String, String>
            if (installedVersionCode <= currentVersionCode) {
                val targetArgs = trackedScripts.joinToString(" ") { "\"$MODULE_DIR/$it\"" }
                val sizeOut = RootShell.execForOutput("stat -c '%n|%s' $targetArgs 2>/dev/null")
                installedSizes = sizeOut.lines().mapNotNull { line ->
                    val sep = line.lastIndexOf('|')
                    if (sep > 0) line.substring(0, sep).trim().removePrefix("$MODULE_DIR/") to (line.substring(sep + 1).trim().toLongOrNull() ?: 0L)
                    else null
                }.toMap()

                val hashOut = RootShell.execForOutput("sha256sum $targetArgs 2>/dev/null")
                installedHashes = hashOut.lines().mapNotNull { line ->
                    val parts = line.trim().split(Regex("\\s+"), limit = 2)
                    if (parts.size == 2 && parts[0].length == 64) {
                        parts[1].trim().removePrefix("$MODULE_DIR/") to parts[0].lowercase()
                    } else null
                }.toMap()
            } else {
                AppLogger.info(
                    TAG,
                    "Installed module ($installedVersionCode) is newer than APK ($currentVersionCode); skipping asset overwrite to prevent downgrade"
                )
                installedSizes = emptyMap()
                installedHashes = emptyMap()
            }

            // Check if service daemon is alive
            val isDaemonRunning = RootShell.exec("pgrep -f '$MODULE_DIR/service.sh' >/dev/null 2>&1").isSuccess

            val isOutdated = shouldSyncBundledModule(
                installedVersionCode = installedVersionCode,
                currentVersionCode = currentVersionCode,
                binExists = binExists,
                bundledSizes = bundledSizes,
                installedSizes = installedSizes,
                bundledHashes = bundledHashes,
                installedHashes = installedHashes
            )

            if (isOutdated) {
                RootShell.awaitServiceMountCycleIfActive(waitForWatchdogUnlockGrace = false)
                AppLogger.info(TAG, "Syncing outdated or modified module: installed=$installedVersionCode, current=$currentVersionCode, binExists=$binExists")
                installModuleDirectly(context)
                true
            } else if (!isDaemonRunning && !isModuleDisabled()) {
                // Daemon died or was killed - revive it cleanly with live reload
                AppLogger.info(TAG, "Reviving dormant root watchdog daemon...")
                RootShell.exec("(command -v setsid >/dev/null 2>&1 && setsid /system/bin/sh \"$MODULE_DIR/service.sh\" </dev/null >/dev/null 2>&1 &) || nohup /system/bin/sh \"$MODULE_DIR/service.sh\" </dev/null >/dev/null 2>&1 &")
                true
            } else {
                hasInstallerResidue
            }
        }
    }

    /**
     * Builds a flashable Magisk/KernelSU ZIP file containing the module files,
     * META-INF, customize.sh, banner.png, action_icon.png, and the running companion MountX.apk.
     * Saves the ZIP file to the external Downloads directory.
     */
    suspend fun exportModuleZip(context: Context): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val downloadDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!downloadDir.exists()) downloadDir.mkdirs()

            val targetZip = File(downloadDir, "MountX-Module-v${app.mountx.BuildConfig.VERSION_NAME}.zip")

            FileOutputStream(targetZip).use { fos ->
                ZipOutputStream(fos).use { zos ->
                    // 1. Recursively add all module assets (service.sh, module.prop, customize.sh, banner.png, META-INF/...)
                    zipAssetFolderRecursively(context, "module", zos, "")

                    // 2. Add companion MountX.apk from running package so the ZIP is fully self-contained
                    try {
                        val appSourceApk = File(context.applicationInfo.sourceDir)
                        if (appSourceApk.exists() && appSourceApk.canRead()) {
                            zos.putNextEntry(ZipEntry("MountX.apk"))
                            appSourceApk.inputStream().use { it.copyTo(zos) }
                            zos.closeEntry()
                            AppLogger.info(TAG, "Bundled companion MountX.apk into module ZIP (${appSourceApk.length() / 1024 / 1024} MB)")
                        }
                    } catch (e: Exception) {
                        AppLogger.warn(TAG, "Could not bundle running APK into module ZIP: ${e.message}")
                    }
                }
            }

            // Inform media scanner so user sees it in file manager right away
            MediaScannerConnection.scanFile(
                context,
                arrayOf(targetZip.absolutePath),
                arrayOf("application/zip"),
                null
            )

            AppLogger.success(TAG, "Module ZIP exported to: ${targetZip.absolutePath}")
            targetZip
        }
    }
}
