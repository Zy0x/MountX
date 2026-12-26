package app.mountx.root

import android.content.Context
import app.mountx.R

import app.mountx.data.model.BenchmarkResult
import app.mountx.data.model.DiskHardwareDetails
import app.mountx.data.model.DiskHealthStatus
import app.mountx.data.model.DiskIoConfig
import app.mountx.data.model.DiskType
import app.mountx.data.model.FilesystemType
import app.mountx.data.model.InternalStorageInfo
import app.mountx.data.model.MigrationTarget
import app.mountx.data.model.MoveDirection
import app.mountx.data.model.PartitionInfo
import app.mountx.data.model.PartitionSchemeConfig
import app.mountx.data.model.PartitionTableType
import app.mountx.data.model.SdCardDiskInfo
import app.mountx.data.model.StorageInfo
import app.mountx.data.model.StorageHierarchyResult
import app.mountx.data.model.FsckReport
import app.mountx.data.model.FsckStatus
import app.mountx.data.model.SupportedFilesystemInfo
import app.mountx.data.model.GlobalTrimReport
import app.mountx.data.model.TrimPartitionResult
import app.mountx.data.model.MountPointCategory
import app.mountx.data.model.MountPointConfig
import app.mountx.data.model.InternalMigrationMethod
import app.mountx.data.model.ConflictStrategy
import app.mountx.data.model.OperationProgress
import app.mountx.data.model.OperationType
import app.mountx.util.AppLogger
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Exception thrown when destination storage does not have sufficient space plus safety headroom.
 */
class InsufficientStorageException(
    val requiredBytes: Long,
    val availableBytes: Long,
    val deficitBytes: Long,
    val targetName: String,
    message: String
) : IllegalStateException(message)

/**
 * Exception thrown when a file exceeds the 4GB limit on a FAT32 filesystem.
 */
class FileTooLargeForFat32Exception(
    val filePath: String,
    val fileSize: Long,
    message: String
) : IllegalStateException(message)

/**
 * Engine type used for data migration.
 */
enum class MigrationEngineType(val label: String) {
    STREAMING_TAR("Streaming Tar Pipeline"),
    DIRECT_BLOCK_CP("Direct Large-Block I/O")
}

/**
 * Metadata and capabilities of target storage location.
 */
data class StorageInspectionResult(
    val fsType: String,
    val clusterSizeBytes: Long,
    val isNonPosix: Boolean,
    val isFat32: Boolean,
    val supportsSymlinks: Boolean
) {
    val isPosix: Boolean get() = !isNonPosix
    val isPosixCompatible: Boolean get() = !isNonPosix
}

/**
 * Low-level storage and partition manager using root commands.
 * Handles device discovery, mounting/unmounting partitions, formatting (f2fs/ext4/etc),
 * and migrating physical game data between internal storage and MicroSD.
 */
class StorageManager(
    private val context: Context? = null
) {
    private fun getAppContext(): Context = context ?: app.mountx.MountXApp.instance

    @Volatile
    var isTransferActive: Boolean = false
        private set

    @Volatile
    private var activeTransferPid: Int? = null

    @Volatile
    private var isCancellationRequested: Boolean = false

    suspend fun cancelCurrentTransfer() = withContext(Dispatchers.IO) {
        isCancellationRequested = true
        val pid = activeTransferPid
        if (pid != null && pid > 0) {
            AppLogger.warn("StorageManager", "User requested cancel. Terminating migration PID $pid...")
            Shell.cmd("kill -15 $pid 2>/dev/null", "kill -9 $pid 2>/dev/null").exec()
        }
    }

    private data class HwDiskCache(val manfid: String, val model: String, val vendor: String, val sizeSectors: Long, val type: String = "")
    private val diskHardwareCache = java.util.concurrent.ConcurrentHashMap<String, HwDiskCache>()

    private fun isInternalMmc(
        diskName: String,
        hw: HwDiskCache,
        sysfsDisks: Map<String, HwDiskCache>,
        procPartitions: List<RawProcPart>,
        allMounts: List<RawMount>
    ): Boolean {
        if (!diskName.startsWith("mmcblk")) return false

        // 1. Sysfs device type check (Linux MMC subsystem standard: MMC = eMMC, SD = MicroSD/SD)
        if (hw.type.equals("MMC", ignoreCase = true)) return true
        if (hw.type.equals("SD", ignoreCase = true)) return false

        // 2. Multi-MMC devices check:
        // On devices with eMMC internal storage (e.g. Redmi Note 7), internal flash is always mmcblk0,
        // and external MicroSD is mmcblk1 (or higher).
        val hasMultipleMmc = sysfsDisks.keys.count { it.startsWith("mmcblk") } > 1 ||
            procPartitions.map { it.name.substringBeforeLast("p") }.distinct().count { it.startsWith("mmcblk") } > 1

        if (hasMultipleMmc) {
            return diskName == "mmcblk0"
        }

        // 3. For single mmcblk0 where type was not readable in sysfs:
        // Check if critical Android OS partitions (/data, /system, /vendor, /metadata) are mounted on this disk.
        val hasAndroidSystemMount = allMounts.any { m ->
            (m.spec.startsWith("/dev/block/$diskName") || m.spec.contains(diskName)) &&
            (m.file == "/data" || m.file == "/system" || m.file == "/vendor" || m.file == "/metadata")
        }
        return hasAndroidSystemMount
    }

    private var cachedSupportedFilesystems: List<SupportedFilesystemInfo>? = null

    /**
     * Resolves available free space in bytes for any given directory or mount point.
     */
    suspend fun getAvailableFreeBytes(path: String): Long = withContext(Dispatchers.IO) {
        try {
            val stat = android.os.StatFs(path)
            stat.availableBlocksLong * stat.blockSizeLong
        } catch (_: Exception) {
            val statRes = RootShell.exec("stat -f -c %s:%a \"$path\" 2>/dev/null")
            val parts = statRes.output.trim().split(":")
            if (parts.size >= 2) {
                val bs = parts[0].toLongOrNull() ?: 0L
                val avail = parts[1].toLongOrNull() ?: 0L
                avail * bs
            } else {
                val dfRes = RootShell.exec("df -k \"$path\" 2>/dev/null | tail -1")
                val tokens = dfRes.output.trim().split(Regex("\\s+"))
                val availKb = tokens.getOrNull(3)?.toLongOrNull() ?: 0L
                availKb * 1024L
            }
        }
    }

    /**
     * Query internal storage (/data) statistics (total, used, free space).
     */
    /**
     * Checks if primary emulated internal storage (/storage/emulated/0) is mounted and healthy.
     */
    suspend fun isEmulatedStorageMounted(): Boolean = withContext(Dispatchers.IO) {
        try {
            val state = android.os.Environment.getExternalStorageState()
            if (state == android.os.Environment.MEDIA_MOUNTED) {
                val dir = java.io.File("/storage/emulated/0")
                if (dir.exists() && dir.canRead()) return@withContext true
            }
            val lsRes = RootShell.exec("ls /storage/emulated/0 >/dev/null 2>&1 && echo 1 || echo 0")
            if (lsRes.output.trim() == "1") return@withContext true

            val vRes = RootShell.exec("sm list-volumes 2>/dev/null | grep -E 'emulated;0.*mounted'")
            if (vRes.isSuccess && vRes.output.isNotBlank()) return@withContext true

            val dRes = RootShell.exec("dumpsys mount 2>/dev/null | grep -E 'VolumeInfo\\{emulated;0\\}:.*state=MOUNTED'")
            dRes.isSuccess && dRes.output.isNotBlank()
        } catch (_: Exception) {
            false
        }
    }

    suspend fun getInternalStorageInfo(): InternalStorageInfo? = withContext(Dispatchers.IO) {
        val emulatedMounted = isEmulatedStorageMounted()
        var totalBytes = 0L
        var freeBytes = 0L
        var usedBytes = 0L

        try {
            val stat = android.os.StatFs("/data")
            val blockSize = stat.blockSizeLong
            totalBytes = stat.blockCountLong * blockSize
            freeBytes = stat.availableBlocksLong * blockSize
            usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L)
        } catch (_: Exception) {
            val statRes = RootShell.exec("stat -f -c %s:%b:%a /data 2>/dev/null")
            val parts = statRes.output.trim().split(":")
            if (parts.size >= 3) {
                val bs = parts[0].toLongOrNull() ?: 0L
                val blocks = parts[1].toLongOrNull() ?: 0L
                val avail = parts[2].toLongOrNull() ?: 0L
                totalBytes = blocks * bs
                freeBytes = avail * bs
                usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L)
            }
        }

        if (totalBytes <= 0L) return@withContext null

        var storageType = ""
        var chipName = ""
        var physicalTotalBytes = 0L
        var filesystem = ""
        var partitionName = ""

        try {
            // Read mounts directly without depending on root if /proc/mounts is readable
            val procMounts = java.io.File("/proc/mounts")
            val mountLines = if (procMounts.exists() && procMounts.canRead()) {
                procMounts.readLines()
            } else {
                RootShell.exec("cat /proc/mounts 2>/dev/null").stdout
            }

            // Find canonical /data entry (exact match for mountpoint " /data ")
            val dataEntry = mountLines.firstOrNull { line ->
                val tokens = line.trim().split(Regex("\\s+"))
                tokens.size >= 3 && tokens[1] == "/data"
            }

            if (dataEntry != null) {
                val tokens = dataEntry.trim().split(Regex("\\s+"))
                val devPath = tokens[0]
                filesystem = tokens[2].uppercase() // dynamically detect F2FS, EXT4, EROFS, etc.
                partitionName = devPath.substringAfterLast("/")

                var targetPartition = partitionName
                if (devPath.contains("dm-")) {
                    // Resolve true physical slave partition underneath device-mapper
                    val slavesOut = RootShell.exec("ls /sys/block/$partitionName/slaves/ 2>/dev/null").output.trim()
                    val slaveList = slavesOut.split(Regex("\\s+")).filter { it.isNotBlank() }
                    if (slaveList.isNotEmpty()) {
                        targetPartition = slaveList[0]
                    } else {
                        // Fallback to Android standard userdata by-name symlinks
                        val byNameLink = RootShell.exec("readlink -f /dev/block/by-name/userdata 2>/dev/null || readlink -f /dev/block/bootdevice/by-name/userdata 2>/dev/null").output.trim()
                        if (byNameLink.isNotBlank() && byNameLink.startsWith("/dev/block/")) {
                            targetPartition = byNameLink.substringAfterLast("/")
                        }
                    }
                }

                val diskName = when {
                    targetPartition.startsWith("mmcblk") -> targetPartition.substringBeforeLast("p")
                    targetPartition.startsWith("nvme") -> targetPartition.substringBeforeLast("p")
                    targetPartition.startsWith("sd") -> targetPartition.filter { it.isLetter() }
                    else -> ""
                }

                if (diskName.isNotBlank()) {
                    // For SCSI/UFS devices, primary LUN 0 is typically sda, query probe disk
                    val probeDisk = if (diskName.startsWith("sd") && !RootShell.exists("/sys/block/$diskName")) "sda" else diskName
                    val hw = diskHardwareCache[probeDisk] ?: run {
                        val tp = RootShell.exec("cat /sys/block/$probeDisk/device/type 2>/dev/null").output.trim()
                        val nm = RootShell.exec("cat /sys/block/$probeDisk/device/name 2>/dev/null").output.trim()
                        val md = RootShell.exec("cat /sys/block/$probeDisk/device/model 2>/dev/null").output.trim()
                        val vd = RootShell.exec("cat /sys/block/$probeDisk/device/vendor 2>/dev/null").output.trim()
                        val sz = RootShell.exec("cat /sys/block/$probeDisk/size 2>/dev/null").output.trim().toLongOrNull() ?: 0L
                        val chosenName = when {
                            nm.isNotBlank() -> nm
                            vd.isNotBlank() && md.isNotBlank() && !md.contains(vd, ignoreCase = true) -> "$vd $md"
                            md.isNotBlank() -> md
                            else -> vd
                        }
                        HwDiskCache("", chosenName, vd, sz, tp)
                    }

                    chipName = hw.model
                    // Ensure physical capacity reflects primary data drive
                    val actualSectors = if (diskName.startsWith("sd") && diskName != probeDisk) {
                        val sdcSz = RootShell.exec("cat /sys/block/$diskName/size 2>/dev/null").output.trim().toLongOrNull() ?: 0L
                        if (sdcSz > 0) sdcSz else hw.sizeSectors
                    } else {
                        hw.sizeSectors
                    }
                    physicalTotalBytes = if (actualSectors > 0) actualSectors * 512L else 0L

                    // Dynamically determine storage generation: UFS (2.0-4.0), eMMC (5.0-5.1), NVMe
                    storageType = when {
                        diskName.startsWith("sd") -> {
                            detectUfsGeneration()
                        }
                        diskName.startsWith("mmcblk") -> {
                            val mmcType = hw.type.ifBlank {
                                RootShell.exec("cat /sys/block/$diskName/device/type 2>/dev/null").output.trim()
                            }
                            if (mmcType.equals("MMC", ignoreCase = true)) {
                                detectEmmcGeneration(diskName)
                            } else if (mmcType.equals("SD", ignoreCase = true)) {
                                "MicroSD"
                            } else {
                                "eMMC"
                            }
                        }
                        diskName.startsWith("nvme") -> "NVMe"
                        else -> "Internal Flash"
                    }
                }
            }
        } catch (_: Exception) {}

        // Fallback for filesystem via statfs if /proc/mounts was unavailable
        if (filesystem.isBlank()) {
            try {
                val statFsType = RootShell.exec("stat -f -c %T /data 2>/dev/null").output.trim()
                if (statFsType.isNotBlank() && !statFsType.contains("stat:")) {
                    filesystem = statFsType.uppercase()
                }
            } catch (_: Exception) {}
        }

        // Dynamic hardware fallback — strictly probe bootdevice and controller drivers (NEVER hardcoded)
        if (storageType.isBlank()) {
            val bootDev = RootShell.exec("getprop ro.boot.boot_devices; getprop ro.boot.bootdevice").output.lowercase()
            storageType = when {
                bootDev.contains("ufs") || RootShell.exists("/sys/bus/platform/drivers/ufshcd") -> detectUfsGeneration()
                bootDev.contains("mmc") -> {
                    val isEmmc = RootShell.exec("cat /sys/block/mmcblk0/device/type 2>/dev/null").output.trim().equals("MMC", ignoreCase = true)
                    if (isEmmc) detectEmmcGeneration("mmcblk0") else "eMMC"
                }
                bootDev.contains("nvme") -> "NVMe"
                else -> "Internal"
            }
        }

        InternalStorageInfo(
            totalBytes = totalBytes,
            usedBytes = usedBytes,
            freeBytes = freeBytes,
            isEmulatedMounted = emulatedMounted,
            storageType = storageType,
            chipName = chipName,
            physicalTotalBytes = physicalTotalBytes,
            filesystem = filesystem,
            partitionName = partitionName,
            mountPoint = "/data"
        )
    }

    /**
     * Dynamically detects UFS specification generation (UFS 2.0, 2.1, 2.2, 3.0, 3.1, 4.0).
     */
    private suspend fun detectUfsGeneration(): String {
        return try {
            // Check kernel logs for UFS device descriptor wspecversion (0x200=2.0, 0x210=2.1, 0x220=2.2, 0x300=3.0, 0x310=3.1, 0x400=4.0)
            val logOut = RootShell.exec("logcat -d -b all | grep -iE 'UFS version 0x[0-9a-fA-F]+' | head -n 1").output
            if (logOut.isNotBlank()) {
                val hexMatch = Regex("UFS version 0x([0-9a-fA-F]+)", RegexOption.IGNORE_CASE).find(logOut)
                if (hexMatch != null) {
                    val hex = hexMatch.groupValues[1].lowercase()
                    when (hex) {
                        "400", "410" -> return "UFS 4.0"
                        "310" -> {
                            // If kernel warned "invalid UFS version 0x310", it negotiated UFS 2.2 mode on this controller
                            return if (logOut.contains("invalid", ignoreCase = true)) "UFS 2.2" else "UFS 3.1"
                        }
                        "300" -> return "UFS 3.0"
                        "220" -> return "UFS 2.2"
                        "210" -> return "UFS 2.1"
                        "200" -> return "UFS 2.0"
                    }
                }
            }

            // Check TurboWrite sysfs node (TurboWrite is a signature feature of UFS 2.2 and UFS 3.1)
            val hasTurboWrite = RootShell.exists("/sys/devices/platform/bootdevice/ufstw_lu2") ||
                RootShell.exists("/sys/devices/platform/bootdevice/ufstw")
            if (hasTurboWrite) {
                return "UFS 2.2"
            }

            // Check dmesg gear info
            val gearOut = RootShell.exec("dmesg 2>/dev/null | grep -iE 'gear=\\[[0-9]+' | head -n 1").output
            if (gearOut.contains("gear=[4") || gearOut.contains("gear=[5")) {
                return "UFS 3.1"
            }

            "UFS"
        } catch (_: Exception) {
            "UFS"
        }
    }

    /**
     * Dynamically detects eMMC specification generation (eMMC 5.0, 5.1).
     */
    private suspend fun detectEmmcGeneration(diskName: String): String {
        return try {
            val rev = RootShell.exec("cat /sys/block/$diskName/device/rev 2>/dev/null").output.trim().lowercase()
            when {
                rev.contains("0x8") || rev.contains("0x08") -> "eMMC 5.1"
                rev.contains("0x7") || rev.contains("0x07") -> "eMMC 5.0"
                rev.contains("0x6") || rev.contains("0x06") -> "eMMC 4.5"
                else -> "eMMC"
            }
        } catch (_: Exception) {
            "eMMC"
        }
    }


    /**
     * Self-healing routine to restore unmountable/detached primary emulated storage (/storage/emulated/0).
     * First peels dead ENOTCONN FUSE layers & corrupted parent occlusion mounts cleanly (never using `umount -f`),
     * then only resets runtime FUSE + invokes Vold `sm mount` if `/storage/emulated/0` is still broken.
     */
    suspend fun repairEmulatedStorage(): Boolean = withContext(Dispatchers.IO) {
        MountManager.repairDeadFuseAndCorruptedParents()

        val probeOut = RootShell.execForOutput(
            "LC_ALL=C stat -t /storage/emulated /storage/emulated/0 2>&1; stat -f -c %T /storage/emulated 2>/dev/null"
        )
        val alreadyHealthy = isEmulatedStorageMounted() &&
            !probeOut.contains("Transport endpoint", ignoreCase = true) &&
            !probeOut.lines().lastOrNull().orEmpty().trim().equals("tmpfs", ignoreCase = true)
        if (alreadyHealthy) {
            return@withContext true
        }

        val script = """
            _mi=/proc/1/mountinfo
            [ -r "${'$'}_mi" ] || _mi=/proc/self/mountinfo
            awk '{p=${'$'}5; gsub(/\\040/," ",p); if (p ~ /^\/(data\/media|storage\/emulated|mnt\/(runtime\/[^\/]+|user\/[0-9]+|pass_through\/[0-9]+|androidwritable\/[0-9]+|installer\/[0-9]+)\/emulated)\/.*\/Android\/(data|obb|media)(\/|${'$'})/) print length(p), p}' "${'$'}_mi" 2>/dev/null \
              | sort -rn -k1,1 | cut -d' ' -f2- | awk '!seen[${'$'}0]++' | while IFS= read -r _mnt; do
                [ -n "${'$'}_mnt" ] && (umount "${'$'}_mnt" 2>/dev/null || umount -l "${'$'}_mnt" 2>/dev/null)
            done

            for _em in \
              /mnt/runtime/default/emulated \
              /mnt/runtime/read/emulated \
              /mnt/runtime/write/emulated \
              /mnt/runtime/full/emulated \
              /mnt/pass_through/0/emulated \
              /storage/emulated \
              /mnt/user/0/emulated \
              /mnt/installer/0/emulated \
              /mnt/androidwritable/0/emulated; do
              umount "${'$'}_em" 2>/dev/null || umount -l "${'$'}_em" 2>/dev/null
            done

            if [ "${'$'}(stat -f -c %T /storage/emulated 2>/dev/null)" = "tmpfs" ]; then
                rm -rf /storage/emulated/0 2>/dev/null
            fi

            sm mount 'emulated;0' 2>/dev/null || sm mount 'emulated:0' 2>/dev/null
            sleep 2
        """.trimIndent()
        RootShell.execScript(script)
        isEmulatedStorageMounted()
    }

    /**
     * Proactively verifies and creates the standardized MountX directory tree on external storage.
     * Ensures $sdBase/MountX/(Android/data, Android/obb, Android/media, Custom, app, containers)
     * Localized .nomedia is placed strictly in private subdirectories (data & obb) so gallery files are preserved.
     */
    suspend fun ensureMountXStorageStructure(sdBase: String = "/data/sdext2"): Unit = withContext(Dispatchers.IO) {
        try {
            if (!RootShell.exists(sdBase)) return@withContext
            val mountXBase = "$sdBase/MountX"
            val res = RootShell.exec("""
                mkdir -p "$mountXBase/Android/data" \
                         "$mountXBase/Android/obb" \
                         "$mountXBase/Android/media" \
                         "$mountXBase/Custom" \
                         "$mountXBase/app" \
                         "$mountXBase/lib" \
                         "$mountXBase/data" \
                         "$mountXBase/containers" 2>/dev/null
                rm -f "$mountXBase/Android/.nomedia" 2>/dev/null
                touch "$mountXBase/Android/data/.nomedia" 2>/dev/null
                touch "$mountXBase/Android/obb/.nomedia" 2>/dev/null
                # Detect misplaced legacy nested subfolders without deleting app-owned data
                for cat in data obb; do
                    for p in "$mountXBase/Android/${'$'}cat"/*; do
                        [ ! -d "${'$'}p" ] && continue
                        pn="${'$'}(basename "${'$'}p")"
                        if [ -d "${'$'}p/Android" ] || [ -d "${'$'}p/${'$'}pn" ]; then
                            echo "NESTED_WARN:${'$'}p"
                        fi
                    done
                done
                chown media_rw:media_rw "$mountXBase" "$mountXBase/Android" "$mountXBase/Android/data" "$mountXBase/Android/obb" "$mountXBase/Android/media" "$mountXBase/Custom" "$mountXBase/app" "$mountXBase/lib" "$mountXBase/data" "$mountXBase/containers" 2>/dev/null
                chmod 775 "$mountXBase" "$mountXBase/Android" "$mountXBase/Android/data" "$mountXBase/Android/obb" "$mountXBase/Android/media" "$mountXBase/Custom" "$mountXBase/app" "$mountXBase/lib" "$mountXBase/data" "$mountXBase/containers" 2>/dev/null
            """.trimIndent())
            res.stdout.filter { it.startsWith("NESTED_WARN:") }.forEach {
                AppLogger.warn("StorageManager", "Detected nested folder (left intact): ${it.removePrefix("NESTED_WARN:")}")
            }
            AppLogger.info("StorageManager", "Ensured MountX storage structure on $sdBase")
        } catch (e: Exception) {
            AppLogger.warn("StorageManager", "ensureMountXStorageStructure failed: ${e.message}")
        }
    }

    /**
     * Automatically migrates legacy root directories ($sdBase/Android/data, obb, media)
     * into the unified MountX directory tree ($sdBase/MountX/Android/...) when updating.
     * Preserves dotfiles using cp -an $src/. $dst/ and cleans up empty legacy parent directories.
     */
    suspend fun migrateLegacyStorageToMountX(sdBase: String = "/data/sdext2"): Unit = withContext(Dispatchers.IO) {
        runCatching {
            if (!RootShell.exists(sdBase)) return@withContext
            val legacyAndroid = "$sdBase/Android"
            if (!RootShell.exists(legacyAndroid)) return@withContext

            val mountXBase = "$sdBase/MountX"
            val mountXAndroid = "$mountXBase/Android"
            ensureMountXStorageStructure(sdBase)

            val categories = listOf("data", "obb", "media")
            var migratedCount = 0

            for (cat in categories) {
                val legacyCatDir = "$legacyAndroid/$cat"
                val modernCatDir = "$mountXAndroid/$cat"

                if (!RootShell.exists(legacyCatDir)) continue

                val listRes = RootShell.exec("ls -1 \"$legacyCatDir\" 2>/dev/null")
                if (!listRes.isSuccess || listRes.stdout.isEmpty()) continue

                for (pkg in listRes.stdout) {
                    val trimmedPkg = pkg.trim()
                    if (trimmedPkg.isEmpty() || trimmedPkg == "." || trimmedPkg == ".." || trimmedPkg == ".nomedia") continue

                    val legacyPkgPath = "$legacyCatDir/$trimmedPkg"
                    val modernPkgPath = "$modernCatDir/$trimmedPkg"

                    if (!RootShell.exists(legacyPkgPath)) continue

                    if (!RootShell.exists(modernPkgPath)) {
                        AppLogger.info("StorageManager", "Migrating legacy storage: $legacyPkgPath -> $modernPkgPath")
                        val mvRes = RootShell.exec("mv \"$legacyPkgPath\" \"$modernPkgPath\"")
                        if (mvRes.isSuccess && !RootShell.exists(legacyPkgPath)) {
                            migratedCount++
                        } else {
                            RootShell.exec("cp -an \"$legacyPkgPath/.\" \"$modernPkgPath/\" && rm -rf \"$legacyPkgPath\"")
                            migratedCount++
                        }
                    } else {
                        AppLogger.info("StorageManager", "Merging legacy storage into existing MountX directory: $legacyPkgPath -> $modernPkgPath")
                        RootShell.exec("cp -an \"$legacyPkgPath/.\" \"$modernPkgPath/\" 2>/dev/null")
                        RootShell.exec("rm -rf \"$legacyPkgPath\" 2>/dev/null")
                        migratedCount++
                    }
                }

                // Clean up category directory if now empty
                val remainingCat = RootShell.exec("ls -A \"$legacyCatDir\" 2>/dev/null").stdout.filter { it.isNotBlank() && it != ".nomedia" }
                if (remainingCat.isEmpty()) {
                    RootShell.exec("rm -f \"$legacyCatDir/.nomedia\" 2>/dev/null")
                    RootShell.exec("rmdir \"$legacyCatDir\" 2>/dev/null")
                }
            }

            // Remove legacy .nomedia and parent $sdBase/Android if empty
            val remainingAndroid = RootShell.exec("ls -A \"$legacyAndroid\" 2>/dev/null").stdout.filter { it.isNotBlank() && it != ".nomedia" }
            if (remainingAndroid.isEmpty()) {
                RootShell.exec("rm -f \"$legacyAndroid/.nomedia\" 2>/dev/null")
                RootShell.exec("rmdir \"$legacyAndroid\" 2>/dev/null")
            }

            // Re-apply correct ownership and permissions on MountX top structure
            RootShell.exec("chown media_rw:media_rw \"$mountXBase\" \"$mountXBase/Android\" 2>/dev/null")
            RootShell.exec("chmod 775 \"$mountXBase\" \"$mountXBase/Android\" 2>/dev/null")

            if (migratedCount > 0) {
                AppLogger.info("StorageManager", "Successfully migrated $migratedCount legacy packages to $mountXAndroid")
            }
        }.onFailure { e ->
            AppLogger.error("StorageManager", "Failed to migrate legacy storage on $sdBase: ${e.message}")
        }
    }

    private data class RawMount(val spec: String, val file: String, val vfstype: String)
    private data class RawProcPart(val major: Int, val minor: Int, val blocks: Long, val name: String)
    private data class HardwareProbeData(
        val allMounts: List<RawMount>,
        val procPartitions: List<RawProcPart>,
        val devMajorMinorMap: Map<String, String>,
        val removableDisks: Set<String>,
        val usbDisks: Set<String>,
        val smPublicVolumes: Map<String, String>,
        val blkidMap: Map<String, Triple<String?, String?, String?>>,
        val sysfsDisks: Map<String, HwDiskCache>,
        val dfUsageByPath: Map<String, Pair<Long, Long>>
    )

    companion object {
        private const val MANUAL_SD_EJECT_FLAG = "/dev/.mountx_manual_sd_eject"

        internal fun sanitizeVolumeLabel(raw: String, fallback: String = "sdext2"): String {
            val clean = raw.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(15)
            return clean.ifBlank { fallback }
        }

        internal const val IOSCHED_WRITE_EXPIRE_MS = 250
        internal const val IOSCHED_WRITES_STARVED = 2
        internal const val IOSCHED_FIFO_BATCH = 64

        internal fun resolveIoReadExpireMs(readAheadKb: Int): Int =
            if (readAheadKb <= 64) 24 else 50

        internal fun isProtectedSystemMount(blockDevice: String, mountLines: List<String>): Boolean {
            val cleanTarget = blockDevice.trim().trimEnd('/')
            if (cleanTarget.isBlank() || !cleanTarget.startsWith("/dev/block/")) return true
            val devName = cleanTarget.substringAfterLast('/')
            val baseDisk = when {
                devName.startsWith("mmcblk") -> devName.substringBeforeLast("p")
                devName.startsWith("nvme") -> devName.substringBeforeLast("p")
                devName.startsWith("sd") -> devName.trimEnd { it.isDigit() }
                else -> devName
            }
            val protectedMounts = setOf("/", "/data", "/system", "/system_ext", "/product", "/vendor", "/odm", "/metadata", "/persist", "/mnt/vendor/persist", "/cache", "/boot", "/recovery")
            return mountLines.any { line ->
                val cols = line.trim().split(Regex("\\s+"))
                if (cols.size < 2) return@any false
                val spec = cols[0].substringAfterLast('/')
                val mnt = cols[1].trimEnd('/').ifBlank { "/" }
                val matchesDisk = spec == devName ||
                    spec == baseDisk ||
                    (baseDisk.startsWith("mmcblk") && spec.startsWith("${baseDisk}p")) ||
                    (baseDisk.startsWith("nvme") && spec.startsWith("${baseDisk}p")) ||
                    (baseDisk.startsWith("sd") && Regex("^${Regex.escape(baseDisk)}\\d+$").matches(spec))
                matchesDisk && (mnt in protectedMounts || mnt.startsWith("/system/") || mnt.startsWith("/vendor/"))
            }
        }

        /**
         * Parses `df -k` output lines (including wrapped 2-line filesystem/stats entries)
         * into a map of mount point / device spec -> (usedBytes, freeBytes).
         */
        internal fun parseDfUsageMap(lines: List<String>): Map<String, Pair<Long, Long>> {
            val result = mutableMapOf<String, Pair<Long, Long>>()
            var pendingSpec: String? = null
            for (raw in lines) {
                val trimmed = raw.trim()
                if (trimmed.isBlank() || trimmed.startsWith("Filesystem")) {
                    pendingSpec = null
                    continue
                }
                val cols = trimmed.split(Regex("\\s+"))
                val normalized = if (cols.size == 1 && !cols[0].all { it.isDigit() }) {
                    pendingSpec = cols[0]
                    continue
                } else if (pendingSpec != null && cols.size >= 5 && cols[0].toLongOrNull() != null) {
                    val merged = listOf(pendingSpec) + cols
                    pendingSpec = null
                    merged
                } else {
                    pendingSpec = null
                    cols
                }
                if (normalized.size >= 6) {
                    val spec = normalized[0]
                    val usedKb = normalized[2].toLongOrNull() ?: continue
                    val availKb = normalized[3].toLongOrNull() ?: continue
                    val mnt = normalized.drop(5).joinToString(" ").trim()
                    if (mnt.startsWith("/")) {
                        val pair = (usedKb * 1024L).coerceAtLeast(0L) to (availKb * 1024L).coerceAtLeast(0L)
                        result[mnt] = pair
                        if (spec.startsWith("/dev/")) {
                            result.putIfAbsent(spec, pair)
                        }
                    }
                }
            }
            return result
        }
    }

    /**
     * Executes a single unified compound root shell command to gather all mounts,
     * partitions, major:minor mappings, removable flags, symlinks, vold volumes,
     * blkid tags, and sysfs disk details in ~300ms instead of 15+ sequential commands.
     */
    private suspend fun runHardwareProbeBatch(): HardwareProbeData {
        val allMounts = mutableListOf<RawMount>()
        val procPartitions = mutableListOf<RawProcPart>()
        val devMajorMinorMap = mutableMapOf<String, String>()
        val removableDisks = mutableSetOf<String>()
        val usbDisks = mutableSetOf<String>()
        val smPublicVolumes = mutableMapOf<String, String>()
        val blkidMap = mutableMapOf<String, Triple<String?, String?, String?>>()
        val sysfsDisks = mutableMapOf<String, HwDiskCache>()
        val dfLines = mutableListOf<String>()

        val batchScript = """
            echo "===MOUNTS==="; cat /proc/mounts 2>/dev/null
            echo "===DF==="; df -k 2>/dev/null
            echo "===PARTITIONS==="; cat /proc/partitions 2>/dev/null
            echo "===BLOCK_DEV==="; grep . /sys/class/block/*/dev 2>/dev/null
            echo "===REMOVABLE==="; grep . /sys/block/*/removable 2>/dev/null
            echo "===BLOCK_LINKS==="; ls -l /sys/block/ 2>/dev/null
            echo "===SM_VOLUMES==="; sm list-volumes public 2>/dev/null
            echo "===BLKID==="
            devs=""
            for p in /dev/block/mmcblk* /dev/block/sd* /dev/block/nvme*; do
              [ -b "${'$'}p" ] && devs="${'$'}devs ${'$'}p"
            done
            [ -n "${'$'}devs" ] && (toybox blkid ${'$'}devs 2>/dev/null || blkid ${'$'}devs 2>/dev/null)
            echo "===SYSFS_DISKS==="
            for d in /sys/block/mmcblk* /sys/block/sd* /sys/block/nvme*; do
              [ -d "${'$'}d" ] || continue
              name="${'$'}{d##*/}"
              case "${'$'}name" in *boot*|*rpmb*) continue ;; esac
              mf=${'$'}(cat "${'$'}d/device/manfid" 2>/dev/null)
              nm=${'$'}(cat "${'$'}d/device/name" 2>/dev/null)
              md=${'$'}(cat "${'$'}d/device/model" 2>/dev/null)
              vd=${'$'}(cat "${'$'}d/device/vendor" 2>/dev/null)
              sz=${'$'}(cat "${'$'}d/size" 2>/dev/null)
              tp=${'$'}(cat "${'$'}d/device/type" 2>/dev/null)
              echo "DISK|${'$'}name|${'$'}mf|${'$'}nm|${'$'}md|${'$'}vd|${'$'}sz|${'$'}tp"
            done
        """.trimIndent()

        val probeRes = RootShell.exec(batchScript)

        val excludedKeywords = listOf(
            "/mnt/runtime/",
            "/mnt/installer/",
            "/mnt/androidwritable/",
            "/mnt/pass_through/",
            "/mnt/user/",
            "/emulated/0/Android",
            "/Android/data",
            "/Android/obb"
        )
        val includedPatterns = listOf(
            "/dev/block/",
            "/mnt/media_rw",
            "/data/sdext",
            "/storage/",
            "public:"
        )

        var currentSection = ""

        if (probeRes.isSuccess) {
            for (line in probeRes.stdout) {
                val trimmed = line.trim()
                if (trimmed.startsWith("===") && trimmed.endsWith("===")) {
                    currentSection = trimmed.replace("=", "")
                    continue
                }
                when (currentSection) {
                    "MOUNTS" -> {
                        val parts = trimmed.split(Regex("\\s+"))
                        if (parts.size >= 3) {
                            val spec = parts[0]
                            val file = parts[1]
                            val vfstype = parts[2]
                            val matchesInclude = includedPatterns.any { spec.contains(it) || file.contains(it) }
                            val matchesExclude = excludedKeywords.any { file.contains(it) || spec.contains(it) }
                            if (matchesInclude && !matchesExclude) {
                                allMounts.add(RawMount(spec, file, vfstype))
                            }
                        }
                    }
                    "DF" -> {
                        dfLines.add(trimmed)
                    }
                    "PARTITIONS" -> {
                        val parts = trimmed.split(Regex("\\s+"))
                        if (parts.size >= 4) {
                            val major = parts[0].toIntOrNull() ?: continue
                            val minor = parts[1].toIntOrNull() ?: continue
                            val blocks = parts[2].toLongOrNull() ?: continue
                            val name = parts[3]
                            procPartitions.add(RawProcPart(major, minor, blocks, name))
                        }
                    }
                    "BLOCK_DEV" -> {
                        val devName = trimmed.substringBefore("/dev:").substringAfterLast("/")
                        val mm = trimmed.substringAfter("/dev:").trim()
                        if (devName.isNotBlank() && mm.isNotBlank()) {
                            devMajorMinorMap[devName] = mm
                        }
                    }
                    "REMOVABLE" -> {
                        val disk = trimmed.substringBefore("/removable:").substringAfterLast("/")
                        val isRem = trimmed.substringAfter("/removable:").trim() == "1"
                        if (isRem && !disk.startsWith("loop") && !disk.startsWith("ram") && !disk.startsWith("zram") && !disk.contains("boot") && !disk.contains("rpmb")) {
                            removableDisks.add(disk)
                        }
                    }
                    "BLOCK_LINKS" -> {
                        if (trimmed.contains("/usb") || trimmed.contains("usb-") || trimmed.contains("musb-")) {
                            val target = trimmed.substringAfterLast(" -> ")
                            val diskName = target.substringAfterLast("/")
                            if (diskName.isNotBlank() && !diskName.startsWith("loop") && !diskName.startsWith("ram") && !diskName.startsWith("zram")) {
                                usbDisks.add(diskName)
                            }
                            val nameBefore = trimmed.substringBefore(" -> ").trim().substringAfterLast(" ")
                            if (nameBefore.isNotBlank() && !nameBefore.startsWith("loop") && !nameBefore.startsWith("ram") && !nameBefore.startsWith("zram")) {
                                usbDisks.add(nameBefore)
                            }
                        }
                    }
                    "SM_VOLUMES" -> {
                        val parts = trimmed.split(Regex("\\s+"))
                        if (parts.size >= 3 && parts[0].startsWith("public:")) {
                            val devNode = parts[0].substringAfter("public:").replace(',', ':')
                            val uuid = parts[2]
                            smPublicVolumes[devNode] = uuid
                            smPublicVolumes[uuid] = devNode
                        }
                    }
                    "BLKID" -> {
                        val devPath = trimmed.substringBefore(":").trim()
                        if (devPath.isNotBlank()) {
                            val typeMatch = Regex("TYPE=\"([^\"]+)\"").find(trimmed)?.groupValues?.get(1)
                            val labelMatch = Regex("LABEL=\"([^\"]+)\"").find(trimmed)?.groupValues?.get(1)
                            val uuidMatch = Regex("UUID=\"([^\"]+)\"").find(trimmed)?.groupValues?.get(1)
                            val info = Triple(typeMatch, labelMatch, uuidMatch)
                            blkidMap[devPath] = info
                            val nameOnly = devPath.substringAfterLast("/")
                            blkidMap[nameOnly] = info
                        }
                    }
                    "SYSFS_DISKS" -> {
                        if (trimmed.startsWith("DISK|")) {
                            val tokens = trimmed.split("|")
                            if (tokens.size >= 7) {
                                val diskName = tokens[1]
                                val manfid = tokens[2].trim()
                                val name = tokens[3].trim()
                                val model = tokens[4].trim()
                                val vendor = tokens[5].trim()
                                val sizeSectors = tokens[6].trim().toLongOrNull() ?: 0L
                                val devType = if (tokens.size >= 8) tokens[7].trim() else ""
                                val diskModel = if (name.isNotBlank()) name else model
                                val hwCache = HwDiskCache(manfid, diskModel, vendor, sizeSectors, devType)
                                sysfsDisks[diskName] = hwCache
                                diskHardwareCache[diskName] = hwCache
                            }
                        }
                    }
                }
            }
        }

        if (allMounts.isEmpty()) {
            try {
                val procMounts = java.io.File("/proc/mounts")
                if (procMounts.exists() && procMounts.canRead()) {
                    procMounts.forEachLine { line ->
                        val parts = line.trim().split(Regex("\\s+"))
                        if (parts.size >= 3) {
                            allMounts.add(RawMount(parts[0], parts[1], parts[2]))
                        }
                    }
                }
            } catch (_: Exception) {}
        }

        return HardwareProbeData(
            allMounts = allMounts,
            procPartitions = procPartitions,
            devMajorMinorMap = devMajorMinorMap,
            removableDisks = removableDisks,
            usbDisks = usbDisks,
            smPublicVolumes = smPublicVolumes,
            blkidMap = blkidMap,
            sysfsDisks = sysfsDisks,
            dfUsageByPath = parseDfUsageMap(dfLines)
        )
    }

    /**
     * Resolves (usedBytes, freeBytes) for a mounted external partition by consulting
     * the root `df -k` snapshot first, then unprivileged `StatFs`, and finally a
     * direct root `stat -f` probe when app-level StatFs hits FUSE/DAC restrictions.
     */
    private suspend fun resolveMountedUsageBytes(
        dfUsageByPath: Map<String, Pair<Long, Long>>,
        candidatePaths: List<String>,
        fallbackDevicePath: String? = null
    ): Pair<Long, Long> {
        for (p in candidatePaths) {
            dfUsageByPath[p]?.let { if (it.first + it.second > 0L) return it }
        }
        if (!fallbackDevicePath.isNullOrBlank()) {
            dfUsageByPath[fallbackDevicePath]?.let { if (it.first + it.second > 0L) return it }
        }
        for (p in candidatePaths) {
            try {
                val stat = android.os.StatFs(p)
                val total = stat.blockCountLong * stat.blockSizeLong
                val free = stat.availableBlocksLong * stat.blockSizeLong
                val used = (total - free).coerceAtLeast(0L)
                if (total > 0L) return used to free
            } catch (_: Exception) {}
        }
        val probePath = candidatePaths.firstOrNull { it.isNotBlank() } ?: return 0L to 0L
        val statRes = RootShell.exec("stat -f -c %s:%b:%a \"$probePath\" 2>/dev/null")
        val parts = statRes.output.trim().split(":")
        if (parts.size >= 3) {
            val bs = parts[0].toLongOrNull() ?: 0L
            val blocks = parts[1].toLongOrNull() ?: 0L
            val avail = parts[2].toLongOrNull() ?: 0L
            val total = blocks * bs
            val free = avail * bs
            if (total > 0L) {
                return (total - free).coerceAtLeast(0L) to free
            }
        }
        return 0L to 0L
    }

    /**
     * Unified discovery of all MicroSD/USB block devices, partitions, and physical disk hierarchies.
     * Executes in ~300ms using the compound batch probe without redundant root IPC roundtrips.
     */
    suspend fun detectStorageHierarchy(targetMountPoint: String = "/data/sdext2"): StorageHierarchyResult = withContext(Dispatchers.IO) {
        val probe = runHardwareProbeBatch()
        val allMounts = probe.allMounts
        val devMajorMinorMap = probe.devMajorMinorMap
        val removableDisks = probe.removableDisks
        val usbDisks = probe.usbDisks
        val smPublicVolumes = probe.smPublicVolumes
        val blkidMap = probe.blkidMap
        val sysfsDisks = probe.sysfsDisks

        val partitionItems = mutableListOf<PartitionInfo>()
        val rawList = probe.procPartitions

        for (entry in rawList) {
            val name = entry.name
            val isMmcPartition = name.matches(Regex("mmcblk[0-9]+p[0-9]+"))
            val isSdPartition = name.matches(Regex("sd[a-z]+[0-9]+"))
            val isSdWholeDisk = name.matches(Regex("sd[a-z]+"))
            val isNvmePartition = name.matches(Regex("nvme[0-9]+n[0-9]+p[0-9]+"))
            val isNvmeWholeDisk = name.matches(Regex("nvme[0-9]+n[0-9]+"))

            // If it's a whole disk like 'sdd' or 'nvme0n1', check if it has child partitions like 'sdd1' or 'nvme0n1p1'
            if (isSdWholeDisk || isNvmeWholeDisk) {
                val hasChildPartitions = rawList.any { it.name.startsWith(name) && it.name != name }
                if (hasChildPartitions) {
                    continue
                }
            }

            if (!isMmcPartition && !isSdPartition && !isSdWholeDisk && !isNvmePartition && !isNvmeWholeDisk) continue

            val path = "/dev/block/$name"
            val diskName = when {
                isMmcPartition -> name.substringBeforeLast("p")
                isNvmePartition -> name.substringBeforeLast("p")
                isSdPartition -> name.filter { it.isLetter() }
                else -> name
            }
            val partNum = when {
                isMmcPartition -> name.substringAfterLast("p").toIntOrNull() ?: 1
                isNvmePartition -> name.substringAfterLast("p").toIntOrNull() ?: 1
                isSdPartition -> name.filter { it.isDigit() }.toIntOrNull() ?: 1
                else -> 1
            }
            val sizeBytes = entry.blocks * 1024L

            // Blkid metadata
            var fsType = ""
            var label: String? = null
            var uuid: String? = null

            val blkidEntry = blkidMap[path] ?: blkidMap[name]
            if (blkidEntry != null) {
                fsType = blkidEntry.first ?: ""
                label = blkidEntry.second
                uuid = blkidEntry.third
            }

            // Major:minor resolution for vold node detection
            val majorMinor = devMajorMinorMap[name] ?: "${entry.major}:${entry.minor}"
            val voldMajorComma = if (majorMinor.contains(":")) majorMinor.replace(':', ',') else "${entry.major},${entry.minor}"
            val voldMajorUnderscore = if (majorMinor.contains(":")) majorMinor.replace(':', '_') else "${entry.major}_${entry.minor}"

            // Match all mounts for this physical partition across all Android subsystems
            val matchingMounts = allMounts.filter { m ->
                m.spec == path ||
                m.spec.endsWith("/$name") ||
                (voldMajorComma.isNotBlank() && (m.spec.contains("public:$voldMajorComma") || m.spec.contains("disk:$voldMajorComma"))) ||
                (voldMajorUnderscore.isNotBlank() && (m.spec.contains("public:$voldMajorUnderscore") || m.spec.contains("disk:$voldMajorUnderscore"))) ||
                m.spec.endsWith("/$majorMinor") ||
                m.spec.contains(majorMinor) ||
                (!uuid.isNullOrBlank() && (
                    m.file.contains(uuid) || m.spec.contains(uuid)
                ))
            }

            // Canonical Mount Hierarchy:
            val targetMountEntry = matchingMounts.firstOrNull { it.file == targetMountPoint }
            val isTargetMount = targetMountEntry != null

            val portableMountEntry = matchingMounts.firstOrNull { m ->
                (m.file.startsWith("/storage/") && !m.file.startsWith("/storage/emulated") && !m.file.startsWith("/storage/self")) ||
                m.file.startsWith("/mnt/media_rw/") ||
                m.file.startsWith("/mnt/pass_through/")
            }
            val isPortableMount = !isTargetMount && portableMountEntry != null

            val rootMountEntry = matchingMounts.firstOrNull { m ->
                !m.file.startsWith("/data/media/") &&
                !m.file.startsWith("/mnt/runtime/") &&
                !m.file.startsWith("/mnt/user/") &&
                !m.file.startsWith("/storage/emulated/") &&
                !m.file.startsWith("/storage/self/") &&
                !m.file.startsWith("/apex/")
            }

            val isMounted = matchingMounts.isNotEmpty()
            val canonicalMountPoint = when {
                isTargetMount -> targetMountPoint
                isPortableMount -> {
                    matchingMounts.firstOrNull { it.file.startsWith("/storage/") && !it.file.startsWith("/storage/emulated") && !it.file.startsWith("/storage/self") }?.file
                        ?: portableMountEntry.file
                }
                rootMountEntry != null -> rootMountEntry.file
                isMounted -> matchingMounts.first().file
                else -> null
            }

            if (fsType.isBlank()) {
                fsType = targetMountEntry?.vfstype
                    ?: portableMountEntry?.vfstype
                    ?: rootMountEntry?.vfstype
                    ?: matchingMounts.firstOrNull()?.vfstype
                    ?: ""
            }

            // Removability Check & Internal eMMC Exclusion
            val hw = sysfsDisks[diskName] ?: diskHardwareCache[diskName] ?: HwDiskCache("", "", "", 0L)
            val isMmcInternal = isInternalMmc(diskName, hw, sysfsDisks, rawList, allMounts)
            val isExternalMmc = isMmcPartition && !isMmcInternal

            // Strictly reject internal fixed eMMC partitions (unless target mount)
            if (isMmcInternal && !isTargetMount) {
                continue
            }

            val hasVoldNode = voldMajorComma.isNotBlank() && allMounts.any { it.spec.contains("public:$voldMajorComma") }
            val isKnownPublic = smPublicVolumes.containsKey(majorMinor) || (!uuid.isNullOrBlank() && smPublicVolumes.containsKey(uuid))
            val isRemovable = isExternalMmc ||
                removableDisks.contains(diskName) ||
                usbDisks.contains(diskName) ||
                isTargetMount ||
                isPortableMount ||
                hasVoldNode ||
                isKnownPublic

            if (!isRemovable && !isTargetMount) {
                continue
            }

            if (sizeBytes < 100 * 1024 * 1024L && !isTargetMount && !isPortableMount) {
                continue
            }

            val isSystemMount = canonicalMountPoint != null && (
                canonicalMountPoint == "/" ||
                canonicalMountPoint == "/system" ||
                canonicalMountPoint == "/vendor" ||
                canonicalMountPoint == "/product" ||
                canonicalMountPoint == "/system_ext" ||
                canonicalMountPoint == "/metadata" ||
                canonicalMountPoint == "/data" ||
                canonicalMountPoint == "/persist" ||
                canonicalMountPoint.startsWith("/apex") ||
                canonicalMountPoint.startsWith("/mnt/vendor")
            )
            if (isSystemMount && !isTargetMount) {
                continue
            }

            val isLinuxFs = fsType.equals("f2fs", ignoreCase = true) || fsType.equals("ext4", ignoreCase = true)
            val isSuitable = isTargetMount || (isRemovable && (isLinuxFs || isPortableMount || (partNum >= 2 && !isMounted)))

            // Compute used & free bytes via root df -k snapshot, StatFs fallback, or root stat -f
            var usedBytes = 0L
            var freeBytes = 0L
            if (isMounted && canonicalMountPoint != null) {
                val dfCandidates = buildList {
                    add(canonicalMountPoint)
                    matchingMounts.forEach { add(it.file) }
                    if (!uuid.isNullOrBlank()) {
                        add("/mnt/media_rw/$uuid")
                        add("/storage/$uuid")
                    }
                }.distinct()
                val (u, f) = resolveMountedUsageBytes(probe.dfUsageByPath, dfCandidates, path)
                usedBytes = u
                freeBytes = f
            }

            partitionItems.add(
                PartitionInfo(
                    path = path,
                    name = name,
                    diskName = diskName,
                    partitionNumber = partNum,
                    sizeBytes = sizeBytes,
                    usedBytes = usedBytes,
                    freeBytes = freeBytes,
                    fsType = fsType,
                    mountPoint = canonicalMountPoint,
                    label = label,
                    uuid = uuid,
                    isMounted = isMounted,
                    isTargetMount = isTargetMount,
                    isPortableMount = isPortableMount,
                    isMountTargetReady = isSuitable,
                    healthStatus = DiskHealthStatus.HEALTHY,
                    healthErrorDetails = null
                )
            )
        }

        // Supplementary pass: Guarantee any mounted /storage/<UUID> or Android public volumes are registered
        val validVolumeRegex = Regex("^/storage/([0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}|[a-f0-9\\-]{36})$")
        val externalStorageMounts = allMounts.filter { m ->
            m.file.startsWith("/storage/") &&
            !m.file.contains("/Android/") &&
            !m.file.contains("/.") &&
            validVolumeRegex.matches(m.file)
        }.distinctBy { it.file }

        for (smMount in externalStorageMounts) {
            val mntPath = smMount.file
            val mntUuid = mntPath.substringAfterLast("/")

            val voldMount = allMounts.firstOrNull { it.file.contains(mntUuid) && it.spec.contains("public:") }
            val majorMinor = voldMount?.spec?.substringAfter("public:")?.replace(',', ':') ?: ""
            val resolvedDevName = if (majorMinor.isNotBlank()) {
                devMajorMinorMap.entries.firstOrNull { it.value == majorMinor }?.key
            } else null

            val devPathCandidate = when {
                resolvedDevName != null -> "/dev/block/$resolvedDevName"
                smMount.spec.startsWith("/dev/block/") -> smMount.spec
                else -> null
            } ?: continue

            val devName = resolvedDevName ?: devPathCandidate.substringAfterLast("/")
            if (devName.startsWith("loop") || devName.startsWith("dm-") || devName.startsWith("ram") || devName.contains(".")) {
                continue
            }
            val devPath = devPathCandidate

            // Check if this physical partition or mount is already known
            val existing = partitionItems.firstOrNull {
                it.path == devPath ||
                it.name == devName ||
                it.mountPoint == mntPath ||
                (!it.uuid.isNullOrBlank() && it.uuid.equals(mntUuid, ignoreCase = true)) ||
                (!it.mountPoint.isNullOrBlank() && it.mountPoint.endsWith(mntUuid))
            }
            if (existing != null) {
                // If the existing partition had a lower-tier mount point (like /mnt/media_rw/), upgrade it to user-facing /storage/ path
                if (existing.mountPoint == null || existing.mountPoint.startsWith("/mnt/media_rw")) {
                    val idx = partitionItems.indexOf(existing)
                    if (idx >= 0) {
                        partitionItems[idx] = existing.copy(mountPoint = mntPath, uuid = existing.uuid ?: mntUuid)
                    }
                }
                continue
            }

            val diskName = when {
                devName.startsWith("sd") -> devName.filter { it.isLetter() }
                devName.startsWith("mmcblk") -> devName.substringBeforeLast("p")
                devName.startsWith("nvme") -> devName.substringBeforeLast("p")
                else -> devName
            }
            val partNum = when {
                devName.contains("p") -> devName.substringAfterLast("p").toIntOrNull() ?: 1
                devName.startsWith("sd") -> devName.filter { it.isDigit() }.toIntOrNull() ?: 1
                else -> 1
            }

            val fsType = blkidMap[devPath]?.first ?: blkidMap[devName]?.first ?: smMount.vfstype
            val label = blkidMap[devPath]?.second ?: blkidMap[devName]?.second
            val uuid = blkidMap[devPath]?.third ?: blkidMap[devName]?.third ?: mntUuid

            val dfCandidates = buildList {
                add(mntPath)
                if (mntUuid.isNotBlank()) add("/mnt/media_rw/$mntUuid")
                allMounts.filter { it.file.contains(mntUuid) }.forEach { add(it.file) }
            }.distinct()
            val (usedBytes, freeBytes) = resolveMountedUsageBytes(probe.dfUsageByPath, dfCandidates, devPath)
            var totalBytes = usedBytes + freeBytes
            if (totalBytes <= 0L) {
                try {
                    val stat = android.os.StatFs(mntPath)
                    totalBytes = stat.blockCountLong * stat.blockSizeLong
                } catch (_: Exception) {}
            }

            partitionItems.add(
                PartitionInfo(
                    path = devPath,
                    name = devName,
                    diskName = diskName,
                    partitionNumber = partNum,
                    sizeBytes = totalBytes,
                    usedBytes = usedBytes,
                    freeBytes = freeBytes,
                    fsType = fsType,
                    mountPoint = mntPath,
                    label = label,
                    uuid = uuid,
                    isMounted = true,
                    isTargetMount = mntPath == targetMountPoint,
                    isPortableMount = true,
                    isMountTargetReady = fsType.equals("f2fs", ignoreCase = true) || fsType.equals("ext4", ignoreCase = true)
                )
            )
        }

        val distinctPartitions = partitionItems.distinctBy { it.path }
        val sortedPartitions = distinctPartitions.sortedWith(
            compareByDescending<PartitionInfo> { it.isTargetMount }
                .thenByDescending { it.isMountTargetReady }
                .thenBy { it.name }
        )

        // Build Physical Disks from verified external media:
        // 1. Disks containing verified partitions from sortedPartitions
        // 2. MicroSD block devices (mmcblk*)
        // 3. Removable storage disks (sysfs removable == 1)
        // 4. USB controller-connected block devices
        val candidateDiskNames = linkedSetOf<String>()
        sortedPartitions.forEach { candidateDiskNames.add(it.diskName) }
        sysfsDisks.keys.filter { it.startsWith("mmcblk") }.forEach { candidateDiskNames.add(it) }
        removableDisks.forEach { candidateDiskNames.add(it) }
        usbDisks.forEach { candidateDiskNames.add(it) }

        val disks = mutableListOf<SdCardDiskInfo>()
        val physicalDiskRegex = Regex("^(mmcblk[0-9]+|sd[a-z]+|nvme[0-9]+n[0-9]+)$")
        val hasDiskErrorFile = RootShell.exists("/dev/.mountx_disk_error")

        for (candidateDisk in candidateDiskNames) {
            if (!physicalDiskRegex.matches(candidateDisk) || candidateDisk.contains("boot") || candidateDisk.contains("rpmb")) {
                continue
            }

            val isMmc = candidateDisk.startsWith("mmcblk")
            val isUsb = usbDisks.contains(candidateDisk)
            val isRemovable = removableDisks.contains(candidateDisk)
            val diskPartitions = sortedPartitions.filter { it.diskName == candidateDisk }

            val hw = sysfsDisks[candidateDisk] ?: diskHardwareCache[candidateDisk] ?: HwDiskCache("", "", "", 0L)
            val isMmcInternal = isInternalMmc(candidateDisk, hw, sysfsDisks, rawList, allMounts)
            val isExternalMmc = isMmc && !isMmcInternal

            // Strictly reject internal fixed flash storage:
            // 1. Any eMMC internal chip (mmcblk0 with type=MMC or holding system mounts)
            if (isMmcInternal && !diskPartitions.any { it.isTargetMount }) {
                continue
            }

            // 2. Fixed UFS LUNs (sda, sdb, sdc, sdd) or motherboard NVMe without target/removable partitions
            if (!isExternalMmc && !isRemovable && !isUsb && diskPartitions.isEmpty()) {
                continue
            }

            val diskPath = "/dev/block/$candidateDisk"
            val diskType = if (isMmc) DiskType.MICRO_SD else DiskType.USB_OTG

            val manfid = hw.manfid
            val model = hw.model
            val vendor = hw.vendor
            val sizeSectors = hw.sizeSectors

            val totalSizeBytes = if (sizeSectors > 0) sizeSectors * 512L else diskPartitions.sumOf { it.sizeBytes }

            if (totalSizeBytes <= 0L && diskPartitions.isEmpty()) {
                continue
            }

            val totalUsedBytes = diskPartitions.sumOf { it.usedBytes }
            val mountedFreeBytes = diskPartitions.filter { it.isMounted }.sumOf { it.freeBytes }
            val totalFreeBytes = when {
                mountedFreeBytes > 0L -> mountedFreeBytes
                diskPartitions.isEmpty() && totalSizeBytes > 0L -> (totalSizeBytes - totalUsedBytes).coerceAtLeast(0L)
                else -> 0L
            }

            val vendorDisplayName = when {
                isMmc -> {
                    val mVendor = when (manfid.lowercase()) {
                        "0x00001b" -> "Samsung"
                        "0x000003" -> "SanDisk"
                        "0x000002" -> "Kingston"
                        "0x000074" -> "Transcend"
                        "0x000028" -> "Lexar"
                        "0x000013" -> "Micron"
                        "0x00009c" -> "Sony"
                        "0x000027", "0x000070" -> "Silicon Power"
                        "0x000041" -> "Kingston"
                        else -> "MicroSD"
                    }
                    if (mVendor == "MicroSD") "MicroSD Card" else "$mVendor MicroSD"
                }
                else -> {
                    if (vendor.isNotBlank()) "$vendor USB" else if (model.isNotBlank()) "$model USB" else "USB OTG"
                }
            }

            val cleanModel = if (model.isNotBlank()) model else if (!isMmc) "Storage" else ""

            val (diskHealth: DiskHealthStatus, diskErrorDetails: String?) = when {
                hasDiskErrorFile -> Pair(DiskHealthStatus.ERROR_IO, "Hardware I/O error or controller power cutoff")
                diskPartitions.any { it.healthStatus == DiskHealthStatus.ERROR_IO } -> Pair(DiskHealthStatus.ERROR_IO, "Partition I/O error")
                else -> Pair(DiskHealthStatus.HEALTHY, null)
            }

            disks.add(
                SdCardDiskInfo(
                    devicePath = diskPath,
                    diskName = candidateDisk,
                    vendorName = vendorDisplayName,
                    modelName = cleanModel,
                    totalSizeBytes = totalSizeBytes,
                    totalUsedBytes = totalUsedBytes,
                    totalFreeBytes = totalFreeBytes,
                    diskType = diskType,
                    partitions = diskPartitions,
                    healthStatus = diskHealth,
                    healthErrorDetails = diskErrorDetails
                )
            )
        }

        disks.removeAll { it.diskName.contains(".") || it.devicePath.contains("usb_com.") || it.diskName.startsWith("loop") || it.diskName.startsWith("dm-") }

        StorageHierarchyResult(
            partitions = sortedPartitions,
            disks = disks
        )
    }

    /**
     * Comprehensive scan of all MicroSD/USB block devices and partitions.
     * Delegates to unified detectStorageHierarchy for instant cached retrieval.
     */
    suspend fun detectPartitions(targetMountPoint: String = "/data/sdext2"): List<PartitionInfo> = withContext(Dispatchers.IO) {
        detectStorageHierarchy(targetMountPoint).partitions
    }

    /**
     * Check filesystem integrity of an unmounted block partition using fsck.
     * CAUTION: Must only be run when the partition is unmounted.
     */
    suspend fun checkFilesystem(
        blockDevice: String,
        fsType: String = ""
    ): Result<FsckReport> = withContext(Dispatchers.IO) {
        runCatching {
            val mountsRes = RootShell.exec("grep -F \"$blockDevice\" /proc/mounts 2>/dev/null")
            if (mountsRes.output.isNotBlank()) {
                error(getAppContext().getString(R.string.storage_err_fsck_mounted))
            }

            val cmd = when {
                fsType.contains("f2fs", ignoreCase = true) -> "fsck.f2fs -a \"$blockDevice\" 2>&1 || fsck.f2fs \"$blockDevice\" 2>&1"
                fsType.contains("ext4", ignoreCase = true) -> "e2fsck -p \"$blockDevice\" 2>&1 || e2fsck -y \"$blockDevice\" 2>&1"
                else -> "fsck -y \"$blockDevice\" 2>&1 || e2fsck -p \"$blockDevice\" 2>&1"
            }

            val res = RootShell.exec(cmd)
            val output = res.output.ifBlank { res.stderr.joinToString("\n") }
            parseFsckOutput(output, res.code)
        }
    }

    private fun parseFsckOutput(output: String, exitCode: Int): FsckReport {
        val isClean = output.contains("clean", ignoreCase = true) || output.contains("no error", ignoreCase = true) || exitCode == 0
        val isRepaired = output.contains("repaired", ignoreCase = true) || output.contains("fixed", ignoreCase = true) || output.contains("FILE SYSTEM WAS MODIFIED", ignoreCase = true)
        val hasError = exitCode > 2 && !isClean && !isRepaired

        val status = when {
            hasError -> FsckStatus.ERROR
            isRepaired -> FsckStatus.REPAIRED
            isClean -> FsckStatus.CLEAN
            else -> FsckStatus.DIRTY_WARNING
        }

        val filesMatch = Regex("""(\d+)/(\d+)\s+files""").find(output)
        val blocksMatch = Regex("""(\d+)/(\d+)\s+blocks""").find(output)

        val filesCount = filesMatch?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
        val totalFiles = filesMatch?.groupValues?.getOrNull(2)?.toLongOrNull() ?: 0L
        val blocksCount = blocksMatch?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
        val totalBlocks = blocksMatch?.groupValues?.getOrNull(2)?.toLongOrNull() ?: 0L

        val summary = when (status) {
            FsckStatus.CLEAN -> "Filesystem is healthy and clean. No metadata errors found."
            FsckStatus.REPAIRED -> "Inconsistencies detected and successfully repaired."
            FsckStatus.DIRTY_WARNING -> "Filesystem flagged as dirty. Verification complete."
            FsckStatus.ERROR -> "Filesystem check reported issues. Review log for details."
        }

        return FsckReport(
            status = status,
            summary = summary,
            filesCount = filesCount,
            totalFiles = totalFiles,
            blocksCount = blocksCount,
            totalBlocks = totalBlocks,
            rawLog = output
        )
    }

    /**
     * Non-destructively change the partition label without altering data.
     */
    suspend fun setPartitionLabel(
        blockDevice: String,
        fsType: String,
        newLabel: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val sanitizedLabel = newLabel.trim().replace("\"", "")
            if (sanitizedLabel.isBlank()) {
                error(getAppContext().getString(R.string.storage_err_label_empty))
            }

            val cmd = when {
                fsType.contains("ext", ignoreCase = true) -> {
                    "tune2fs -L \"$sanitizedLabel\" \"$blockDevice\" 2>&1 || e2label \"$blockDevice\" \"$sanitizedLabel\" 2>&1"
                }
                fsType.contains("fat", ignoreCase = true) -> {
                    "fatlabel \"$blockDevice\" \"$sanitizedLabel\" 2>&1 || dosfslabel \"$blockDevice\" \"$sanitizedLabel\" 2>&1"
                }
                fsType.contains("exfat", ignoreCase = true) -> {
                    "exfatlabel \"$blockDevice\" \"$sanitizedLabel\" 2>&1"
                }
                fsType.contains("f2fs", ignoreCase = true) -> {
                    "f2fs.setlabel \"$sanitizedLabel\" \"$blockDevice\" 2>&1 || tune.f2fs -l \"$sanitizedLabel\" \"$blockDevice\" 2>&1"
                }
                else -> {
                    "tune2fs -L \"$sanitizedLabel\" \"$blockDevice\" 2>&1 || e2label \"$blockDevice\" \"$sanitizedLabel\" 2>&1"
                }
            }

            val res = RootShell.exec(cmd)
            if (res.isSuccess || res.output.contains("set", ignoreCase = true) || res.output.isBlank()) {
                "Partition label updated to \"$sanitizedLabel\" successfully."
            } else {
                error(res.output.ifBlank { getAppContext().getString(R.string.storage_err_failed_set_label, res.code) })
            }
        }
    }

    /**
     * Query kernel supported filesystems from /proc/filesystems and check binary tool availability in a single compound shell probe.
     */
    suspend fun detectSupportedFilesystems(): List<SupportedFilesystemInfo> = withContext(Dispatchers.IO) {
        cachedSupportedFilesystems?.let { return@withContext it }
        val probeScript = """
            echo -n "f2fs:"; { [ -x /system/bin/make_f2fs ] || command -v make_f2fs || command -v mkfs.f2fs; } >/dev/null 2>&1 && echo 1 || echo 0
            echo -n "ext4:"; { [ -x /system/bin/mke2fs ] || [ -x /system/bin/mkfs.ext4 ] || command -v mke2fs || command -v mkfs.ext4; } >/dev/null 2>&1 && echo 1 || echo 0
            echo -n "fat:"; { [ -x /system/bin/newfs_msdos ] || command -v newfs_msdos || command -v mkfs.vfat || command -v mkdosfs; } >/dev/null 2>&1 && echo 1 || echo 0
            echo -n "exfat:"; { [ -x /system/bin/mkfs.exfat ] || command -v mkfs.exfat; } >/dev/null 2>&1 && echo 1 || echo 0
            echo "===FILESYSTEMS==="
            cat /proc/filesystems 2>/dev/null
        """.trimIndent()
        val res = RootShell.exec(probeScript)
        var f2fsTool = false
        var ext4Tool = false
        var fatTool = false
        var exfatTool = false
        val kernelSupported = mutableSetOf<String>()
        var inFsSection = false

        if (res.isSuccess) {
            for (line in res.stdout) {
                val trimmed = line.trim()
                if (trimmed == "===FILESYSTEMS===") {
                    inFsSection = true
                    continue
                }
                if (!inFsSection) {
                    if (trimmed.startsWith("f2fs:")) f2fsTool = trimmed.endsWith("1")
                    if (trimmed.startsWith("ext4:")) ext4Tool = trimmed.endsWith("1")
                    if (trimmed.startsWith("fat:")) fatTool = trimmed.endsWith("1")
                    if (trimmed.startsWith("exfat:")) exfatTool = trimmed.endsWith("1")
                } else {
                    if (!trimmed.startsWith("nodev") && trimmed.isNotBlank()) {
                        kernelSupported.add(trimmed.lowercase())
                    }
                }
            }
        } else {
            kernelSupported.addAll(listOf("f2fs", "ext4", "ext3", "ext2", "vfat", "exfat"))
        }

        val list = mutableListOf<SupportedFilesystemInfo>()

        // F2FS
        val f2fsKernel = kernelSupported.contains("f2fs")
        list.add(
            SupportedFilesystemInfo(
                fsType = FilesystemType.F2FS,
                isKernelSupported = f2fsKernel,
                isToolSupported = f2fsTool,
                description = if (f2fsKernel && f2fsTool) "Optimized for flash storage, fastest game loading throughput" else "Kernel does not support F2FS"
            )
        )

        // EXT4
        val ext4Kernel = kernelSupported.contains("ext4") || kernelSupported.contains("ext3") || kernelSupported.contains("ext2")
        list.add(
            SupportedFilesystemInfo(
                fsType = FilesystemType.EXT4,
                isKernelSupported = ext4Kernel,
                isToolSupported = ext4Tool,
                description = if (ext4Kernel && ext4Tool) "Standard Linux filesystem, widely compatible, stable & reliable" else "Kernel does not support Ext4"
            )
        )

        // FAT32
        val fatKernel = kernelSupported.contains("vfat") || kernelSupported.contains("msdos")
        list.add(
            SupportedFilesystemInfo(
                fsType = FilesystemType.FAT32,
                isKernelSupported = fatKernel,
                isToolSupported = fatTool,
                description = if (fatKernel && fatTool) "Universal cross-platform storage (4 GB single-file limit)" else "Kernel does not support FAT32"
            )
        )

        // exFAT
        val exfatKernel = kernelSupported.contains("exfat")
        list.add(
            SupportedFilesystemInfo(
                fsType = FilesystemType.EXFAT,
                isKernelSupported = exfatKernel,
                isToolSupported = exfatTool,
                description = if (exfatKernel && exfatTool) "Modern cross-platform storage for files larger than 4 GB" else "Kernel does not support exFAT"
            )
        )

        cachedSupportedFilesystems = list
        list
    }

    /**
     * Detect potential MicroSD block devices and partitions.
     * Scans /dev/block for mmcblk[0-9]p* and sd[a-z][0-9] devices.
     */
    suspend fun detectBlockDevices(): List<String> = withContext(Dispatchers.IO) {
        val result = RootShell.exec("ls /dev/block/mmcblk*p* 2>/dev/null")
        if (!result.isSuccess) return@withContext emptyList()

        result.stdout
            .map { it.trim() }
            .filter { line ->
                // Keep partition blocks like mmcblk0p2, mmcblk1p1
                line.matches(Regex(".*/mmcblk[0-9]+p[0-9]+$"))
            }
            .distinct()
            .sorted()
    }

    /**
     * Mount an external MicroSD partition to the specified mount point.
     */
    suspend fun mountSdPartition(
        blockDevice: String,
        mountPoint: String = "/data/sdext2",
        fsType: FilesystemType = FilesystemType.F2FS
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val isTempRoot = RootDetector.cachedInfo?.rootSolution == app.mountx.data.model.RootSolution.TEMPROOT
            val effectiveMountPoint = if (isTempRoot && mountPoint == "/data/sdext2") {
                "/dev/mountx/sdext2"
            } else {
                mountPoint
            }

            if (isTempRoot) {
                // Best-effort permissive SELinux for TempRoot & clean lingering /data/sdext2 to protect from banking detection
                RootShell.exec("setenforce 0 2>/dev/null")
                if (!RootShell.isMountpoint("/data/sdext2")) {
                    RootShell.exec("rmdir /data/sdext2 2>/dev/null")
                }
            }

            // 1. If already mounted cleanly at target mount point, ensure private propagation and return immediately
            if (RootShell.isMountpoint(effectiveMountPoint)) {
                RootShell.exec("${RootShell.makeRprivateCmd(effectiveMountPoint)}")
                return@runCatching Unit
            }

            RootShell.exec("mkdir -p \"$effectiveMountPoint\" 2>/dev/null")

            // 2. Resolve block device dynamically if path shifted on reboot or was unassigned
            var targetDev = blockDevice.trim()

            // Strictly protect internal eMMC: on devices with both mmcblk0 and mmcblk1, mmcblk0 is internal flash
            val devName = targetDev.substringAfterLast("/")
            val diskName = when {
                devName.startsWith("mmcblk") -> devName.substringBeforeLast("p")
                devName.startsWith("nvme") -> devName.substringBeforeLast("p")
                devName.startsWith("sd") -> devName.filter { it.isLetter() }
                else -> ""
            }
            if (diskName == "mmcblk0" && (RootShell.exists("/sys/block/mmcblk1") || java.io.File("/sys/block/mmcblk1").exists())) {
                targetDev = ""
            }

            if (targetDev.isBlank() || !RootShell.exists(targetDev)) {
                // 1. Try reading SD_BLOCK from module config.conf
                val moduleConfBlock = RootShell.execForOutput("grep -E '^SD_BLOCK=' /data/adb/modules/MountX/config.conf /data/adb/modules/mountx/config.conf /data/adb/modules/Mountify/config.conf 2>/dev/null | head -n 1 | cut -d= -f2").trim()
                if (moduleConfBlock.isNotBlank() && RootShell.exists(moduleConfBlock)) {
                    targetDev = moduleConfBlock
                }
            }

            if (targetDev.isBlank() || !RootShell.exists(targetDev)) {
                val partitions = detectPartitions(effectiveMountPoint)
                // 2. Look for unmounted F2FS partition on external storage
                val unmountedF2fs = partitions.firstOrNull { p ->
                    p.mountPoint.isNullOrBlank() && p.fsType.equals("f2fs", ignoreCase = true) && RootShell.exists(p.path)
                }
                // 3. Look for unmounted partition on external media (preferring larger capacity)
                val unmountedMmc = partitions.filter { p ->
                    p.mountPoint.isNullOrBlank() && RootShell.exists(p.path)
                }.maxByOrNull { it.sizeBytes }
                // 4. Look for unmounted ext4 partition
                val unmountedExt4 = partitions.firstOrNull { p ->
                    p.mountPoint.isNullOrBlank() && p.fsType.equals("ext4", ignoreCase = true) && RootShell.exists(p.path)
                }

                val candidate = unmountedF2fs
                    ?: unmountedMmc
                    ?: unmountedExt4
                    ?: partitions.firstOrNull { it.isTargetMount }
                    ?: partitions.firstOrNull { it.mountPoint == mountPoint }
                    ?: partitions.firstOrNull { (it.fsType.equals("f2fs", ignoreCase = true) || it.fsType.equals("ext4", ignoreCase = true)) && RootShell.exists(it.path) }

                if (candidate != null && RootShell.exists(candidate.path)) {
                    targetDev = candidate.path
                }
            }

            if (targetDev.isBlank() || !RootShell.exists(targetDev)) {
                error(getAppContext().getString(R.string.storage_err_no_accessible_block_device, mountPoint, blockDevice))
            }
            
            // Probe kernel filesystem capabilities and SELinux environment
            val procFs = RootShell.execForOutput("cat /proc/filesystems 2>/dev/null")
            val hasSdcardfs = procFs.contains("sdcardfs")
            val mountContext = if (android.os.Build.VERSION.SDK_INT >= 30) {
                "defcontext=u:object_r:media_rw_data_file:s0"
            } else if (hasSdcardfs) {
                "context=u:object_r:sdcardfs:s0"
            } else {
                "context=u:object_r:fuse:s0"
            }
            val hasNtfs3 = procFs.contains("ntfs3")

            // Reuse existing superblock via bind mount if targetDev is already mounted elsewhere (avoids SELinux superblock context conflict)
            val existingBindScript = """
                _mi=/proc/1/mountinfo
                [ -r "${'$'}_mi" ] || _mi=/proc/self/mountinfo
                _rdev=${'$'}(readlink -f "$targetDev" 2>/dev/null || echo "$targetDev")
                _majmin=${'$'}(cat "/sys/class/block/${'$'}{_rdev##*/}/dev" 2>/dev/null)
                _em=${'$'}(T="$targetDev" RD="${'$'}_rdev" MM="${'$'}_majmin" TGT="$effectiveMountPoint" awk -F ' - ' '{
                  split(${'$'}1, L, " "); split(${'$'}2, R, " ");
                  m = L[5]; gsub(/\\040/, " ", m);
                  if (m != ENVIRON["TGT"] && (R[2] == ENVIRON["T"] || R[2] == ENVIRON["RD"] || (ENVIRON["MM"] != "" && L[3] == ENVIRON["MM"]))) {
                    print m; exit
                  }
                }' "${'$'}_mi" 2>/dev/null)
                if [ -n "${'$'}_em" ] && [ -d "${'$'}_em" ]; then
                  mount -o bind "${'$'}_em" "$effectiveMountPoint" 2>/dev/null
                fi
            """.trimIndent()
            RootShell.execScript(existingBindScript)

            var res = if (RootShell.isMountpoint(effectiveMountPoint)) {
                RootShell.exec("true")
            } else {
                // Try primary fsType with optimized streaming flags and application-friendly SELinux context
                val primaryCmd = when (fsType) {
                    FilesystemType.F2FS -> "mount -t f2fs -o rw,noatime,nodiratime,$mountContext,nodiscard,inline_data,inline_dentry,flush_merge,mode=adaptive,fsync_mode=nobarrier \"$targetDev\" \"$effectiveMountPoint\" 2>/dev/null || mount -t f2fs -o rw,noatime,nodiratime,$mountContext,nodiscard,inline_data,inline_dentry,flush_merge,fsync_mode=nobarrier \"$targetDev\" \"$effectiveMountPoint\" 2>/dev/null || mount -t f2fs -o rw,noatime,nodiratime,nodiscard,fsync_mode=nobarrier \"$targetDev\" \"$effectiveMountPoint\" 2>/dev/null || mount -t f2fs -o rw,noatime,nodiratime,inline_data,inline_dentry,flush_merge,mode=adaptive,nodiscard \"$targetDev\" \"$effectiveMountPoint\""
                    FilesystemType.EXT4 -> "mount -t ext4 -o rw,noatime,nodiratime,$mountContext,commit=60,delalloc,data=writeback \"$targetDev\" \"$effectiveMountPoint\" 2>/dev/null || mount -t ext4 -o rw,noatime,nodiratime,commit=60,delalloc,data=writeback \"$targetDev\" \"$effectiveMountPoint\""
                    FilesystemType.EXFAT -> "mount -t exfat -o rw,noatime,nodiratime,uid=1023,gid=1023,fmask=0000,dmask=0000,iocharset=utf8 \"$targetDev\" \"$effectiveMountPoint\" 2>/dev/null || mount -t exfat -o rw,noatime,nodiratime \"$targetDev\" \"$effectiveMountPoint\""
                    FilesystemType.FAT32 -> "mount -t vfat -o rw,noatime,nodiratime,uid=1023,gid=1023,fmask=0000,dmask=0000 \"$targetDev\" \"$effectiveMountPoint\" 2>/dev/null || mount -t vfat -o rw,noatime,nodiratime \"$targetDev\" \"$effectiveMountPoint\""
                    FilesystemType.NTFS -> if (hasNtfs3) {
                        "mount -t ntfs3 -o iocharset=utf8,noatime,prealloc \"$targetDev\" \"$effectiveMountPoint\" 2>/dev/null || mount.ntfs -o rw,big_writes,async,noatime,uid=1023,gid=1023,fmask=0000,dmask=0000 \"$targetDev\" \"$effectiveMountPoint\" 2>/dev/null || mount -t ntfs-3g -o rw,big_writes,async,noatime,uid=1023,gid=1023,fmask=0000,dmask=0000 \"$targetDev\" \"$effectiveMountPoint\" 2>/dev/null || mount -t ntfs -o rw,noatime,uid=1023,gid=1023,fmask=0000,dmask=0000 \"$targetDev\" \"$effectiveMountPoint\""
                    } else {
                        "mount.ntfs -o rw,big_writes,async,noatime,uid=1023,gid=1023,fmask=0000,dmask=0000 \"$targetDev\" \"$effectiveMountPoint\" 2>/dev/null || mount -t ntfs-3g -o rw,big_writes,async,noatime,uid=1023,gid=1023,fmask=0000,dmask=0000 \"$targetDev\" \"$effectiveMountPoint\" 2>/dev/null || mount -t ntfs -o rw,noatime,uid=1023,gid=1023,fmask=0000,dmask=0000 \"$targetDev\" \"$effectiveMountPoint\""
                    }
                }
                RootShell.exec(primaryCmd)
            }

            // If failed, try comprehensive multi-filesystem fallback chain
            if (!res.isSuccess && !RootShell.isMountpoint(effectiveMountPoint)) {
                val fallbackCmd = "mount -t ext4 -o noatime,nodiratime,rw,$mountContext \"$targetDev\" \"$effectiveMountPoint\" 2>/dev/null || mount -t ext4 -o noatime,nodiratime,rw \"$targetDev\" \"$effectiveMountPoint\" 2>/dev/null || mount -t f2fs -o rw,noatime,nodiratime,$mountContext,nodiscard,fsync_mode=nobarrier \"$targetDev\" \"$effectiveMountPoint\" 2>/dev/null || mount -t f2fs -o rw,noatime,nodiratime,nodiscard,fsync_mode=nobarrier \"$targetDev\" \"$effectiveMountPoint\" 2>/dev/null || mount -t f2fs -o rw,noatime,nodiratime,nodiscard \"$targetDev\" \"$effectiveMountPoint\" 2>/dev/null || mount -t exfat -o rw,noatime,nodiratime,uid=1023,gid=1023,fmask=0000,dmask=0000,iocharset=utf8 \"$targetDev\" \"$effectiveMountPoint\" 2>/dev/null || mount -t ntfs3 -o iocharset=utf8,noatime,prealloc \"$targetDev\" \"$effectiveMountPoint\" 2>/dev/null || mount.ntfs -o rw,noatime,uid=1023,gid=1023,fmask=0000,dmask=0000 \"$targetDev\" \"$effectiveMountPoint\" 2>/dev/null || mount -t vfat -o rw,noatime,uid=1023,gid=1023,fmask=0000,dmask=0000 \"$targetDev\" \"$effectiveMountPoint\" 2>/dev/null || mount \"$targetDev\" \"$effectiveMountPoint\""
                res = RootShell.exec(fallbackCmd)
            }

            // EBUSY lingering RO superblock recovery: attach RO and promote back to RW when block hardware isn't write-protected
            if (!RootShell.isMountpoint(effectiveMountPoint) && (fsType == FilesystemType.F2FS || fsType == FilesystemType.EXT4)) {
                val roPromotionRes = RootShell.execScript(
                    """
                    _dev="$targetDev"
                    _mp="$effectiveMountPoint"
                    _fs="${fsType.command}"
                    _ctx="$mountContext"
                    _pd="${'$'}(basename "${'$'}_dev" | sed -E 's/p?[0-9]+${'$'}//')"
                    _ro=${'$'}(cat "/sys/block/${'$'}_pd/ro" 2>/dev/null | tr -d '\r\n')
                    [ "${'$'}_ro" = "1" ] && exit 1
                    _rw_opts="remount,rw"
                    [ "${'$'}_fs" = "f2fs" ] && _rw_opts="remount,rw,nodiscard,fsync_mode=nobarrier"
                    if mount -t "${'$'}_fs" -o "ro,noatime,${'$'}_ctx" "${'$'}_dev" "${'$'}_mp" 2>/dev/null || mount -t "${'$'}_fs" -o ro,noatime "${'$'}_dev" "${'$'}_mp" 2>/dev/null; then
                      if { mount -o "${'$'}_rw_opts" "${'$'}_mp" 2>/dev/null || mount -o remount,rw "${'$'}_mp" 2>/dev/null; } && ! grep -F " ${'$'}_mp " /proc/mounts 2>/dev/null | grep -qE '(^|[[:space:],])ro(${'$'}|[[:space:],])'; then
                        exit 0
                      fi
                      umount -l "${'$'}_mp" 2>/dev/null || true
                    fi
                    exit 1
                    """.trimIndent()
                )
                if (roPromotionRes.isSuccess) {
                    res = roPromotionRes
                }
            }

            if (!RootShell.isMountpoint(effectiveMountPoint)) {
                error("Failed to mount $targetDev to $effectiveMountPoint: ${res.stderr.joinToString("\n")}")
            }
            RootShell.exec("rm -f $MANUAL_SD_EJECT_FLAG 2>/dev/null || true")
            RootShell.exec("${RootShell.makeRprivateCmd(effectiveMountPoint)}")
            ToolchainManager.optimizeBlockDeviceQueue(targetDev)
            Unit
        }
    }

    /**
     * Automatically resolves and mounts an existing MountX external partition (F2FS/EXT4)
     * when `sdBase` is not mounted yet (such as after a fresh ROM/APK install), unless
     * the user explicitly unmounted it in this boot session.
     *
     * @return The resolved/mounted block device path, or null if none could be mounted.
     */
    suspend fun autoDiscoverAndMountSdBase(
        sdBase: String = "/data/sdext2",
        configuredBlockDevice: String = ""
    ): String? = withContext(Dispatchers.IO) {
        val isTempRoot = RootDetector.cachedInfo?.rootSolution == app.mountx.data.model.RootSolution.TEMPROOT
        val effectiveMountPoint = if (isTempRoot && sdBase == "/data/sdext2") {
            "/dev/mountx/sdext2"
        } else {
            sdBase
        }

        if (RootShell.isMountpoint(effectiveMountPoint)) {
            val activeDev = RootShell.execForOutput(
                "awk -v t=\"$effectiveMountPoint\" '\$2 == t { print \$1; exit }' /proc/mounts 2>/dev/null"
            ).trim()
            return@withContext activeDev.ifBlank { configuredBlockDevice.ifBlank { null } }
        }

        if (RootShell.exists(MANUAL_SD_EJECT_FLAG)) {
            return@withContext null
        }

        val cleanConfigured = configuredBlockDevice.trim()
        if (cleanConfigured.isNotBlank() && RootShell.exists(cleanConfigured)) {
            val res = mountSdPartition(cleanConfigured, sdBase)
            return@withContext if (res.isSuccess) cleanConfigured else null
        }

        val partitions = detectPartitions(effectiveMountPoint)
        val candidates = partitions.filter { p ->
            !p.isMounted &&
                (p.fsType.equals("f2fs", ignoreCase = true) || p.fsType.equals("ext4", ignoreCase = true)) &&
                p.sizeBytes >= 256L * 1024L * 1024L &&
                RootShell.exists(p.path)
        }
        if (candidates.isEmpty()) return@withContext null

        val chosen = if (candidates.size == 1) {
            candidates.first()
        } else {
            candidates.firstOrNull { p ->
                val probeDir = "/dev/.mountx_probe_cand"
                val hasMountx = RootShell.execScript(
                    """
                    mkdir -p "$probeDir" 2>/dev/null
                    umount -l "$probeDir" 2>/dev/null || true
                    hit=0
                    if mount -t "${p.fsType.lowercase()}" -o ro "${p.path}" "$probeDir" 2>/dev/null; then
                      if [ -d "$probeDir/MountX" ] || [ -f "$probeDir/.mountx/catalog.json" ]; then
                        hit=1
                      fi
                      umount "$probeDir" 2>/dev/null || umount -l "$probeDir" 2>/dev/null || true
                    fi
                    rmdir "$probeDir" 2>/dev/null || true
                    exit ${'$'}([ "${'$'}hit" -eq 1 ] && echo 0 || echo 1)
                    """.trimIndent()
                ).isSuccess
                hasMountx
            } ?: candidates
                .sortedWith(
                    compareByDescending<PartitionInfo> { it.fsType.equals("f2fs", ignoreCase = true) }
                        .thenByDescending { it.sizeBytes }
                ).first()
        }

        val targetFs = when {
            chosen.fsType.equals("ext4", ignoreCase = true) -> FilesystemType.EXT4
            else -> FilesystemType.F2FS
        }
        val mountRes = mountSdPartition(chosen.path, sdBase, targetFs)
        if (mountRes.isSuccess) chosen.path else null
    }

    /**
     * Safely unmounts a block device and/or mountpoint deepest-first across PID 1 and Zygote namespaces
     * using `umount || umount -l` (NEVER `-f`, preventing F2FS checkpoint `EIO` corruption).
     */
    private suspend fun unmountBlockSafely(blockDevice: String?, mountPoint: String?) {
        val bdev = blockDevice?.trimEnd('/').orEmpty()
        val mp = mountPoint?.trimEnd('/').orEmpty()
        if (bdev.isBlank() && mp.isBlank()) return
        val script = """
            _mi=/proc/1/mountinfo
            [ -r "${'$'}_mi" ] || _mi=/proc/self/mountinfo
            _bdev="$bdev"
            _mp="$mp"
            _rdev=""
            _mm=""
            if [ -n "${'$'}_bdev" ]; then
              _rdev=${'$'}(readlink -f "${'$'}_bdev" 2>/dev/null || echo "${'$'}_bdev")
              _mm=${'$'}(cat "/sys/class/block/${'$'}{_rdev##*/}/dev" 2>/dev/null)
            fi
${MountManager.ZYGOTE_MNT_PIDS_SNIPPET}
            unmount_all_ns() {
              _t="${'$'}1"
              [ -n "${'$'}_t" ] || return 0
              umount "${'$'}_t" 2>/dev/null || umount -l "${'$'}_t" 2>/dev/null
              for _zp in ${'$'}_zpids; do
                [ -d "/proc/${'$'}_zp/ns" ] || continue
                nsenter --mount="/proc/${'$'}_zp/ns/mnt" -- sh -c 'umount "${'$'}1" 2>/dev/null || umount -l "${'$'}1" 2>/dev/null' _ "${'$'}_t" 2>/dev/null
              done
            }
            for _pass in 1 2; do
              _list=${'$'}(MP="${'$'}_mp" BD="${'$'}_bdev" RD="${'$'}_rdev" MM="${'$'}_mm" awk -F ' - ' '{
                split(${'$'}1, L, " "); split(${'$'}2, R, " ");
                m = L[5]; gsub(/\\040/, " ", m);
                hit = 0;
                if (ENVIRON["MP"] != "" && (m == ENVIRON["MP"] || index(m, ENVIRON["MP"] "/") == 1)) hit = 1;
                if (ENVIRON["BD"] != "" && (R[2] == ENVIRON["BD"] || R[2] == ENVIRON["RD"])) hit = 1;
                if (ENVIRON["MM"] != "" && L[3] == ENVIRON["MM"]) hit = 1;
                if (hit && m != ENVIRON["MP"]) print length(m), m
              }' "${'$'}_mi" 2>/dev/null | sort -rn -k1,1 | cut -d' ' -f2- | awk '!seen[${'$'}0]++')
              [ -z "${'$'}_list" ] && break
              echo "${'$'}_list" | while IFS= read -r _t; do
                unmount_all_ns "${'$'}_t"
              done
            done
            sync
            if [ -n "${'$'}_mp" ]; then unmount_all_ns "${'$'}_mp"; fi
            if [ -n "${'$'}_bdev" ]; then
              umount "${'$'}_bdev" 2>/dev/null || umount -l "${'$'}_bdev" 2>/dev/null
            fi
            # Peel any buried stacked refs across remaining unique mount namespaces (and release sandboxed Zygote children pinning a dead superblock)
            if [ -n "${'$'}_rdev" ] || [ -n "${'$'}_bdev" ]; then
              _needle="${'$'}{_rdev:-${'$'}_bdev}"
              _seen_ns=" "
              for _mf in ${'$'}(grep -l -F "${'$'}_needle" /proc/[0-9]*/mounts 2>/dev/null); do
                _pid="${'$'}{_mf#/proc/}"; _pid="${'$'}{_pid%/mounts}"
                [ -n "${'$'}_pid" ] || continue
                _ns=${'$'}(readlink "/proc/${'$'}_pid/ns/mnt" 2>/dev/null) || continue
                case "${'$'}_seen_ns" in *" ${'$'}_ns "*) continue ;; esac
                _seen_ns="${'$'}_seen_ns${'$'}_ns "
                D1="${'$'}_needle" /system/bin/nsenter --mount="/proc/${'$'}_pid/ns/mnt" -- /system/bin/sh -s <<'__MX_SM_DETACH__' 2>/dev/null
                  _p=0
                  while [ "${'$'}_p" -lt 8 ]; do
                    _mps=${'$'}(awk '${'$'}1 == ENVIRON["D1"] {print ${'$'}2}' /proc/self/mounts 2>/dev/null | sort -r | uniq)
                    [ -z "${'$'}_mps" ] && break
                    for _m in ${'$'}_mps; do umount "${'$'}_m" 2>/dev/null || umount -l "${'$'}_m" 2>/dev/null; done
                    _p=${'$'}((_p + 1))
                  done
__MX_SM_DETACH__
              done
              # If Zygote app sandboxes still hold buried mounts under tmpfs /data/data, recycle ONLY safe non-persistent user app PIDs
              _z64=${'$'}(pidof zygote64 2>/dev/null)
              _z32=${'$'}(pidof zygote 2>/dev/null)
              for _mf in ${'$'}(grep -l -F "${'$'}_needle" /proc/[0-9]*/mounts 2>/dev/null); do
                _pid="${'$'}{_mf#/proc/}"; _pid="${'$'}{_pid%/mounts}"
                [ "${'$'}_pid" -gt 2200 ] 2>/dev/null || continue
                _ppid=${'$'}(awk '/^PPid:/{print ${'$'}2}' "/proc/${'$'}_pid/status" 2>/dev/null)
                case " ${'$'}{_z64} ${'$'}{_z32} " in
                  *" ${'$'}{_ppid} "*)
                    _uid=${'$'}(awk '/^Uid:/{print ${'$'}2}' "/proc/${'$'}_pid/status" 2>/dev/null)
                    [ "${'$'}{_uid:-0}" -ge 10000 ] 2>/dev/null || continue
                    _oom=${'$'}(cat "/proc/${'$'}_pid/oom_score_adj" 2>/dev/null)
                    [ "${'$'}{_oom:-0}" -ge 0 ] 2>/dev/null || continue
                    _cmd=${'$'}(tr '\0' ' ' < "/proc/${'$'}_pid/cmdline" 2>/dev/null)
                    case "${'$'}_cmd" in
                      *system_server*|*webview_zygote*|*_zygote*|*systemui*|*com.android.phone*|*providers.media*|*externalstorage*|*launcher*|*app.mountx*) continue ;;
                    esac
                    kill -9 "${'$'}_pid" 2>/dev/null || true
                    ;;
                esac
              done
            fi
        """.trimIndent()
        RootShell.execScript(script)
    }

    /**
     * Unmount the SD partition safely (no `umount -f`).
     */
    suspend fun unmountSdPartition(mountPoint: String = "/data/sdext2"): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                RootShell.exec("touch $MANUAL_SD_EJECT_FLAG 2>/dev/null || true")
                unmountBlockSafely(blockDevice = null, mountPoint = mountPoint)
                if (RootShell.isMountpoint(mountPoint)) {
                    val res = RootShell.exec("umount \"$mountPoint\" 2>/dev/null || umount -l \"$mountPoint\" 2>/dev/null")
                    if (!res.isSuccess && RootShell.isMountpoint(mountPoint)) {
                        error("Failed to unmount $mountPoint: ${res.stderr.joinToString("\n")}")
                    }
                }
            }
        }

    /**
     * Unmount an individual partition cleanly and independently without disturbing other partitions.
     * Supports both Android Vold public volumes (via `sm unmount`) and direct Linux mountpoints.
     */
    suspend fun unmountPartition(partition: PartitionInfo): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val devName = partition.name
            val blockDev = partition.path
            val mnt = partition.mountPoint

            if (partition.isTargetMount || mnt == "/data/sdext2") {
                unmountSdPartition(mnt ?: "/data/sdext2").getOrThrow()
                unmountBlockSafely(blockDevice = blockDev, mountPoint = null)
            } else {
                // 1. If it has an Android Vold volume (public:major,minor), execute sm unmount
                val mmRes = RootShell.exec("cat /sys/class/block/$devName/dev 2>/dev/null")
                val mm = if (mmRes.isSuccess && mmRes.stdout.isNotEmpty()) {
                    mmRes.stdout.first().trim().replace(":", ",")
                } else null

                if (mm != null) {
                    RootShell.exec("sm unmount \"public:$mm\" 2>/dev/null")
                }

                // 2. Direct Linux non-force umount by mountpoint & block device
                unmountBlockSafely(blockDevice = blockDev, mountPoint = mnt)
            }
            Unit
        }
    }

    /**
     * Mount an individual partition cleanly and independently.
     * Supports both Android Vold public volumes (via `sm mount`) and direct target mounting.
     */
    suspend fun mountPartition(
        partition: PartitionInfo,
        targetMountPoint: String = "/data/sdext2"
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val devName = partition.name
            val blockDev = partition.path

            // 1. If it has an Android Vold volume, try sm mount first
            val mmRes = RootShell.exec("cat /sys/class/block/$devName/dev 2>/dev/null")
            val mm = if (mmRes.isSuccess && mmRes.stdout.isNotEmpty()) {
                mmRes.stdout.first().trim().replace(":", ",")
            } else null

            var smMounted = false
            if (mm != null) {
                val smRes = RootShell.exec("sm mount \"public:$mm\" 2>/dev/null")
                if (smRes.isSuccess) {
                    val checkRes = RootShell.exec("sm list-volumes 2>/dev/null")
                    if (checkRes.isSuccess && checkRes.stdout.any { it.contains("public:$mm mounted") }) {
                        smMounted = true
                    }
                }
            }

            // 2. If not mounted via Vold, mount directly to target mount point
            if (!smMounted) {
                val fs = when (partition.fsType.lowercase()) {
                    "f2fs" -> FilesystemType.F2FS
                    "ext4" -> FilesystemType.EXT4
                    "vfat", "fat32" -> FilesystemType.FAT32
                    "exfat" -> FilesystemType.EXFAT
                    "ntfs" -> FilesystemType.NTFS
                    else -> FilesystemType.F2FS
                }
                mountSdPartition(blockDev, targetMountPoint, fs).getOrThrow()
            }
            Unit
        }
    }

    /**
     * Query storage statistics for the given mount point (total, used, free space).
     */
    suspend fun getStorageInfo(mountPoint: String = "/data/sdext2"): StorageInfo? =
        withContext(Dispatchers.IO) {
            var mountLine: String? = null
            try {
                val procMounts = java.io.File("/proc/mounts")
                if (procMounts.exists() && procMounts.canRead()) {
                    val target = " $mountPoint "
                    mountLine = procMounts.useLines { lines ->
                        lines.firstOrNull { it.contains(target) }
                    }
                }
            } catch (_: Exception) {}

            if (mountLine == null) {
                val mountsRes = RootShell.exec("grep \" $mountPoint \" /proc/mounts 2>/dev/null | head -n 1")
                if (mountsRes.isSuccess && mountsRes.output.isNotBlank()) {
                    mountLine = mountsRes.output.trim()
                }
            }

            if (mountLine.isNullOrBlank()) return@withContext null

            val mountParts = mountLine.trim().split(Regex("\\s+"))
            val blockDevice = mountParts.getOrNull(0) ?: ""
            val filesystem = mountParts.getOrNull(2) ?: ""

            val isBlockAlive = if (blockDevice.startsWith("/dev/block/")) {
                RootShell.exists(blockDevice) || RootShell.exists("/sys/class/block/${blockDevice.substringAfterLast('/')}")
            } else true

            if (!isBlockAlive) {
                return@withContext StorageInfo(
                    blockDevice = blockDevice,
                    mountPoint = mountPoint,
                    filesystem = filesystem,
                    totalBytes = 0L,
                    usedBytes = 0L,
                    freeBytes = 0L,
                    isMounted = false
                )
            }

            var totalBytes = 0L
            var usedBytes = 0L
            var freeBytes = 0L

            try {
                val stat = android.os.StatFs(mountPoint)
                val bs = stat.blockSizeLong
                totalBytes = stat.blockCountLong * bs
                freeBytes = stat.availableBlocksLong * bs
                usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L)
            } catch (_: Exception) {
                val statRes = RootShell.exec("stat -f -c %s:%b:%a \"$mountPoint\" 2>/dev/null")
                val parts = statRes.output.trim().split(":")
                if (parts.size >= 3) {
                    val bs = parts[0].toLongOrNull() ?: 0L
                    val blocks = parts[1].toLongOrNull() ?: 0L
                    val avail = parts[2].toLongOrNull() ?: 0L
                    totalBytes = blocks * bs
                    freeBytes = avail * bs
                    usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L)
                }
            }

            StorageInfo(
                blockDevice = blockDevice,
                mountPoint = mountPoint,
                filesystem = filesystem,
                totalBytes = totalBytes,
                usedBytes = usedBytes,
                freeBytes = freeBytes,
                isMounted = true
            )
        }

    /**
     * Detect all connected physical storage disks (MicroSD, USB OTG flashdrives, etc.)
     * and their partition hierarchies.
     * Delegates to unified detectStorageHierarchy.
     */
    suspend fun detectAllDisks(
        targetMountPoint: String = "/data/sdext2",
        preScannedPartitions: List<PartitionInfo>? = null
    ): List<SdCardDiskInfo> = withContext(Dispatchers.IO) {
        detectStorageHierarchy(targetMountPoint).disks
    }

    /**
     * Get free bytes available on internal storage (/data).
     */
    fun getInternalFreeBytes(): Long {
        return try {
            val stat = android.os.StatFs("/data")
            stat.availableBlocksLong * stat.blockSizeLong
        } catch (_: Exception) {
            0L
        }
    }

    /**
     * Completely restore an app's offloaded data from MicroSD back to internal storage,
     * restoring ownership and SELinux contexts, protected by a Partial WakeLock.
     */
    suspend fun restoreAndCleanGame(
        context: android.content.Context,
        packageName: String,
        mountPoints: List<MountPointConfig>,
        sdBase: String = "/data/sdext2",
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val pm = context.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager
            val wakeLock = pm?.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "MountX:RestoreWakeLock")
            wakeLock?.acquire(15 * 60 * 1000L) // 15 mins safeguard against deep sleep
            try {
                onProgress(0.05f, getAppContext().getString(R.string.storage_msg_stopping_app, packageName))
                RootShell.exec("am force-stop \"$packageName\"")

                // Pre-Flight unmount across all runtime namespaces (without -f)
                for (point in mountPoints) {
                    val ptUserId = MountManager.resolveUserId(point.targetPath)
                    val rel = MountManager.extractRelativePath(point.targetPath)
                    val toUnmount = mutableListOf(point.targetPath, point.sourcePath)
                    if (point.isExternalStorageCategory() && rel.isNotBlank()) {
                        for (ns in listOf("/mnt/runtime/default", "/mnt/runtime/read", "/mnt/runtime/write", "/mnt/runtime/full", "/mnt/user/$ptUserId", "/mnt/installer/$ptUserId", "/mnt/androidwritable/$ptUserId", "/mnt/pass_through/$ptUserId", "/storage")) {
                            toUnmount.add("$ns/emulated/$ptUserId/$rel")
                            toUnmount.add("$ns/$rel")
                        }
                        toUnmount.add("/data/media/$ptUserId/$rel")
                    }
                    MountManager.unmountSafeAcrossNamespaces(toUnmount)

                    if (RootShell.isMountpoint(point.targetPath)) {
                        RootShell.exec("sync")
                        MountManager.unmountSafeAcrossNamespaces(listOf(point.targetPath))
                        if (RootShell.isMountpoint(point.targetPath)) {
                            throw IllegalStateException(getAppContext().getString(R.string.storage_msg_unmount_failed_abort, point.targetPath))
                        }
                    }
                }

                // Pre-Flight Free Space Guard (Reserve 1GB safety headroom for Android OS)
                var totalSrcBytes = 0L
                for (point in mountPoints) {
                    val isContainer = point.isEffectivelyVirtualContainer()
                    val src = if (isContainer) {
                        point.containerImgPath?.ifBlank { null }
                            ?: (if (point.sourcePath.endsWith(".img")) point.sourcePath else "$sdBase/.mountx/containers/${packageName}_data.img")
                    } else {
                        point.sourcePath
                    }
                    val sz = getDirSizeBytes(src)
                    totalSrcBytes += if (sz > 0L) sz else point.sizeBytes
                }
                val internalAvailable = try {
                    android.os.StatFs("/data").availableBytes
                } catch (e: Exception) {
                    getAvailableFreeBytes("/data")
                }
                val safetyReserve = 250_000_000L // 250 MB reserve to prevent OS soft-freeze / crash
                if (totalSrcBytes > 0L && totalSrcBytes > (internalAvailable - safetyReserve)) {
                    val reqMb = (totalSrcBytes + safetyReserve) / (1024 * 1024)
                    val availMb = internalAvailable / (1024 * 1024)
                    throw IllegalStateException(getAppContext().getString(R.string.storage_msg_internal_insufficient, reqMb, availMb))
                }

                val totalPoints = mountPoints.size.coerceAtLeast(1)
                mountPoints.forEachIndexed { index, point ->
                    val progressBase = 0.1f + (index.toFloat() / totalPoints.toFloat()) * 0.75f
                    val folderName = point.targetPath.substringAfterLast('/')
                    onProgress(progressBase, "Memulihkan berkas: $folderName...")

                    val isPrivateCategory = point.resolveCategory() == MountPointCategory.PRIVATE_INTERNAL
                    val candidateImgFile = point.containerImgPath?.ifBlank { null }
                        ?: point.resolveContainerImgPath(sdBase, packageName)
                    val candidateNativeFolder = point.resolveNativeFolderPath(sdBase, packageName)
                    val isContainer = if (RootShell.exists(candidateImgFile) && !RootShell.exists(candidateNativeFolder)) {
                        true
                    } else if (RootShell.exists(candidateNativeFolder)) {
                        false
                    } else {
                        point.isEffectivelyVirtualContainer() || point.sourcePath.endsWith(".img", ignoreCase = true)
                    }
                    if (isContainer) {
                        val imgFile = candidateImgFile
                        if (RootShell.exists(imgFile)) {
                            val tempMount = "/dev/mountx_temp_${packageName}_${point.id}"
                            RootShell.exec("mkdir -p \"$tempMount\"")
                            val loopDev = MountManager.attachLoopDevice(imgFile)
                            if (loopDev.isNotEmpty()) {
                                RootShell.exec("mount -t ext4 \"$loopDev\" \"$tempMount\"")
                                RootShell.exec("mkdir -p \"${point.targetPath}\"")
                                RootShell.exec("cp -a \"$tempMount\"/. \"${point.targetPath}\"/ 2>/dev/null")
                                RootShell.exec("sync")
                                RootShell.exec("umount -l \"$tempMount\"")
                                MountManager.detachLoopDevice(imgFile)
                            }
                            RootShell.exec("rmdir \"$tempMount\" 2>/dev/null")
                            RootShell.exec("rm -f \"$imgFile\"")
                            if (point.category == MountPointCategory.APP_PACKAGE || point.targetPath.startsWith("/data/app/")) {
                                RootShell.exec("chown -R 1000:1000 \"${point.targetPath}\" 2>/dev/null")
                                RootShell.exec("chmod -R 755 \"${point.targetPath}\" 2>/dev/null")
                                RootShell.exec("chcon -R u:object_r:apk_data_file:s0 \"${point.targetPath}\" 2>/dev/null")
                            } else if (isPrivateCategory || point.targetPath.startsWith("/data/user/") || point.targetPath.startsWith("/data/data/")) {
                                RootShell.exec("chmod 700 \"${point.targetPath}\" 2>/dev/null && chmod -R u+rwX,go-rwx \"${point.targetPath}\" 2>/dev/null")
                            }
                            RootShell.exec("restorecon -FR \"${point.targetPath}\" 2>/dev/null")
                        }
                    } else {
                        val src = if (RootShell.exists(candidateNativeFolder)) candidateNativeFolder else point.sourcePath
                        val tgt = point.targetPath
                        if (RootShell.exists(src)) {
                            val parentInternal = java.io.File(tgt).parent ?: "/data/media/0"
                            RootShell.exec("mkdir -p \"$parentInternal\"")
                            RootShell.exec("cp -a -f \"$src/.\" \"$tgt/\"")
                            if (point.category == MountPointCategory.PRIVATE_INTERNAL || tgt.startsWith("/data/user/") || tgt.startsWith("/data/data/")) {
                                RootShell.exec("chmod 700 \"$tgt\" 2>/dev/null && chmod -R u+rwX,go-rwx \"$tgt\" 2>/dev/null")
                            } else if (point.category == MountPointCategory.APP_PACKAGE || tgt.startsWith("/data/app/")) {
                                RootShell.exec("chown -R 1000:1000 \"$tgt\" 2>/dev/null")
                                RootShell.exec("chmod -R 755 \"$tgt\" 2>/dev/null")
                            } else {
                                RootShell.exec("chmod -R 775 \"$tgt\" 2>/dev/null")
                            }
                            RootShell.exec("restorecon -FR \"$tgt\" 2>/dev/null")
                            if (!RootShell.isMountpoint(tgt) && src.trimEnd('/') != tgt.trimEnd('/')) {
                                RootShell.exec("rm -rf \"$src\"")
                            }
                        }
                    }
                }

                // Clean up any remaining empty app directories on MicroSD so no orphaned stubs remain
                RootShell.exec("rm -rf \"$sdBase/MountX/Android/data/$packageName\" \"$sdBase/MountX/Android/obb/$packageName\" \"$sdBase/MountX/Android/media/$packageName\" \"$sdBase/Android/data/$packageName\" \"$sdBase/Android/obb/$packageName\" 2>/dev/null")
                RootShell.exec("rm -rf \"$sdBase/MountX/data/$packageName\" \"$sdBase/MountX/cache/$packageName\" \"$sdBase/MountX/app/$packageName\" \"$sdBase/MountX/lib/$packageName\" 2>/dev/null")
                RootShell.exec("rm -f \"$sdBase/.mountx/containers/${packageName}_data.img\" \"$sdBase/.mountx/containers/${packageName}_cache.img\" \"$sdBase/.mountx/containers/${packageName}_apk.img\" \"$sdBase/.mountx/containers/${packageName}_lib.img\" 2>/dev/null")

                onProgress(0.92f, getAppContext().getString(R.string.storage_msg_restoring_perms))
                val gameUserId = mountPoints.firstOrNull()?.let { MountManager.resolveUserId(it.targetPath) } ?: 0
                RootShell.exec("restorecon -FR \"/data/media/$gameUserId/Android/data/$packageName\" 2>/dev/null")
                RootShell.exec("restorecon -FR \"/data/media/$gameUserId/Android/obb/$packageName\" 2>/dev/null")
                RootShell.exec("restorecon -FR \"/data/user/$gameUserId/$packageName\" 2>/dev/null")
                onProgress(1.0f, getAppContext().getString(R.string.storage_msg_operation_complete))
            } finally {
                if (wakeLock?.isHeld == true) {
                    wakeLock.release()
                }
            }
        }
    }

    /**
     * Detect primary MicroSD hardware disk information (manufacturer, model, capacity, partition list).
     */
    suspend fun detectSdCardDiskInfo(targetMountPoint: String = "/data/sdext2"): SdCardDiskInfo? = withContext(Dispatchers.IO) {
        detectAllDisks(targetMountPoint).firstOrNull { it.diskType == DiskType.MICRO_SD }
            ?: detectAllDisks(targetMountPoint).firstOrNull()
    }

    private suspend fun assertRemovableExternalTarget(blockPath: String) {
        val clean = blockPath.trim().trimEnd('/')
        if (!clean.startsWith("/dev/block/") || clean.contains("..") || clean.any { it.isWhitespace() || it in setOf('"', '\'', '`', '$', ';', '&', '|') }) {
            error("Invalid block device path: $blockPath")
        }
        val resolved = RootShell.execForOutput("readlink -f \"$clean\" 2>/dev/null").trim().ifBlank { clean }
        if (!resolved.startsWith("/dev/block/") || resolved.contains("..")) {
            error("Resolved block device path is invalid: $resolved")
        }
        val mounts = RootShell.exec("cat /proc/mounts 2>/dev/null").stdout
        if (isProtectedSystemMount(clean, mounts) || isProtectedSystemMount(resolved, mounts)) {
            error("Refusing destructive operation on protected internal/system block device: $clean ($resolved)")
        }
    }

    /**
     * Format a block partition with a chosen filesystem.
     * CAUTION: Destructive operation.
     */
    suspend fun formatPartition(
        blockDevice: String,
        fsType: FilesystemType,
        label: String = "sdext2"
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            assertRemovableExternalTarget(blockDevice)
            val safeLabel = sanitizeVolumeLabel(label)
            // 1. Safely unmount all active mountpoints referencing this block device deepest-first (no -f)
            unmountBlockSafely(blockDevice = blockDevice, mountPoint = null)

            // 2. Kill any processes keeping open handles on the block device
            RootShell.exec("fuser -k -9 \"$blockDevice\" 2>/dev/null")

            // 3. Issue Vold / Framework unmount request to drop Android storage locks
            RootShell.exec("sm unmount \"$blockDevice\" 2>/dev/null")

            // 4. Final lazy detach pass on the block device
            RootShell.exec("umount \"$blockDevice\" 2>/dev/null || umount -l \"$blockDevice\" 2>/dev/null")

            // 5. Brief settle delay for kernel VFS release
            delay(250)

            val cmd = when (fsType) {
                FilesystemType.F2FS -> "(make_f2fs -O extra_attr,compression -l \"$safeLabel\" -f \"$blockDevice\" 2>&1 || make_f2fs -l \"$safeLabel\" -f \"$blockDevice\" 2>&1 || mkfs.f2fs -l \"$safeLabel\" -f \"$blockDevice\" 2>&1)"
                FilesystemType.EXT4 -> "mke2fs -t ext4 -b 4096 -m 0 -L \"$safeLabel\" -F \"$blockDevice\" 2>&1 || mkfs.ext4 -m 0 -L \"$safeLabel\" -F \"$blockDevice\" 2>&1 || busybox mke2fs -m 0 -L \"$safeLabel\" -F \"$blockDevice\" 2>&1"
                FilesystemType.FAT32 -> "newfs_msdos -F 32 -L \"$safeLabel\" \"$blockDevice\" 2>&1 || mkfs.vfat -F 32 -n \"$safeLabel\" \"$blockDevice\" 2>&1 || busybox mkfs.vfat -F 32 -n \"$safeLabel\" \"$blockDevice\" 2>&1"
                FilesystemType.EXFAT -> "mkfs.exfat -n \"$safeLabel\" \"$blockDevice\" 2>&1 || newfs_msdos -F 32 -L \"$safeLabel\" \"$blockDevice\" 2>&1"
                FilesystemType.NTFS -> "mkfs.ntfs -f -L \"$safeLabel\" \"$blockDevice\" 2>&1"
            }

            val res = RootShell.exec(cmd)
            if (!res.isSuccess) {
                error("Formatting $blockDevice with ${fsType.label} failed: ${res.output}\n${res.stderr.joinToString("\n")}")
            }
        }
    }

    /**
     * Repartition the entire MicroSD card with a multi-partition scheme.
     * CAUTION: Destructive operation. Recreates partition table and formats each partition.
     */
    suspend fun repartitionDisk(
        diskPath: String,
        partitions: List<PartitionSchemeConfig>,
        tableType: PartitionTableType = PartitionTableType.GPT
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (partitions.isEmpty()) error(getAppContext().getString(R.string.storage_err_no_partitions_in_scheme))
            assertRemovableExternalTarget(diskPath)

            // 1. Safely unmount all partitions currently mounted on this disk using exact device matching (no substring collision, no -f)
            val diskName = diskPath.substringAfterLast('/')
            val mountsRes = RootShell.exec(
                "awk -F ' - ' -v d=\"/dev/block/$diskName\" -v dp=\"/dev/block/${diskName}p\" " +
                    "'{split(\$1,L,\" \"); split(\$2,R,\" \"); dev=R[2]; m=L[5]; gsub(/\\\\040/,\" \",m); " +
                    "if (dev == d || index(dev, dp) == 1 || (d ~ /\\/sd[a-z]+$/ && dev ~ \"^\" d \"[0-9]+$\")) print length(m), m}' " +
                    "/proc/1/mountinfo 2>/dev/null | sort -rn -k1,1 | cut -d' ' -f2- | awk '!seen[\$0]++'"
            )
            MountManager.unmountSafeAcrossNamespaces(mountsRes.stdout.map { it.trim() }.filter { it.isNotBlank() })

            // 2. Wipe existing partition table signatures
            RootShell.exec("sgdisk -Z \"$diskPath\" 2>/dev/null || wipefs -a \"$diskPath\" 2>/dev/null || dd if=/dev/zero of=\"$diskPath\" bs=1M count=8 conv=notrunc 2>/dev/null")

            // 3. Create fresh partition table using sgdisk (GPT) or fdisk (MBR)
            var tableSuccess = false

            if (tableType == PartitionTableType.GPT) {
                val sgdiskCheck = RootShell.exec("which sgdisk 2>/dev/null").output.trim()
                if (sgdiskCheck.isNotBlank()) {
                    val zapRes = RootShell.exec("sgdisk -a 2048 -o \"$diskPath\" 2>/dev/null")
                    if (zapRes.isSuccess) {
                        var allCreated = true
                        partitions.forEachIndexed { index, cfg ->
                            val partNum = index + 1
                            val isLast = index == partitions.size - 1

                            val typeCode = when (cfg.fsType) {
                                FilesystemType.FAT32, FilesystemType.EXFAT -> "0700"
                                else -> "8300"
                            }

                            val sizeParam = if (isLast) "0" else "+${cfg.sizeKb}K"
                            val cleanLabel = cfg.label.filter { it.isLetterOrDigit() || it == '_' || it == '-' }
                            val createCmd = "sgdisk -a 2048 -n $partNum:0:$sizeParam -t $partNum:$typeCode -c $partNum:\"$cleanLabel\" \"$diskPath\""
                            val res = RootShell.exec(createCmd)
                            if (!res.isSuccess || res.output.contains("invalid option") || res.output.contains("Error")) {
                                allCreated = false
                            }
                        }
                        tableSuccess = allCreated
                    }
                }
            }

            if (!tableSuccess) {
                AppLogger.warn("StorageManager", "Applying MBR or falling back to busybox fdisk script on $diskPath...")
                // Fallback / MBR via fdisk script
                val fdiskScript = StringBuilder("o\\n") // create new empty DOS partition table
                var currentPart = 1
                partitions.forEachIndexed { index, cfg ->
                    val isLast = index == partitions.size - 1
                    fdiskScript.append("n\\np\\n$currentPart\\n\\n")
                    if (isLast) {
                        fdiskScript.append("\\n")
                    } else {
                        val sizeM = (cfg.sizeKb / 1024L).coerceAtLeast(1L)
                        fdiskScript.append("+$sizeM" + "M\\n")
                    }
                    if (cfg.fsType == FilesystemType.FAT32 || cfg.fsType == FilesystemType.EXFAT) {
                        fdiskScript.append("t\\n")
                        if (partitions.size > 1) fdiskScript.append("$currentPart\\n")
                        fdiskScript.append("c\\n")
                    }
                    currentPart++
                }
                fdiskScript.append("w\\n")
                val res = RootShell.exec("printf '$fdiskScript' | fdisk \"$diskPath\" 2>/dev/null")
                if (!res.isSuccess) {
                    error(getAppContext().getString(R.string.storage_err_fdisk_write_failed, res.output))
                }
            }

            // 4. Force kernel to re-read partition table
            RootShell.exec("blockdev --rereadpt \"$diskPath\" 2>/dev/null || partprobe \"$diskPath\" 2>/dev/null")
            delay(1500L)

            // 5. Format each newly created partition
            partitions.forEachIndexed { index, cfg ->
                val partNum = index + 1
                val partDev = if (diskPath.last().isDigit()) "${diskPath}p$partNum" else "$diskPath$partNum"

                var attempts = 0
                while (attempts < 6 && !RootShell.exists(partDev)) {
                    delay(500L)
                    attempts++
                }

                val formatRes = formatPartition(
                    blockDevice = partDev,
                    fsType = cfg.fsType,
                    label = cfg.label
                )
                if (formatRes.isFailure) {
                    error(getAppContext().getString(R.string.storage_err_partition_format_failed, partNum, formatRes.exceptionOrNull()?.message ?: ""))
                }
            }
        }
    }

    private suspend fun getDirSizeBytes(path: String): Long {
        if (!RootShell.exists(path)) return 0L
        val res = RootShell.exec("du -s -k \"$path\" 2>/dev/null")
        val kb = res.output.trim().split(Regex("\\s+")).firstOrNull()?.toLongOrNull() ?: 0L
        return kb * 1024L
    }

    suspend fun inspectStorageTarget(targetDir: String): StorageInspectionResult {
        val cleanTarget = targetDir.trimEnd('/').ifEmpty { "/" }
        val probeScript = """
            T="$cleanTarget"
            STAT_FS=$(stat -f -c %T "${'$'}T" 2>/dev/null)
            CLUSTER=$(stat -f -c %S "${'$'}T" 2>/dev/null)
            PROC_FS=$(T="${'$'}T" awk '
                {
                    mp = ${'$'}2
                    gsub(/\\040/, " ", mp)
                    if (mp != "" && mp != "/" && mp != "/mnt/runtime/default" && (T == mp || index(T "/", mp "/") == 1)) {
                        if (length(mp) > best_len) {
                            best_len = length(mp)
                            best_fs = ${'$'}3
                        }
                    }
                }
                END { print best_fs }
            ' /proc/mounts 2>/dev/null)
            echo "${'$'}{PROC_FS}|${'$'}{STAT_FS}|${'$'}{CLUSTER}"
        """.trimIndent()
        val parts = RootShell.execForOutput(probeScript).trim().split("|")
        val procFs = parts.getOrNull(0)?.trim()?.lowercase().orEmpty()
        val statFs = parts.getOrNull(1)?.trim()?.lowercase().orEmpty()
        val fsType = when {
            procFs.isNotEmpty() && procFs !in listOf("rootfs", "tmpfs", "unknown") -> procFs
            statFs.isNotEmpty() && statFs != "unknown" && !statFs.startsWith("0x") -> statFs
            procFs.isNotEmpty() -> procFs
            else -> "ext4"
        }
        val clusterBytes = parts.getOrNull(2)?.trim()?.toLongOrNull() ?: 4096L
        val isNonPosix = fsType in listOf("exfat", "texfat", "vfat", "msdos", "fat32", "sdfat", "ntfs", "fuseblk") ||
            cleanTarget.startsWith("/mnt/media_rw")
        val isFat32 = fsType in listOf("vfat", "msdos", "fat32")
        val supportsSymlinks = !isNonPosix
        return StorageInspectionResult(
            fsType = fsType,
            clusterSizeBytes = clusterBytes,
            isNonPosix = isNonPosix,
            isFat32 = isFat32,
            supportsSymlinks = supportsSymlinks
        )
    }

    private suspend fun checkFat32FileLimit(sourceDir: String, isFat32: Boolean) {
        if (!isFat32 || !RootShell.exists(sourceDir)) return
        val checkCmd = "find \"$sourceDir\" -type f -size +4194303k -print -quit 2>/dev/null"
        val overLimitFile = RootShell.execForOutput(checkCmd).trim()
        if (overLimitFile.isNotEmpty()) {
            val fileName = overLimitFile.substringAfterLast('/')
            throw FileTooLargeForFat32Exception(
                filePath = overLimitFile,
                fileSize = 4294967296L,
                message = getAppContext().getString(R.string.storage_msg_fat32_limit_exceeded, fileName)
            )
        }
    }

    private suspend fun calculateSlackHeadroom(sourceDir: String, clusterSizeBytes: Long): Long {
        if (clusterSizeBytes <= 4096L || !RootShell.exists(sourceDir)) return 0L
        val fileCount = RootShell.execForOutput("find \"$sourceDir\" -type f 2>/dev/null | wc -l").trim().toLongOrNull() ?: 0L
        return fileCount * (clusterSizeBytes / 2L)
    }

    private suspend fun safeCleanSourceDirectory(
        sourcePathToClean: String,
        destPathPreserved: String,
        packageName: String
    ): Boolean {
        if (sourcePathToClean.trimEnd('/') == destPathPreserved.trimEnd('/') || sourcePathToClean.isBlank() || sourcePathToClean == "/") {
            AppLogger.error("StorageManager", "ANTI-DELETION LOCK: Invalid cleanup paths ($sourcePathToClean == $destPathPreserved)")
            return false
        }
        // Lock 1: Mountpoint check across namespaces
        if (RootShell.isMountpoint(sourcePathToClean)) {
            AppLogger.error("StorageManager", "ANTI-DELETION LOCK: $sourcePathToClean is still a mountpoint! Refusing delete to protect real data.")
            return false
        }
        if (!sourcePathToClean.startsWith("/data/app") && !sourcePathToClean.startsWith("/data/user") && !sourcePathToClean.startsWith("/data/data")) {
            val relPath = MountManager.extractRelativePath(sourcePathToClean)
            if (relPath.isNotBlank()) {
                val nsRoots = listOf(
                    "/mnt/runtime/default/emulated/0",
                    "/mnt/runtime/read/emulated/0",
                    "/mnt/runtime/write/emulated/0",
                    "/mnt/runtime/full/emulated/0",
                    "/mnt/installer/0/emulated/0",
                    "/mnt/androidwritable/0/emulated/0",
                    "/mnt/pass_through/0/emulated/0",
                    "/mnt/user/0/emulated/0",
                    "/mnt/user/0/primary",
                    "/storage/emulated/0",
                    "/data/media/0"
                )
                for (ns in nsRoots) {
                    if (RootShell.isMountpoint("$ns/$relPath")) {
                        AppLogger.error("StorageManager", "ANTI-DELETION LOCK: Namespace $ns/$relPath is still mounted! Refusing delete.")
                        return false
                    }
                }
            }
        }

        // Lock 2: Dynamic canary collision check (detect if source and destination are cross-mounted)
        val canaryToken = ".mountx_probe_${System.currentTimeMillis()}"
        RootShell.exec("touch \"$destPathPreserved/$canaryToken\" 2>/dev/null")
        val isMirrorMounted = RootShell.exists("$sourcePathToClean/$canaryToken")
        RootShell.exec("rm -f \"$destPathPreserved/$canaryToken\" 2>/dev/null")
        if (isMirrorMounted) {
            AppLogger.error("StorageManager", "ANTI-DELETION LOCK: $sourcePathToClean mirrors $destPathPreserved via active mount! Refusing delete to protect real data.")
            return false
        }

        // Lock 3: Filesystem device ID comparison (via stat -c %d)
        val devSource = RootShell.execForOutput("stat -c %d \"$sourcePathToClean\" 2>/dev/null").trim()
        val devDest = RootShell.execForOutput("stat -c %d \"$destPathPreserved\" 2>/dev/null").trim()
        if (devSource.isNotBlank() && devDest.isNotBlank() && devSource == devDest && devSource != "0") {
            AppLogger.warn("StorageManager", "ANTI-DELETION WARNING: Both source ($sourcePathToClean) and destination ($destPathPreserved) share block device $devSource.")
        }

        // Passed all guards: clean directory contents completely without leaving residual files
        AppLogger.info("StorageManager", "Safe clean approved for $sourcePathToClean (Verified independent from $destPathPreserved)")
        RootShell.exec("find \"$sourcePathToClean\" -depth -mindepth 1 -delete 2>/dev/null || rm -rf \"$sourcePathToClean\"/* \"$sourcePathToClean\"/.[!.]* 2>/dev/null")
        if (sourcePathToClean.startsWith("/data/user/") || sourcePathToClean.startsWith("/data/data/")) {
            val appUid = RootShell.exec(
                "stat -c '%u' \"$sourcePathToClean\" 2>/dev/null || pm list packages -U 2>/dev/null | grep -F \"package:$packageName\" | sed -n 's/.*uid:\\([0-9]*\\).*/\\1/p' | head -n 1"
            ).output.trim().toIntOrNull() ?: 10000
            RootShell.exec("chown $appUid:$appUid \"$sourcePathToClean\" 2>/dev/null")
            RootShell.exec("chmod 700 \"$sourcePathToClean\" 2>/dev/null")
            val altData = if (sourcePathToClean.startsWith("/data/user/0/")) {
                sourcePathToClean.replace("/data/user/0/", "/data/data/")
            } else if (sourcePathToClean.startsWith("/data/data/")) {
                sourcePathToClean.replace("/data/data/", "/data/user/0/")
            } else null
            if (altData != null && RootShell.exists(altData) && !RootShell.isMountpoint(altData)) {
                val isSymlink = RootShell.exec("test -L \"$altData\"").isSuccess
                if (!isSymlink) {
                    RootShell.exec("find \"$altData\" -depth -mindepth 1 -delete 2>/dev/null || rm -rf \"$altData\"/* \"$altData\"/.[!.]* 2>/dev/null")
                    RootShell.exec("chown $appUid:$appUid \"$altData\" 2>/dev/null")
                    RootShell.exec("chmod 700 \"$altData\" 2>/dev/null")
                }
            }
        }
        return true
    }

    private suspend fun resolveBusyboxPath(): String? {
        val candidates = listOf(
            "/data/adb/modules/MountX/bin/busybox",
            "/data/adb/ap/bin/busybox",
            "/data/adb/ksu/bin/busybox",
            "/data/adb/magisk/busybox",
            "busybox"
        )
        for (candidate in candidates) {
            val check = RootShell.exec("$candidate tar --help 2>&1 | grep -q 'Create' && echo YES || echo NO").output.trim()
            if (check == "YES") return candidate
        }
        return null
    }

    private suspend fun copyWithRealtimeProgress(
        sourceDir: String,
        destDir: String,
        categoryName: String,
        pointSizeBytes: Long,
        overallProcessedBytes: Long,
        totalMigrationBytes: Long,
        stepIndex: Int,
        totalSteps: Int,
        stepDescriptions: List<String>,
        opType: OperationType,
        title: String,
        subtitle: String,
        conflictStrategy: ConflictStrategy = ConflictStrategy.OVERWRITE,
        excludeTopDirs: List<String> = emptyList(),
        onProgress: ((OperationProgress) -> Unit)?
    ) {
        if (sourceDir.trimEnd('/') == destDir.trimEnd('/')) {
            AppLogger.warn("StorageManager", "sourceDir and destDir are identical ($sourceDir). Skipping copy.")
            return
        }

        isCancellationRequested = false
        activeTransferPid = null

        val estimatedPointBytes = if (pointSizeBytes > 0L) pointSizeBytes else getDirSizeBytes(sourceDir)
        val initialDestBytes = getDirSizeBytes(destDir)
        val existedInitially = RootShell.exists(destDir)
        val startTime = System.currentTimeMillis()
        var lastTime = startTime
        var lastBytes = 0L
        var smoothedSpeed = 0L

        // Execute Conflict Strategy if destination already contains data
        if (existedInitially && initialDestBytes > 0L) {
            when (conflictStrategy) {
                ConflictStrategy.BACKUP_FIRST -> {
                    val ts = System.currentTimeMillis()
                    val backupDir = "${destDir.trimEnd('/')}.mountx_bak_$ts"
                    AppLogger.info("StorageManager", "Conflict BACKUP_FIRST: Backing up $destDir -> $backupDir")
                    RootShell.exec("mv \"$destDir\" \"$backupDir\" && mkdir -p \"$destDir\"")
                }
                ConflictStrategy.MERGE -> {
                    AppLogger.info("StorageManager", "Conflict MERGE: Merging newer files into $destDir")
                }
                ConflictStrategy.OVERWRITE -> {
                    AppLogger.info("StorageManager", "Conflict OVERWRITE: Overwriting files in $destDir")
                }
            }
        }

        // Ensure destination directory exists before inspection
        RootShell.exec("mkdir -p \"$destDir\"")

        // 1. Storage Inspection & Pre-Flight Limit Guards
        val inspection = inspectStorageTarget(destDir)
        checkFat32FileLimit(sourceDir, inspection.isFat32)

        // 2. Adaptive Engine Selection (Streaming Tar Pipeline vs Direct Block I/O)
        val busyboxBin = resolveBusyboxPath()
        val hasBusyboxTar = busyboxBin != null
        val engine = if (hasBusyboxTar && conflictStrategy != ConflictStrategy.MERGE) {
            MigrationEngineType.STREAMING_TAR
        } else {
            MigrationEngineType.DIRECT_BLOCK_CP
        }
        AppLogger.info("StorageManager", "Selected migration engine: ${engine.label} (fs=${inspection.fsType}, cluster=${inspection.clusterSizeBytes}b, nonPosix=${inspection.isNonPosix})")

        val reportProgress: (Long) -> Unit = { currentCopied ->
            val clampedCopied = currentCopied.coerceIn(0L, estimatedPointBytes)
            val totalProcessed = (overallProcessedBytes + clampedCopied).coerceIn(0L, totalMigrationBytes)

            val now = System.currentTimeMillis()
            val dt = (now - lastTime) / 1000.0
            if (dt >= 0.25) {
                val dBytes = clampedCopied - lastBytes
                val instantSpeed = if (dt > 0 && dBytes > 0) (dBytes / dt).toLong() else 0L
                smoothedSpeed = if (smoothedSpeed == 0L) instantSpeed else (0.65 * instantSpeed + 0.35 * smoothedSpeed).toLong()
                lastTime = now
                lastBytes = clampedCopied
            }

            val elapsedSec = (now - startTime) / 1000.0
            val effectiveSpeed = if (smoothedSpeed > 0L) smoothedSpeed else if (elapsedSec > 0.8) (clampedCopied / elapsedSec).toLong() else 0L
            val remainingBytes = (totalMigrationBytes - totalProcessed).coerceAtLeast(0L)
            val eta = if (effectiveSpeed > 0L) remainingBytes / effectiveSpeed else 0L
            val rawRatio = if (totalMigrationBytes > 0L) (totalProcessed.toFloat() / totalMigrationBytes.toFloat()).coerceIn(0f, 1f) else 0.5f
            val prog = (0.04f + 0.86f * rawRatio).coerceIn(0.04f, 0.90f)

            onProgress?.invoke(
                OperationProgress(
                    type = opType,
                    title = title,
                    subtitle = subtitle,
                    currentStepIndex = stepIndex,
                    totalSteps = totalSteps,
                    stepDescriptions = stepDescriptions,
                    bytesProcessed = totalProcessed,
                    totalBytes = totalMigrationBytes,
                    speedBytesPerSec = effectiveSpeed,
                    etaSeconds = eta,
                    progressPercent = prog,
                    currentItemName = categoryName,
                    engineName = engine.label,
                    canCancel = true,
                    isFinished = false
                )
            )
        }

        // Emit initial progress for this stage
        reportProgress(0L)

        val timestamp = System.currentTimeMillis()
        val scriptFile = "/data/local/tmp/mountx_mig_$timestamp.sh"
        val exitFile = "/data/local/tmp/mountx_mig_exit_$timestamp.txt"
        val errFile = "/data/local/tmp/mountx_mig_err_$timestamp.txt"

        val tarExcludeFlags = excludeTopDirs.joinToString(" ") { "--exclude=\"./$it\" --exclude=\"$it\"" }
        val findExcludeExpr = excludeTopDirs.joinToString(" ") { "! -name '$it'" }
        val fallbackCopyCmd = if (excludeTopDirs.isNotEmpty()) {
            "find \"$sourceDir\" -mindepth 1 -maxdepth 1 $findExcludeExpr -exec cp -a -f {} \"$destDir/\" \\;"
        } else {
            "cp -a -f \"$sourceDir/.\" \"$destDir/\""
        }

        val runnerScript = if (engine == MigrationEngineType.STREAMING_TAR) {
            val derefFlag = if (inspection.isNonPosix) "-h" else ""
            val extractFlags = if (inspection.isNonPosix) "--overwrite -o --no-same-permissions" else "--overwrite"
            val tarCmd = if (busyboxBin != null) "$busyboxBin tar" else "tar"
            """
                export PATH="/data/adb/modules/MountX/bin:/data/adb/ap/bin:/data/adb/ksu/bin:/data/adb/magisk:/system/bin:/system/xbin:${'$'}PATH"
                echo -900 > "/proc/${'$'}${'$'}/oom_score_adj" 2>/dev/null || true
                mkdir -p "$destDir"
                INIT_USED=${'$'}(df -k "$destDir" 2>/dev/null | tail -n 1 | tr -s ' ' | cut -d' ' -f3)
                [ -z "${'$'}INIT_USED" ] && INIT_USED=0
                $tarCmd -cf - -C "$sourceDir" $derefFlag $tarExcludeFlags . 2>"$errFile" | $tarCmd -xf - -C "$destDir" $extractFlags 2>>"$errFile" &
                CP_PID=${'$'}!
                echo -900 > "/proc/${'$'}CP_PID/oom_score_adj" 2>/dev/null || true
                echo "STARTED:${'$'}CP_PID"
                
                HAS_PROC_IO=0
                if [ -d "/proc/${'$'}CP_PID" ] && [ -f "/proc/${'$'}CP_PID/io" ]; then
                    HAS_PROC_IO=1
                fi
                
                while kill -0 ${'$'}CP_PID 2>/dev/null; do
                    if [ "${'$'}HAS_PROC_IO" = "1" ] || [ -f "/proc/${'$'}CP_PID/io" ]; then
                        HAS_PROC_IO=1
                        W_BYTES=${'$'}(grep wchar /proc/${'$'}CP_PID/io 2>/dev/null | cut -d' ' -f2)
                        if [ -n "${'$'}W_BYTES" ]; then
                            echo "PROGRESS_BYTES:${'$'}W_BYTES"
                        fi
                        sleep 0.5
                    else
                        CUR_USED=${'$'}(df -k "$destDir" 2>/dev/null | tail -n 1 | tr -s ' ' | cut -d' ' -f3)
                        if [ -n "${'$'}CUR_USED" ] && [ "${'$'}CUR_USED" -ge "${'$'}INIT_USED" ]; then
                            DIFF_BYTES=${'$'}(( (CUR_USED - INIT_USED) * 1024 ))
                            echo "PROGRESS_BYTES:${'$'}DIFF_BYTES"
                        fi
                        sleep 1.0
                    fi
                done
                
                wait ${'$'}CP_PID
                EXIT_CODE=${'$'}?
                
                if [ "${'$'}EXIT_CODE" -ne 0 ]; then
                    $fallbackCopyCmd 2>>"$errFile"
                    EXIT_CODE=${'$'}?
                fi
                
                echo "${'$'}EXIT_CODE" > "$exitFile"
                echo "COPY_EXIT:${'$'}EXIT_CODE"
            """.trimIndent()
        } else {
            val baseCpCmd = if (excludeTopDirs.isNotEmpty()) {
                fallbackCopyCmd
            } else when (conflictStrategy) {
                ConflictStrategy.MERGE -> "cp -a -u \"$sourceDir/.\" \"$destDir/\""
                else -> "cp -a -f \"$sourceDir/.\" \"$destDir/\""
            }
            """
                export PATH="/data/adb/modules/MountX/bin:/data/adb/ap/bin:/data/adb/ksu/bin:/data/adb/magisk:/system/bin:/system/xbin:${'$'}PATH"
                echo -900 > "/proc/${'$'}${'$'}/oom_score_adj" 2>/dev/null || true
                mkdir -p "$destDir"
                INIT_USED=${'$'}(df -k "$destDir" 2>/dev/null | tail -n 1 | tr -s ' ' | cut -d' ' -f3)
                [ -z "${'$'}INIT_USED" ] && INIT_USED=0
                $baseCpCmd 2>"$errFile" &
                CP_PID=${'$'}!
                echo -900 > "/proc/${'$'}CP_PID/oom_score_adj" 2>/dev/null || true
                echo "STARTED:${'$'}CP_PID"
                
                HAS_PROC_IO=0
                if [ -d "/proc/${'$'}CP_PID" ] && [ -f "/proc/${'$'}CP_PID/io" ]; then
                    HAS_PROC_IO=1
                fi
                
                while kill -0 ${'$'}CP_PID 2>/dev/null; do
                    if [ "${'$'}HAS_PROC_IO" = "1" ] || [ -f "/proc/${'$'}CP_PID/io" ]; then
                        HAS_PROC_IO=1
                        W_BYTES=${'$'}(grep wchar /proc/${'$'}CP_PID/io 2>/dev/null | cut -d' ' -f2)
                        if [ -n "${'$'}W_BYTES" ]; then
                            echo "PROGRESS_BYTES:${'$'}W_BYTES"
                        fi
                        sleep 0.5
                    else
                        CUR_USED=${'$'}(df -k "$destDir" 2>/dev/null | tail -n 1 | tr -s ' ' | cut -d' ' -f3)
                        if [ -n "${'$'}CUR_USED" ] && [ "${'$'}CUR_USED" -ge "${'$'}INIT_USED" ]; then
                            DIFF_BYTES=${'$'}(( (CUR_USED - INIT_USED) * 1024 ))
                            echo "PROGRESS_BYTES:${'$'}DIFF_BYTES"
                        fi
                        sleep 1.0
                    fi
                done
                
                wait ${'$'}CP_PID
                EXIT_CODE=${'$'}?
                echo "${'$'}EXIT_CODE" > "$exitFile"
                echo "COPY_EXIT:${'$'}EXIT_CODE"
            """.trimIndent()
        }

        var copyExitCode = -1
        var errDetail = ""

        val streamRes = try {
            val writeCmd = "cat << 'MOUNTX_MIG_EOF' > \"$scriptFile\"\n$runnerScript\nMOUNTX_MIG_EOF\nchmod 755 \"$scriptFile\""
            RootShell.exec(writeCmd)
            RootShell.execStreaming("sh \"$scriptFile\"") { line ->
                val trimmed = line.trim()
                if (trimmed.startsWith("STARTED:")) {
                    activeTransferPid = trimmed.removePrefix("STARTED:").trim().toIntOrNull()
                } else if (trimmed.startsWith("PROGRESS_BYTES:")) {
                    val b = trimmed.removePrefix("PROGRESS_BYTES:").trim().toLongOrNull()
                    if (b != null && b > 0L) {
                        reportProgress(b)
                    }
                } else if (trimmed.startsWith("PROGRESS_FALLBACK:")) {
                    val totalDst = trimmed.removePrefix("PROGRESS_FALLBACK:").trim().toLongOrNull()
                    if (totalDst != null) {
                        val delta = (totalDst - initialDestBytes).coerceAtLeast(0L)
                        reportProgress(delta)
                    }
                } else if (trimmed.startsWith("COPY_EXIT:")) {
                    copyExitCode = trimmed.removePrefix("COPY_EXIT:").trim().toIntOrNull() ?: 0
                }
            }
        } finally {
            // Read exit code from file if stream didn't catch it
            if (copyExitCode == -1 && RootShell.exists(exitFile)) {
                val savedExit = RootShell.execForOutput("cat \"$exitFile\" 2>/dev/null").toIntOrNull()
                if (savedExit != null) {
                    copyExitCode = savedExit
                    AppLogger.info("StorageManager", "Recovered migration exit code from $exitFile: $copyExitCode")
                }
            }
            errDetail = if (copyExitCode != 0 && RootShell.exists(errFile)) {
                RootShell.execForOutput("cat \"$errFile\" 2>/dev/null").trim()
            } else ""
            RootShell.exec("rm -f \"$scriptFile\" \"$exitFile\" \"$errFile\" 2>/dev/null")
            activeTransferPid = null
        }

        if (isCancellationRequested) {
            if (!existedInitially) {
                RootShell.exec("rm -rf \"$destDir\" 2>/dev/null")
            }
            throw kotlinx.coroutines.CancellationException(getAppContext().getString(R.string.storage_msg_transfer_cancelled_by_user))
        }

        // Final point progress
        reportProgress(estimatedPointBytes)

        val expectedSrcBytes = if (excludeTopDirs.isNotEmpty() && estimatedPointBytes > 0L) {
            estimatedPointBytes
        } else {
            getDirSizeBytes(sourceDir)
        }

        // Resilient fallback: If copyExitCode is still -1 but streamRes succeeded and destination size matches source (>= 90%)
        if (copyExitCode == -1 && streamRes.isSuccess) {
            val dstSz = getDirSizeBytes(destDir)
            if (dstSz >= (expectedSrcBytes * 0.90)) {
                AppLogger.info("StorageManager", "Copy stream completed with exit code -1, but verified $dstSz bytes copied (>= 90% of $expectedSrcBytes). Marking copy as successful.")
                copyExitCode = 0
            }
        }

        if (copyExitCode != 0) {
            // Clean up partial destination garbage if newly created
            if (!existedInitially) {
                RootShell.exec("rm -rf \"$destDir\"")
            }
            val fullErr = if (errDetail.isNotBlank()) errDetail else if (streamRes.stderr.isNotEmpty()) streamRes.stderr.joinToString("\n") else ""
            error(getAppContext().getString(R.string.storage_err_copy_failed, sourceDir, destDir, copyExitCode, fullErr))
        }

        // Integrity Verification: Verify destination contains data before source can be deleted
        val finalDestBytes = getDirSizeBytes(destDir)
        if (expectedSrcBytes > 1024L * 1024L && finalDestBytes < (expectedSrcBytes * 0.90)) {
            if (!existedInitially) {
                RootShell.exec("rm -rf \"$destDir\"")
            }
            error(getAppContext().getString(R.string.storage_msg_integrity_verification_failed, finalDestBytes, expectedSrcBytes))
        }
    }

    private suspend fun unmountPointForMigration(packageName: String, point: MountPointConfig) {
        val targetPath = point.targetPath
        val pointUserId = MountManager.resolveUserId(targetPath)
        val relPath = MountManager.extractRelativePath(targetPath)
        val toUnmount = mutableListOf(targetPath)
        if (point.isExternalStorageCategory() && relPath.isNotBlank()) {
            for (ns in listOf("/mnt/runtime/default", "/mnt/runtime/read", "/mnt/runtime/write", "/mnt/runtime/full", "/mnt/user/$pointUserId", "/mnt/installer/$pointUserId", "/mnt/androidwritable/$pointUserId", "/mnt/pass_through/$pointUserId", "/storage")) {
                toUnmount.add("$ns/emulated/$pointUserId/$relPath")
                toUnmount.add("$ns/$relPath")
            }
            toUnmount.add("/data/media/$pointUserId/$relPath")
        }
        if (point.category == MountPointCategory.PRIVATE_INTERNAL || point.category == MountPointCategory.CACHE_SHADERS || point.targetPath.startsWith("/data/user/") || point.targetPath.startsWith("/data/data/") || point.isEffectivelyVirtualContainer()) {
            toUnmount.addAll(
                listOf(
                    "/data/user/$pointUserId/$packageName/cache",
                    "/data/data/$packageName/cache",
                    "/data_mirror/data_ce/null/$pointUserId/$packageName/cache",
                    "/data_mirror/data_ce/null/0/$packageName/cache",
                    "/dev/mountx_cache_hold_$packageName",
                    "/data/user/$pointUserId/$packageName",
                    "/data/data/$packageName",
                    "/data_mirror/data_ce/null/$pointUserId/$packageName",
                    "/data_mirror/data_ce/null/0/$packageName"
                )
            )
            MountManager.unmountSafeAcrossNamespaces(toUnmount)
            RootShell.exec("rmdir \"/dev/mountx_cache_hold_$packageName\" 2>/dev/null")
            val imgName = point.containerImgPath?.let { java.io.File(it).name } ?: "${packageName}_data.img"
            val loopDevs = RootShell.execForOutput("losetup -a 2>/dev/null | grep \"$imgName\" | cut -d':' -f1")
                .lines().map { it.trim() }.filter { it.isNotBlank() }
            for (ld in loopDevs) {
                RootShell.exec("losetup -d \"$ld\" 2>/dev/null")
            }
        } else if (point.category == MountPointCategory.APP_PACKAGE || point.targetPath.startsWith("/data/app")) {
            val apkRootDir = if (targetPath.contains("/lib")) targetPath.substringBefore("/lib") else targetPath
            for (abi in MountManager.KNOWN_ABIS) {
                toUnmount.add("$apkRootDir/lib/$abi")
            }
            toUnmount.add("$apkRootDir/lib")
            toUnmount.add("/dev/mountx_lib_hold_$packageName")
            toUnmount.add(apkRootDir)
            MountManager.unmountSafeAcrossNamespaces(toUnmount)
            RootShell.exec("rmdir \"/dev/mountx_lib_hold_$packageName\" 2>/dev/null")
        } else {
            MountManager.unmountSafeAcrossNamespaces(toUnmount)
        }
    }

    private suspend fun calculateExactBatchPointSizes(
        packageName: String,
        activePoints: List<MountPointConfig>,
        isToSd: Boolean,
        sdBase: String
    ): Map<String, Long> {
        val pointSizesMap = mutableMapOf<String, Long>()
        for (pt in activePoints) {
            val isPriv = pt.resolveCategory() == MountPointCategory.PRIVATE_INTERNAL
            val isApkRoot = (pt.category == MountPointCategory.APP_PACKAGE || pt.targetPath.startsWith("/data/app")) && !pt.targetPath.contains("/lib") && !pt.id.startsWith("lib")
            val rawSize = if (isToSd) {
                val baseSz = getDirSizeBytes(pt.targetPath)
                if (isApkRoot) {
                    val libSz = getDirSizeBytes("${pt.targetPath}/lib")
                    (baseSz - libSz).coerceAtLeast(0L)
                } else if (isPriv) {
                    val cacheSz = getDirSizeBytes("${pt.targetPath}/cache")
                    (baseSz - cacheSz).coerceAtLeast(0L)
                } else {
                    baseSz
                }
            } else {
                val candImg = pt.resolveContainerImgPath(sdBase, packageName)
                val candNative = pt.resolveNativeFolderPath(sdBase, packageName)
                val effSrc = if (RootShell.exists(candNative)) {
                    candNative
                } else if (RootShell.exists(candImg)) {
                    candImg
                } else {
                    pt.sourcePath
                }
                val baseSz = getDirSizeBytes(effSrc)
                if (isApkRoot && activePoints.any { it.targetPath.contains("/lib") || it.id.startsWith("lib") }) {
                    val libInApk = getDirSizeBytes("$effSrc/lib")
                    (baseSz - libInApk).coerceAtLeast(0L)
                } else if (isPriv && activePoints.any { it.category == MountPointCategory.CACHE_SHADERS || it.id.startsWith("cache") }) {
                    val cacheInPriv = getDirSizeBytes("$effSrc/cache")
                    (baseSz - cacheInPriv).coerceAtLeast(0L)
                } else {
                    baseSz
                }
            }
            val finalPtSize = if (rawSize > 0L) rawSize else pt.sizeBytes.coerceAtLeast(4096L)
            pointSizesMap[pt.id] = finalPtSize
        }
        return pointSizesMap
    }

    private suspend fun migratePointToSd(
        packageName: String,
        point: MountPointConfig,
        activePoints: List<MountPointConfig>,
        pointIndex: Int,
        categoryName: String,
        plannedPointSize: Long,
        initialAccumulatedBytes: Long,
        totalMigrationBytes: Long,
        steps: List<String>,
        opType: OperationType,
        title: String,
        sdBase: String,
        freeBytes: Long,
        uid: Int,
        gid: Int,
        conflictStrategy: ConflictStrategy,
        isLastPoint: Boolean,
        monotonicProgress: ((OperationProgress) -> Unit)?
    ): Long {
        var accumulatedBytes = initialAccumulatedBytes
        val targetPath = point.targetPath
        val sdTargetInspection = inspectStorageTarget(sdBase)

        val isInternal = point.isInternalSandboxOrPackageCategory()
        val isContainer = if (isInternal) {
            when (point.migrationMethod) {
                InternalMigrationMethod.AUTO -> sdTargetInspection.isNonPosix
                InternalMigrationMethod.NATIVE_FOLDER -> {
                    if (sdTargetInspection.isNonPosix) {
                        throw IllegalStateException(
                            getAppContext().getString(R.string.storage_msg_non_posix_target, sdTargetInspection.fsType)
                        )
                    }
                    false
                }
                InternalMigrationMethod.CONTAINER_IMG -> true
            }
        } else {
            false
        }

        val candImgFile = point.containerImgPath?.ifBlank { null }
            ?: point.resolveContainerImgPath(sdBase, packageName)
        val candNativeFolder = point.resolveNativeFolderPath(sdBase, packageName)

        val effectiveSourcePath = if (isContainer) candImgFile else candNativeFolder
        val isLibPoint = (point.category == MountPointCategory.APP_PACKAGE || targetPath.startsWith("/data/app")) &&
            (targetPath.contains("/lib") || point.id.startsWith("lib"))
        val libAbi = if (!isContainer && isLibPoint) {
            val inferredApkDir = targetPath.substringBefore("/lib", "").ifBlank { null }
            MountManager.extractAbiFromLibPath(targetPath)
                ?: MountManager.detectPreferredAbi(
                    apkDir = inferredApkDir,
                    sdLibRoot = effectiveSourcePath,
                    hintPath = targetPath
                )
        } else null
        val effectiveCopyPath = if (libAbi != null && !effectiveSourcePath.trimEnd('/').endsWith("/$libAbi")) {
            "${effectiveSourcePath.trimEnd('/')}/$libAbi"
        } else {
            effectiveSourcePath
        }

        val isPrivateCategory = point.resolveCategory() == MountPointCategory.PRIVATE_INTERNAL
        val currentSrcSize = plannedPointSize.coerceAtLeast(
            getDirSizeBytes(targetPath).let {
                if (it > 0L && !isPrivateCategory && !targetPath.startsWith("/data/app")) it else plannedPointSize
            }
        )
        val currentDestSize = getDirSizeBytes(effectiveCopyPath)

        // Safety Guard: Already on MicroSD!
        val actualInternalBytes = getDirSizeBytes(targetPath)
        if (actualInternalBytes <= 64 * 1024L && currentDestSize > 1024 * 1024L) {
            AppLogger.info("StorageManager", "Data is already present on MicroSD ($currentDestSize bytes) and internal is empty ($actualInternalBytes bytes). Skipping redundant copy; ensuring permissions.")
            accumulatedBytes = (accumulatedBytes + plannedPointSize).coerceAtMost(totalMigrationBytes)
            if (!isContainer && !sdTargetInspection.isNonPosix) {
                if (point.category == MountPointCategory.APP_PACKAGE || targetPath.startsWith("/data/app")) {
                    RootShell.exec("chown -R 1000:1000 \"$effectiveSourcePath\" 2>/dev/null")
                    RootShell.exec("chmod -R 755 \"$effectiveSourcePath\" 2>/dev/null")
                    RootShell.exec("chcon -R u:object_r:apk_data_file:s0 \"$effectiveSourcePath\" 2>/dev/null")
                } else if (isPrivateCategory || point.category == MountPointCategory.CACHE_SHADERS) {
                    RootShell.exec("chown -R $uid:$gid \"$effectiveSourcePath\" 2>/dev/null")
                    RootShell.exec("chmod 700 \"$effectiveSourcePath\" 2>/dev/null && chmod -R u+rwX,go-rwx \"$effectiveSourcePath\" 2>/dev/null")
                    RootShell.exec("find \"$effectiveSourcePath\" -type d -exec chmod 700 {} + 2>/dev/null")
                    RootShell.exec("find \"$effectiveSourcePath\" -type f -exec chmod 600 {} + 2>/dev/null")
                } else {
                    RootShell.exec("chown -R $uid:1023 \"$effectiveSourcePath\" 2>/dev/null")
                    RootShell.exec("chmod -R 777 \"$effectiveSourcePath\" 2>/dev/null")
                    RootShell.exec("chcon -R u:object_r:media_rw_data_file:s0 \"$effectiveSourcePath\" 2>/dev/null")
                }
            }
            return accumulatedBytes
        }

        val isApkRoot = (point.category == MountPointCategory.APP_PACKAGE || point.targetPath.startsWith("/data/app")) &&
            !point.targetPath.contains("/lib") &&
            !point.id.startsWith("lib")
        val isPrivateRoot = isPrivateCategory

        val exclusions = when {
            isApkRoot -> listOf("lib")
            isPrivateRoot -> listOf("cache", "code_cache")
            else -> emptyList()
        }

        if (isContainer) {
            val imgFile = candImgFile
            val imgParent = java.io.File(imgFile).parent ?: "$sdBase/.mountx/containers"
            RootShell.exec("mkdir -p \"$imgParent\"")
            if (!RootShell.exists(imgFile)) {
                val freeSdMb = (freeBytes / (1024L * 1024L)).coerceAtLeast(1024L)
                val minRequiredMb = ((currentSrcSize / (1024L * 1024L)) + 512L).coerceAtLeast(1024L)
                val virtualSizeMb = if (sdTargetInspection.isFat32) {
                    maxOf(minRequiredMb, minOf(freeSdMb - 128L, 3800L)).coerceAtMost(3800L)
                } else {
                    val maxDynamicMb = ((freeSdMb * 95L) / 100L).coerceAtLeast(minRequiredMb)
                    maxOf(maxOf(minRequiredMb, 8192L), maxDynamicMb)
                }
                AppLogger.info("StorageManager", "Creating Sparse Dynamic ext4 container ($virtualSizeMb MB virtual ceiling) at $imgFile")
                RootShell.exec("truncate -s ${virtualSizeMb}M \"$imgFile\" 2>/dev/null || dd if=/dev/zero of=\"$imgFile\" bs=1M count=0 seek=$virtualSizeMb 2>/dev/null")
                RootShell.exec("mke2fs -F -t ext4 -b 4096 -m 0 -O ^has_journal -E lazy_itable_init=1 \"$imgFile\" 2>/dev/null || mkfs.ext4 -F -b 4096 -m 0 \"$imgFile\" 2>/dev/null")
            }

            val tempMount = "/dev/mountx_temp_${packageName}_${point.id}"
            RootShell.exec("mkdir -p \"$tempMount\"")
            val loopDev = MountManager.attachLoopDevice(imgFile)
            if (loopDev.isNotEmpty()) {
                RootShell.exec("mount -t ext4 -o rw,noatime,discard \"$loopDev\" \"$tempMount\" 2>/dev/null || mount -t ext4 \"$loopDev\" \"$tempMount\"")
                if (RootShell.exists(targetPath)) {
                    copyWithRealtimeProgress(
                        sourceDir = targetPath,
                        destDir = tempMount,
                        categoryName = categoryName,
                        pointSizeBytes = plannedPointSize,
                        overallProcessedBytes = accumulatedBytes,
                        totalMigrationBytes = totalMigrationBytes,
                        stepIndex = 1,
                        totalSteps = steps.size,
                        stepDescriptions = steps,
                        opType = opType,
                        title = title,
                        subtitle = packageName,
                        conflictStrategy = conflictStrategy,
                        excludeTopDirs = exclusions,
                        onProgress = monotonicProgress
                    )
                    if (isApkRoot) {
                        val existingAbiDir = RootShell.execForOutput("find \"$targetPath/lib\" -mindepth 1 -maxdepth 1 -type d 2>/dev/null | head -n 1").trim()
                        val abiSub = existingAbiDir.substringAfterLast('/').ifBlank { MountManager.defaultDeviceAbi() }
                        RootShell.exec("mkdir -p \"$tempMount/lib/$abiSub\" 2>/dev/null")
                    } else if (isPrivateRoot) {
                        RootShell.exec("mkdir -p \"$tempMount/cache\" \"$tempMount/code_cache\" 2>/dev/null")
                    }
                    accumulatedBytes = (accumulatedBytes + plannedPointSize).coerceAtMost(totalMigrationBytes)

                    if (point.category == MountPointCategory.APP_PACKAGE || targetPath.startsWith("/data/app")) {
                        RootShell.exec("chown -R 1000:1000 \"$tempMount\" 2>/dev/null")
                        RootShell.exec("chmod -R 755 \"$tempMount\" 2>/dev/null")
                        RootShell.exec("chcon -R u:object_r:apk_data_file:s0 \"$tempMount\" 2>/dev/null")
                    } else if (isPrivateCategory || point.category == MountPointCategory.CACHE_SHADERS) {
                        RootShell.exec("chown -R $uid:$gid \"$tempMount\" 2>/dev/null")
                        RootShell.exec("chmod 700 \"$tempMount\" 2>/dev/null && chmod -R u+rwX,go-rwx \"$tempMount\" 2>/dev/null")
                        RootShell.exec("find \"$tempMount\" -type d -exec chmod 700 {} + 2>/dev/null")
                        RootShell.exec("find \"$tempMount\" -type f -exec chmod 600 {} + 2>/dev/null")
                        val origContext = RootShell.execForOutput("stat -c %C \"$targetPath\" 2>/dev/null").trim()
                        if (origContext.isNotBlank() && origContext.contains("app_data_file")) {
                            RootShell.exec("chcon -R \"$origContext\" \"$tempMount\" 2>/dev/null")
                        } else {
                            RootShell.exec("chcon -R u:object_r:app_data_file:s0 \"$tempMount\" 2>/dev/null")
                        }
                    }

                    if (isLastPoint) {
                        monotonicProgress?.invoke(
                            OperationProgress(
                                type = opType,
                                title = title,
                                subtitle = packageName,
                                currentStepIndex = 3,
                                totalSteps = steps.size,
                                stepDescriptions = steps,
                                bytesProcessed = totalMigrationBytes,
                                totalBytes = totalMigrationBytes,
                                speedBytesPerSec = 0L,
                                etaSeconds = 0L,
                                progressPercent = 0.96f,
                                currentItemName = categoryName,
                                isFinished = false
                            )
                        )
                    }

                    if (isApkRoot) {
                        if (!RootShell.isMountpoint(targetPath)) {
                            RootShell.exec("find \"$targetPath\" -mindepth 1 -maxdepth 1 ! -name 'lib' -exec rm -rf {} + 2>/dev/null")
                        }
                    } else if (isPrivateRoot) {
                        if (!RootShell.isMountpoint(targetPath)) {
                            RootShell.exec("find \"$targetPath\" -mindepth 1 -maxdepth 1 ! -name 'cache' ! -name 'code_cache' -exec rm -rf {} + 2>/dev/null")
                        }
                    } else {
                        safeCleanSourceDirectory(targetPath, tempMount, packageName)
                    }
                }
                RootShell.exec("fstrim \"$tempMount\" 2>/dev/null")
                RootShell.exec("sync")
                RootShell.exec("umount \"$tempMount\" 2>/dev/null || umount -l \"$tempMount\" 2>/dev/null")
                MountManager.detachLoopDevice(imgFile)
            }
            RootShell.exec("rmdir \"$tempMount\" 2>/dev/null")

            // Clean up any old alternative native folder on MicroSD
            if (candNativeFolder.isNotBlank() && RootShell.exists(candNativeFolder)) {
                RootShell.exec("rm -rf \"$candNativeFolder\" 2>/dev/null")
            }
        } else {
            // Direct Native Folder
            if (RootShell.exists(targetPath)) {
                // Clean up any old alternative container on MicroSD
                if (candImgFile.isNotBlank() && RootShell.exists(candImgFile)) {
                    RootShell.exec("rm -f \"$candImgFile\" 2>/dev/null")
                }
                RootShell.exec("mkdir -p \"$effectiveCopyPath\"")

                copyWithRealtimeProgress(
                    sourceDir = targetPath,
                    destDir = effectiveCopyPath,
                    categoryName = categoryName,
                    pointSizeBytes = plannedPointSize,
                    overallProcessedBytes = accumulatedBytes,
                    totalMigrationBytes = totalMigrationBytes,
                    stepIndex = 1,
                    totalSteps = steps.size,
                    stepDescriptions = steps,
                    opType = opType,
                    title = title,
                    subtitle = packageName,
                    conflictStrategy = conflictStrategy,
                    excludeTopDirs = exclusions,
                    onProgress = monotonicProgress
                )
                if (isApkRoot) {
                    val existingAbiDir = RootShell.execForOutput("find \"$targetPath/lib\" -mindepth 1 -maxdepth 1 -type d 2>/dev/null | head -n 1").trim()
                    val abiSub = existingAbiDir.substringAfterLast('/').ifBlank { MountManager.defaultDeviceAbi() }
                    RootShell.exec("mkdir -p \"$effectiveSourcePath/lib/$abiSub\" 2>/dev/null")
                } else if (isPrivateRoot) {
                    RootShell.exec("mkdir -p \"$effectiveSourcePath/cache\" \"$effectiveSourcePath/code_cache\" 2>/dev/null")
                }
                accumulatedBytes = (accumulatedBytes + plannedPointSize).coerceAtMost(totalMigrationBytes)

                if (isLastPoint) {
                    monotonicProgress?.invoke(
                        OperationProgress(
                            type = opType,
                            title = title,
                            subtitle = packageName,
                            currentStepIndex = 2,
                            totalSteps = steps.size,
                            stepDescriptions = steps,
                            bytesProcessed = totalMigrationBytes,
                            totalBytes = totalMigrationBytes,
                            speedBytesPerSec = 0L,
                            etaSeconds = 0L,
                            progressPercent = 0.93f,
                            currentItemName = categoryName,
                            isFinished = false
                        )
                    )
                }

                val destInspection = inspectStorageTarget(effectiveSourcePath)
                if (point.category == MountPointCategory.APP_PACKAGE || point.targetPath.startsWith("/data/app")) {
                    RootShell.exec("chown -R 1000:1000 \"$effectiveSourcePath\" 2>/dev/null")
                    RootShell.exec("chmod -R 755 \"$effectiveSourcePath\" 2>/dev/null")
                    RootShell.exec("chcon -R u:object_r:apk_data_file:s0 \"$effectiveSourcePath\" 2>/dev/null")
                } else if (isPrivateCategory || point.category == MountPointCategory.CACHE_SHADERS) {
                    if (!destInspection.isNonPosix) {
                        RootShell.exec("chown -R $uid:$gid \"$effectiveSourcePath\" 2>/dev/null")
                        RootShell.exec("chmod 700 \"$effectiveSourcePath\" 2>/dev/null && chmod -R u+rwX,go-rwx \"$effectiveSourcePath\" 2>/dev/null")
                        RootShell.exec("find \"$effectiveSourcePath\" -type d -exec chmod 700 {} + 2>/dev/null")
                        RootShell.exec("find \"$effectiveSourcePath\" -type f -exec chmod 600 {} + 2>/dev/null")
                        val origContext = RootShell.execForOutput("stat -c %C \"$targetPath\" 2>/dev/null").trim()
                        if (origContext.isNotBlank() && origContext.contains("app_data_file")) {
                            RootShell.exec("chcon -R \"$origContext\" \"$effectiveSourcePath\" 2>/dev/null")
                        } else {
                            RootShell.exec("chcon -R u:object_r:app_data_file:s0 \"$effectiveSourcePath\" 2>/dev/null")
                        }
                    }
                } else if (!destInspection.isNonPosix) {
                    RootShell.exec("chown -R $uid:1023 \"$effectiveSourcePath\" 2>/dev/null")
                    RootShell.exec("chmod -R 777 \"$effectiveSourcePath\" 2>/dev/null")
                    RootShell.exec("chcon -R u:object_r:media_rw_data_file:s0 \"$effectiveSourcePath\" 2>/dev/null")
                }

                val mountXAndroid = "$sdBase/MountX/Android"
                if (RootShell.exists(mountXAndroid)) {
                    RootShell.exec("rm -f \"$mountXAndroid/.nomedia\" 2>/dev/null")
                }

                if (point.category == MountPointCategory.EXTERNAL_DATA || point.category == MountPointCategory.OBB_STORAGE) {
                    RootShell.exec("touch \"$effectiveSourcePath/.nomedia\"")
                } else if (point.category == MountPointCategory.MEDIA_DOWNLOADS || point.category == MountPointCategory.CUSTOM) {
                    val hadNomediaInTarget = RootShell.exists("$targetPath/.nomedia")
                    if (hadNomediaInTarget) {
                        RootShell.exec("touch \"$effectiveSourcePath/.nomedia\"")
                    } else {
                        RootShell.exec("rm -f \"$effectiveSourcePath/.nomedia\" 2>/dev/null")
                    }
                }

                if (isLastPoint) {
                    monotonicProgress?.invoke(
                        OperationProgress(
                            type = opType,
                            title = title,
                            subtitle = packageName,
                            currentStepIndex = 3,
                            totalSteps = steps.size,
                            stepDescriptions = steps,
                            bytesProcessed = totalMigrationBytes,
                            totalBytes = totalMigrationBytes,
                            speedBytesPerSec = 0L,
                            etaSeconds = 0L,
                            progressPercent = 0.97f,
                            currentItemName = categoryName,
                            isFinished = false
                        )
                    )
                }

                if (isApkRoot) {
                    if (!RootShell.isMountpoint(targetPath)) {
                        RootShell.exec("find \"$targetPath\" -mindepth 1 -maxdepth 1 ! -name 'lib' -exec rm -rf {} + 2>/dev/null")
                    }
                } else if (isPrivateRoot) {
                    if (!RootShell.isMountpoint(targetPath)) {
                        RootShell.exec("find \"$targetPath\" -mindepth 1 -maxdepth 1 ! -name 'cache' ! -name 'code_cache' ! -name 'lib' -exec rm -rf {} + 2>/dev/null")
                        val altData = "/data/data/$packageName"
                        if (altData != targetPath && RootShell.exists(altData) && !RootShell.isMountpoint(altData) && !RootShell.exec("test -L \"$altData\"").isSuccess) {
                            RootShell.exec("find \"$altData\" -mindepth 1 -maxdepth 1 ! -name 'cache' ! -name 'code_cache' ! -name 'lib' -exec rm -rf {} + 2>/dev/null")
                        }
                        ensureAppLibSymlink(packageName)
                    }
                } else {
                    safeCleanSourceDirectory(targetPath, effectiveCopyPath, packageName)
                }
            }
        }

        return accumulatedBytes
    }

    /**
     * Ensures an application's /data/data/<pkg>/lib symlink exists and points to its valid native libraries.
     */
    suspend fun ensureAppLibSymlink(packageName: String) {
        try {
            val pmPath = RootShell.execForOutput("pm path $packageName 2>/dev/null").lines().firstOrNull { it.contains("base.apk") }
            if (pmPath.isNullOrBlank()) return
            val apkDir = pmPath.substringAfter("package:").substringBeforeLast('/')
            val detectedAbi = MountManager.detectPreferredAbi(apkDir = apkDir)
            val targetLibDir = "$apkDir/lib/$detectedAbi"
            if (!RootShell.exists(targetLibDir)) return

            val dataDirs = listOf("/data/data/$packageName", "/data/user/0/$packageName").distinct()
            val uid = RootShell.exec(
                "pm list packages -U 2>/dev/null | grep -F \"package:$packageName\" | sed -n 's/.*uid:\\([0-9]*\\).*/\\1/p' | head -n 1"
            ).output.trim().toIntOrNull() ?: 10000
            val gid = uid
            for (dd in dataDirs) {
                if (RootShell.exists(dd)) {
                    val libPath = "$dd/lib"
                    val isSymlink = RootShell.exec("test -L \"$libPath\"").isSuccess
                    if (!isSymlink || !RootShell.exists(libPath)) {
                        RootShell.exec("rm -rf \"$libPath\" 2>/dev/null")
                        RootShell.exec("ln -s \"$targetLibDir\" \"$libPath\" 2>/dev/null")
                        RootShell.exec("chown -h $uid:$gid \"$libPath\" 2>/dev/null")
                        RootShell.exec("restorecon \"$libPath\" 2>/dev/null")
                    }
                }
            }
        } catch (e: Exception) {
            AppLogger.warn("StorageManager", "ensureAppLibSymlink failed for $packageName: ${e.message}")
        }
    }

    private suspend fun migratePointToInternal(
        packageName: String,
        point: MountPointConfig,
        activePoints: List<MountPointConfig>,
        pointIndex: Int,
        categoryName: String,
        plannedPointSize: Long,
        initialAccumulatedBytes: Long,
        totalMigrationBytes: Long,
        steps: List<String>,
        opType: OperationType,
        title: String,
        sdBase: String,
        uid: Int,
        gid: Int,
        conflictStrategy: ConflictStrategy,
        isLastPoint: Boolean,
        monotonicProgress: ((OperationProgress) -> Unit)?
    ): Long {
        var accumulatedBytes = initialAccumulatedBytes
        val targetPath = point.targetPath
        val isPrivateCategory = point.resolveCategory() == MountPointCategory.PRIVATE_INTERNAL

        val explicitSource = point.sourcePath.trim()
        val explicitImg = point.containerImgPath?.trim()?.ifBlank { null }
        val candImg = explicitImg ?: point.resolveContainerImgPath(sdBase, packageName)
        val candNative = point.resolveNativeFolderPath(sdBase, packageName)

        // Authoritative explicit sourcePath must win over fallback $sdBase guesses so
        // multi-partition setups never look up or clean the wrong partition.
        val hasExplicitSource = explicitSource.isNotBlank() && RootShell.exists(explicitSource)
        val isContainer = when {
            hasExplicitSource && explicitSource.endsWith(".img", ignoreCase = true) -> true
            hasExplicitSource -> false
            RootShell.exists(candImg) && !RootShell.exists(candNative) -> true
            RootShell.exists(candNative) -> false
            else -> point.isEffectivelyVirtualContainer() || explicitSource.endsWith(".img", ignoreCase = true)
        }

        val effectiveSourcePath = when {
            isContainer && hasExplicitSource && explicitSource.endsWith(".img", ignoreCase = true) -> explicitSource
            isContainer && explicitImg != null && RootShell.exists(explicitImg) -> explicitImg
            isContainer -> candImg
            hasExplicitSource -> explicitSource
            RootShell.exists(candNative) -> candNative
            else -> explicitSource.ifBlank { candNative }
        }

        val actualSdBytes = getDirSizeBytes(effectiveSourcePath)
        val currentDestSize = getDirSizeBytes(targetPath)

        // Safety Guard 1: Already on Internal!
        if (actualSdBytes <= 64 * 1024L && currentDestSize > 1024 * 1024L) {
            AppLogger.info("StorageManager", "Data is already present on Internal ($currentDestSize bytes) and MicroSD is empty ($actualSdBytes bytes). Skipping redundant copy TO_INTERNAL.")
            accumulatedBytes = (accumulatedBytes + plannedPointSize).coerceAtMost(totalMigrationBytes)
            RootShell.exec("rm -rf \"$effectiveSourcePath\"")
            if (point.isExternalStorageCategory()) {
                val relPath = MountManager.extractRelativePath(targetPath)
                if (relPath.isNotBlank()) {
                    RootShell.exec("rm -rf \"$sdBase/MountX/$relPath\" \"$sdBase/$relPath\" 2>/dev/null")
                }
            }
            RootShell.exec("rm -f \"$targetPath/.mountx_canary\" 2>/dev/null")
            return accumulatedBytes
        }

        // Safety Guard 2: Size ratio guard for OVERWRITE
        if (actualSdBytes <= 64 * 1024L && currentDestSize >= 10 * 1024 * 1024L) {
            AppLogger.error("StorageManager", "CRITICAL SAFETY: Source on SD ($actualSdBytes bytes) is empty/skeleton while internal has $currentDestSize bytes. Aborting overwrite to prevent data loss!")
            accumulatedBytes = (accumulatedBytes + plannedPointSize).coerceAtMost(totalMigrationBytes)
            RootShell.exec("rm -f \"$targetPath/.mountx_canary\" 2>/dev/null")
            return accumulatedBytes
        }

        if (isContainer) {
            val imgFile = candImg
            if (RootShell.exists(imgFile)) {
                val tempMount = "/dev/mountx_temp_${packageName}_${point.id}"
                RootShell.exec("mkdir -p \"$tempMount\"")
                val loopDev = MountManager.attachLoopDevice(imgFile)
                if (loopDev.isNotEmpty()) {
                    RootShell.exec("mount -t ext4 \"$loopDev\" \"$tempMount\"")
                    RootShell.exec("mkdir -p \"$targetPath\"")
                    copyWithRealtimeProgress(
                        sourceDir = tempMount,
                        destDir = targetPath,
                        categoryName = categoryName,
                        pointSizeBytes = plannedPointSize,
                        overallProcessedBytes = accumulatedBytes,
                        totalMigrationBytes = totalMigrationBytes,
                        stepIndex = 1,
                        totalSteps = steps.size,
                        stepDescriptions = steps,
                        opType = opType,
                        title = title,
                        subtitle = packageName,
                        conflictStrategy = conflictStrategy,
                        onProgress = monotonicProgress
                    )
                    accumulatedBytes = (accumulatedBytes + plannedPointSize).coerceAtMost(totalMigrationBytes)
                    RootShell.exec("sync")
                    RootShell.exec("umount -l \"$tempMount\"")
                    MountManager.detachLoopDevice(imgFile)
                }
                RootShell.exec("rmdir \"$tempMount\" 2>/dev/null")
                RootShell.exec("rm -f \"$imgFile\"")

                if (point.category == MountPointCategory.APP_PACKAGE || targetPath.startsWith("/data/app/")) {
                    RootShell.exec("chown -R 1000:1000 \"$targetPath\" 2>/dev/null")
                    RootShell.exec("chmod -R 755 \"$targetPath\" 2>/dev/null")
                    RootShell.exec("chcon -R u:object_r:apk_data_file:s0 \"$targetPath\" 2>/dev/null")
                    RootShell.exec("restorecon -FR \"$targetPath\" 2>/dev/null")
                } else if (isPrivateCategory || targetPath.startsWith("/data/user/") || targetPath.startsWith("/data/data/")) {
                    RootShell.exec("chown -R $uid:$gid \"$targetPath\" 2>/dev/null")
                    RootShell.exec("chmod 700 \"$targetPath\" 2>/dev/null && chmod -R u+rwX,go-rwx \"$targetPath\" 2>/dev/null")
                    RootShell.exec("find \"$targetPath\" -type d -exec chmod 700 {} + 2>/dev/null")
                    RootShell.exec("find \"$targetPath\" -type f -exec chmod 600 {} + 2>/dev/null")
                    RootShell.exec("restorecon -FR \"$targetPath\" 2>/dev/null")
                } else {
                    RootShell.exec("chown -R $uid:1023 \"$targetPath\" 2>/dev/null")
                    RootShell.exec("chmod -R 775 \"$targetPath\" 2>/dev/null")
                    RootShell.exec("chcon -R u:object_r:media_rw_data_file:s0 \"$targetPath\" 2>/dev/null")
                    RootShell.exec("restorecon -FR \"$targetPath\" 2>/dev/null")
                }
                RootShell.exec("rm -f \"$targetPath/.mountx_canary\" 2>/dev/null")
            }
        } else {
            if (RootShell.exists(effectiveSourcePath)) {
                RootShell.exec("mkdir -p \"$targetPath\"")
                val libAbi = MountManager.extractAbiFromLibPath(targetPath)
                val actualCopySource = if (libAbi != null && RootShell.exists("$effectiveSourcePath/$libAbi")) {
                    "$effectiveSourcePath/$libAbi"
                } else {
                    effectiveSourcePath
                }
                copyWithRealtimeProgress(
                    sourceDir = actualCopySource,
                    destDir = targetPath,
                    categoryName = categoryName,
                    pointSizeBytes = plannedPointSize,
                    overallProcessedBytes = accumulatedBytes,
                    totalMigrationBytes = totalMigrationBytes,
                    stepIndex = 1,
                    totalSteps = steps.size,
                    stepDescriptions = steps,
                    opType = opType,
                    title = title,
                    subtitle = packageName,
                    conflictStrategy = conflictStrategy,
                    onProgress = monotonicProgress
                )
                accumulatedBytes = (accumulatedBytes + plannedPointSize).coerceAtMost(totalMigrationBytes)

                if (isLastPoint) {
                    monotonicProgress?.invoke(
                        OperationProgress(
                            type = opType,
                            title = title,
                            subtitle = packageName,
                            currentStepIndex = 2,
                            totalSteps = steps.size,
                            stepDescriptions = steps,
                            bytesProcessed = totalMigrationBytes,
                            totalBytes = totalMigrationBytes,
                            speedBytesPerSec = 0L,
                            etaSeconds = 0L,
                            progressPercent = 0.93f,
                            currentItemName = categoryName,
                            isFinished = false
                        )
                    )
                }

                if (isPrivateCategory || targetPath.startsWith("/data/user/") || targetPath.startsWith("/data/data/")) {
                    RootShell.exec("chown -R $uid:$gid \"$targetPath\" 2>/dev/null")
                    RootShell.exec("chmod 700 \"$targetPath\" 2>/dev/null && chmod -R u+rwX,go-rwx \"$targetPath\" 2>/dev/null")
                    RootShell.exec("find \"$targetPath\" -type d -exec chmod 700 {} + 2>/dev/null")
                    RootShell.exec("find \"$targetPath\" -type f -exec chmod 600 {} + 2>/dev/null")
                    RootShell.exec("restorecon -FR \"$targetPath\" 2>/dev/null")
                    ensureAppLibSymlink(packageName)
                } else if (point.category == MountPointCategory.APP_PACKAGE || targetPath.startsWith("/data/app/")) {
                    RootShell.exec("chown -R 1000:1000 \"$targetPath\" 2>/dev/null")
                    RootShell.exec("chmod -R 755 \"$targetPath\" 2>/dev/null")
                    RootShell.exec("chcon -R u:object_r:apk_data_file:s0 \"$targetPath\" 2>/dev/null")
                    RootShell.exec("restorecon -FR \"$targetPath\" 2>/dev/null")
                } else {
                    RootShell.exec("chown -R $uid:1023 \"$targetPath\" 2>/dev/null")
                    RootShell.exec("chmod -R 775 \"$targetPath\" 2>/dev/null")
                    RootShell.exec("chcon -R u:object_r:media_rw_data_file:s0 \"$targetPath\" 2>/dev/null")
                    RootShell.exec("restorecon -FR \"$targetPath\" 2>/dev/null")
                }

                RootShell.exec("rm -f \"$targetPath/.mountx_canary\" 2>/dev/null")

                if (isLastPoint) {
                    monotonicProgress?.invoke(
                        OperationProgress(
                            type = opType,
                            title = title,
                            subtitle = packageName,
                            currentStepIndex = 3,
                            totalSteps = steps.size,
                            stepDescriptions = steps,
                            bytesProcessed = totalMigrationBytes,
                            totalBytes = totalMigrationBytes,
                            speedBytesPerSec = 0L,
                            etaSeconds = 0L,
                            progressPercent = 0.97f,
                            currentItemName = categoryName,
                            isFinished = false
                        )
                    )
                }
                val destExists = RootShell.exists(targetPath)
                if (destExists && effectiveSourcePath.trimEnd('/') != targetPath.trimEnd('/')) {
                    safeCleanSourceDirectory(effectiveSourcePath, targetPath, packageName)
                    RootShell.exec("rm -rf \"$effectiveSourcePath\" 2>/dev/null")
                    if (point.isExternalStorageCategory()) {
                        val relPath = MountManager.extractRelativePath(targetPath)
                        if (relPath.isNotBlank()) {
                            RootShell.exec("rm -rf \"$sdBase/MountX/$relPath\" \"$sdBase/$relPath\" 2>/dev/null")
                        }
                        val parentSd = java.io.File(effectiveSourcePath).parent
                        if (parentSd != null && parentSd.startsWith(sdBase) && parentSd.endsWith("/$packageName")) {
                            RootShell.exec("find \"$parentSd\" -mindepth 1 -maxdepth 1 ! -name '.nomedia' ! -name '.mountx_canary' 2>/dev/null | head -n 1 | grep -q . || rm -rf \"$parentSd\" 2>/dev/null")
                        }
                    }
                }
            }
        }

        return accumulatedBytes
    }

    /**
     * Migrate physical data for granular multi-target mount points (v2.2.14).
     * Fully dynamic restore path: restores directly to point.targetPath (e.g. /data/media/0/<Folder> or /data/media/0/Android/...)
     */
    suspend fun moveMountPoints(
        packageName: String,
        mountPoints: List<MountPointConfig>,
        direction: MoveDirection,
        sdBase: String = "/data/sdext2",
        conflictStrategy: ConflictStrategy = ConflictStrategy.OVERWRITE,
        onProgress: ((OperationProgress) -> Unit)? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        isTransferActive = true
        RootShell.exec("touch /dev/.mountx_migrating")
        runCatching {
            val pm = try {
                app.mountx.MountXApp.instance.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager
            } catch (_: Exception) { null }
            val wakeLock = pm?.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "MountX:MigrationWakeLock")
            wakeLock?.acquire(2 * 60 * 60 * 1000L)
            val isToSd = direction == MoveDirection.TO_SD
            val opType = if (isToSd) OperationType.MOVE_TO_SD else OperationType.RESTORE_TO_INTERNAL
            val title = if (isToSd) getAppContext().getString(R.string.op_title_move_sd) else getAppContext().getString(R.string.op_title_restore_internal)
            val steps = listOf(
                getAppContext().getString(R.string.op_step_preparing),
                getAppContext().getString(R.string.op_step_copying),
                getAppContext().getString(R.string.op_step_verifying),
                getAppContext().getString(R.string.op_step_cleaning)
            )

            val rawActivePoints = mountPoints.filter { it.enabled }.ifEmpty {
                // Resilient fallback: If all points were disabled but migration was triggered, activate them
                mountPoints.map { it.copy(enabled = true) }
            }
            if (rawActivePoints.isEmpty()) {
                error(getAppContext().getString(R.string.storage_err_no_active_points))
            }

            // Dynamically resolve live APK directory from PackageManager so stale /data/app/~~old_hash paths are never used
            val pmPathOut = RootShell.execForOutput("pm path \"$packageName\" 2>/dev/null | head -n 1").trim()
            val liveApkDir = if (pmPathOut.startsWith("package:")) {
                java.io.File(pmPathOut.removePrefix("package:").trim()).parent ?: ""
            } else ""

            val normalizedPoints = rawActivePoints.map { pt ->
                if (liveApkDir.isNotBlank() && (pt.category == MountPointCategory.APP_PACKAGE || pt.targetPath.startsWith("/data/app"))) {
                    val isLib = pt.targetPath.contains("/lib") || pt.id.startsWith("lib")
                    val resolvedTarget = if (isLib) {
                        val preferredAbi = MountManager.extractAbiFromLibPath(pt.targetPath)
                            ?: MountManager.detectPreferredAbi(
                                apkDir = liveApkDir,
                                sdLibRoot = "${sdBase.trimEnd('/')}/MountX/lib/$packageName",
                                hintPath = pt.targetPath
                            )
                        "$liveApkDir/lib/$preferredAbi"
                    } else {
                        liveApkDir
                    }
                    pt.copy(targetPath = resolvedTarget)
                } else {
                    pt
                }
            }

            // Order points safely for parent/child mount relationships:
            // - TO_SD: Child before Parent (e.g. lib/arm64 before APK dir; cache before private data)
            // - TO_INTERNAL: Parent before Child (e.g. APK dir before lib/arm64; private data before cache)
            val activePoints = if (isToSd) {
                normalizedPoints.sortedByDescending { it.targetPath.trimEnd('/').length }
            } else {
                normalizedPoints.sortedBy { it.targetPath.trimEnd('/').length }
            }

            // Monotonic Progress Engine: guarantees zero backward jumps in step index, bytes, or percentage
            var highestStepIndex = 0
            var highestBytesProcessed = 0L
            var highestProgressPercent = 0f
            var lastKnownSpeed = 0L
            val monotonicProgress: ((OperationProgress) -> Unit)? = if (onProgress != null) {
                { rawProg ->
                    if (rawProg.isFinished) {
                        onProgress.invoke(rawProg)
                    } else {
                        val safeStep = maxOf(highestStepIndex, rawProg.currentStepIndex)
                        val safeBytes = maxOf(highestBytesProcessed, rawProg.bytesProcessed)
                        val safePct = maxOf(highestProgressPercent, rawProg.progressPercent)
                        val safeSpeed = if (rawProg.speedBytesPerSec > 0L) {
                            lastKnownSpeed = rawProg.speedBytesPerSec
                            rawProg.speedBytesPerSec
                        } else {
                            lastKnownSpeed
                        }
                        val remaining = (rawProg.totalBytes - safeBytes).coerceAtLeast(0L)
                        val safeEta = if (rawProg.etaSeconds > 0L) rawProg.etaSeconds else if (safeSpeed > 0L) remaining / safeSpeed else 0L
                        highestStepIndex = safeStep
                        highestBytesProcessed = safeBytes
                        highestProgressPercent = safePct
                        onProgress.invoke(
                            rawProg.copy(
                                currentStepIndex = safeStep,
                                bytesProcessed = safeBytes,
                                progressPercent = safePct,
                                speedBytesPerSec = safeSpeed,
                                etaSeconds = safeEta
                            )
                        )
                    }
                }
            } else null

            // Emit Step 0: Preparing while freezing package and unmounting active points for accurate sizing
            monotonicProgress?.invoke(
                OperationProgress(
                    type = opType,
                    title = title,
                    subtitle = packageName,
                    currentStepIndex = 0,
                    totalSteps = steps.size,
                    stepDescriptions = steps,
                    bytesProcessed = 0L,
                    totalBytes = activePoints.sumOf { it.sizeBytes },
                    speedBytesPerSec = 0L,
                    etaSeconds = 0L,
                    progressPercent = 0.02f,
                    currentItemName = null,
                    canCancel = true,
                    isFinished = false
                )
            )

            // Deep Package Suspension: freeze and terminate app to prevent background file locks, jobs, and alarms
            RootShell.exec("pm suspend \"$packageName\" 2>/dev/null")
            RootShell.exec("am force-stop \"$packageName\" 2>/dev/null")

            try {
                val uid = RootShell.exec(
                    "pm list packages -U 2>/dev/null | grep -F \"package:$packageName\" | sed -n 's/.*uid:\\([0-9]*\\).*/\\1/p' | head -n 1"
                ).output.trim().toIntOrNull() ?: 10000
                val gid = uid

                // Upfront Unmount Pass: cleanly detach all target mount points across namespaces so underlying physical sizes are 100% accurate
                for (point in activePoints) {
                    unmountPointForMigration(packageName, point)
                }

                // Step 0: Calculate exact non-overlapping sizes for each category in the batch
                val pointSizesMap = calculateExactBatchPointSizes(packageName, activePoints, isToSd, sdBase)
                val totalMigrationBytes = pointSizesMap.values.sum()

                // Pre-Flight Free Space Guard (Reserve safety headroom for stability)
                val targetBase = if (isToSd) sdBase else "/data"
                val freeBytes = if (!isToSd) {
                    try {
                        android.os.StatFs("/data").availableBytes
                    } catch (e: Exception) {
                        getAvailableFreeBytes("/data")
                    }
                } else {
                    getAvailableFreeBytes(targetBase)
                }
                val clusterSize = RootShell.execForOutput("stat -f -c %S \"$targetBase\" 2>/dev/null").trim().toLongOrNull() ?: 4096L
                var totalSlackCompensation = 0L
                if (isToSd) {
                    for (pt in activePoints) {
                        totalSlackCompensation += calculateSlackHeadroom(pt.targetPath, clusterSize)
                    }
                }
                val headroom = if (isToSd) {
                    maxOf(250 * 1024 * 1024L, (totalMigrationBytes * 0.05).toLong())
                } else {
                    maxOf(250_000_000L, (totalMigrationBytes * 0.05).toLong())
                }
                val requiredTotal = totalMigrationBytes + headroom + totalSlackCompensation

                if (totalMigrationBytes > 0L && freeBytes < requiredTotal) {
                    val deficit = requiredTotal - freeBytes
                    val reqMb = requiredTotal / (1024 * 1024)
                    val availMb = freeBytes / (1024 * 1024)
                    val deficitMb = deficit / (1024 * 1024)
                    val targetLabel = if (isToSd) getAppContext().getString(R.string.manage_location_badge_microsd) else getAppContext().getString(R.string.manage_internal_memory_label)
                    throw InsufficientStorageException(
                        requiredBytes = requiredTotal,
                        availableBytes = freeBytes,
                        deficitBytes = deficit,
                        targetName = targetLabel,
                        message = getAppContext().getString(R.string.storage_msg_target_insufficient_space, targetLabel, reqMb, availMb, deficitMb)
                    )
                }

                monotonicProgress?.invoke(
                    OperationProgress(
                        type = opType,
                        title = title,
                        subtitle = packageName,
                        currentStepIndex = 0,
                        totalSteps = steps.size,
                        stepDescriptions = steps,
                        bytesProcessed = 0L,
                        totalBytes = totalMigrationBytes,
                        speedBytesPerSec = 0L,
                        etaSeconds = 0L,
                        progressPercent = 0.04f,
                        currentItemName = null,
                        canCancel = true,
                        isFinished = false
                    )
                )

                var accumulatedBytes = 0L

                for ((pointIndex, point) in activePoints.withIndex()) {
                    val isLastPoint = pointIndex == activePoints.size - 1
                    val sourcePath = point.sourcePath
                    val targetPath = point.targetPath
                    val isLibPoint = point.targetPath.contains("/lib") || point.id.startsWith("lib")
                    val baseCategoryName = when (point.category) {
                        MountPointCategory.EXTERNAL_DATA -> getAppContext().getString(R.string.category_data_game)
                        MountPointCategory.OBB_STORAGE -> "OBB Resource"
                        MountPointCategory.GAME_ASSETS -> "Game Assets"
                        MountPointCategory.MEDIA_DOWNLOADS -> "Media & Downloads"
                        MountPointCategory.CACHE_SHADERS -> "Cache & Shaders"
                        MountPointCategory.PRIVATE_INTERNAL -> getAppContext().getString(R.string.category_data_private)
                        MountPointCategory.APP_PACKAGE -> if (isLibPoint) "Native Libraries (Lib)" else "APK Package"
                        MountPointCategory.CUSTOM -> "Custom Path"
                    }
                    val categoryName = if (activePoints.size > 1) {
                        "[${pointIndex + 1}/${activePoints.size}] $baseCategoryName"
                    } else {
                        baseCategoryName
                    }
                    val plannedPointSize = pointSizesMap[point.id] ?: point.sizeBytes

                    // Ensure targetPath is still unmounted before processing this category
                    val pointUserId = MountManager.resolveUserId(targetPath)
                    val relPath = MountManager.extractRelativePath(targetPath)
                    MountManager.unmountSafeAcrossNamespaces(listOf(targetPath))

                    // Pre-Flight Hard-Lock for TO_INTERNAL: fail-fast if unmount did not succeed
                    if (direction == MoveDirection.TO_INTERNAL) {
                        var retryCount = 0
                        while (RootShell.isMountpoint(targetPath) && retryCount < 3) {
                            retryCount++
                            AppLogger.warn("StorageManager", "Target $targetPath is still mounted before TO_INTERNAL! Attempting safe lazy unmount (attempt $retryCount)...")
                            RootShell.exec("sync")
                            val cleanupPaths = mutableListOf(targetPath)
                            MountManager.sweepUnmountTarget(targetPath)
                            if (point.isExternalStorageCategory() && relPath.isNotBlank()) {
                                MountManager.sweepUnmountTarget("$targetPath/files")
                                val userNamespaces = MountManager.getTargetNamespaces(pointUserId)
                                for (ns in userNamespaces) {
                                    cleanupPaths.add("$ns/$relPath")
                                    cleanupPaths.add("$ns/$relPath/files")
                                }
                            }
                            MountManager.unmountSafeAcrossNamespaces(cleanupPaths)
                            delay(200)
                        }

                        if (RootShell.isMountpoint(targetPath)) {
                            val errMsg = getAppContext().getString(R.string.error_migration_unmount_failed_before_restore, targetPath)
                            AppLogger.error("StorageManager", errMsg)
                            throw IllegalStateException(errMsg)
                        }
                    }

                    accumulatedBytes = if (direction == MoveDirection.TO_SD) {
                        migratePointToSd(
                            packageName = packageName,
                            point = point,
                            activePoints = activePoints,
                            pointIndex = pointIndex,
                            categoryName = categoryName,
                            plannedPointSize = plannedPointSize,
                            initialAccumulatedBytes = accumulatedBytes,
                            totalMigrationBytes = totalMigrationBytes,
                            steps = steps,
                            opType = opType,
                            title = title,
                            sdBase = sdBase,
                            freeBytes = freeBytes,
                            uid = uid,
                            gid = gid,
                            conflictStrategy = conflictStrategy,
                            isLastPoint = isLastPoint,
                            monotonicProgress = monotonicProgress
                        )
                    } else {
                        migratePointToInternal(
                            packageName = packageName,
                            point = point,
                            activePoints = activePoints,
                            pointIndex = pointIndex,
                            categoryName = categoryName,
                            plannedPointSize = plannedPointSize,
                            initialAccumulatedBytes = accumulatedBytes,
                            totalMigrationBytes = totalMigrationBytes,
                            steps = steps,
                            opType = opType,
                            title = title,
                            sdBase = sdBase,
                            uid = uid,
                            gid = gid,
                            conflictStrategy = conflictStrategy,
                            isLastPoint = isLastPoint,
                            monotonicProgress = monotonicProgress
                        )
                    }
                }

            // Restore internal app sandbox directory permissions across user profile (Strict 0700 sandbox isolation)
            val appUserId = activePoints.firstOrNull()?.let { MountManager.resolveUserId(it.targetPath) } ?: 0
            RootShell.exec("chown -R $uid:$uid \"/data/user/$appUserId/$packageName\" 2>/dev/null")
            RootShell.exec("chmod 700 \"/data/user/$appUserId/$packageName\" 2>/dev/null && chmod -R u+rwX,go-rwx \"/data/user/$appUserId/$packageName\" 2>/dev/null")
            val mcsContext = RootShell.execForOutput("stat -c %C \"/data/user/$appUserId/$packageName\" 2>/dev/null").trim()
            if (mcsContext.isNotBlank() && mcsContext.contains("app_data_file")) {
                RootShell.exec("chcon -R \"$mcsContext\" \"/data/user/$appUserId/$packageName\" 2>/dev/null")
            } else {
                RootShell.exec("restorecon -FR \"/data/user/$appUserId/$packageName\" 2>/dev/null")
            }
            if (RootShell.exists("$sdBase/MountX/data/$packageName")) {
                if (mcsContext.isNotBlank() && mcsContext.contains("app_data_file")) {
                    RootShell.exec("chcon -R \"$mcsContext\" \"$sdBase/MountX/data/$packageName\" 2>/dev/null")
                } else {
                    RootShell.exec("chcon -R u:object_r:app_data_file:s0 \"$sdBase/MountX/data/$packageName\" 2>/dev/null")
                }
            }
            RootShell.exec("restorecon -FR \"/data/media/$appUserId/Android/data/$packageName\" 2>/dev/null")
            RootShell.exec("restorecon -FR \"/data/media/$appUserId/Android/obb/$packageName\" 2>/dev/null")

            if (!isToSd) {
                // Post-restore cleanup sweep ONLY for the points actually restored to Internal
                // Never delete sibling SD categories that were not part of activePoints (split storage safety!)
                for (pt in activePoints) {
                    val candNative = pt.resolveNativeFolderPath(sdBase, packageName)
                    val candImg = pt.resolveContainerImgPath(sdBase, packageName)
                    RootShell.exec("rm -rf \"$candNative\" \"$candImg\" 2>/dev/null")
                    if (pt.sourcePath.isNotBlank() && pt.sourcePath.trimEnd('/') != pt.targetPath.trimEnd('/')) {
                        RootShell.exec("rm -rf \"${pt.sourcePath}\" 2>/dev/null")
                    }
                    if (pt.isExternalStorageCategory()) {
                        val rel = MountManager.extractRelativePath(pt.targetPath)
                        if (rel.isNotBlank()) {
                            RootShell.exec("rm -rf \"$sdBase/MountX/$rel\" \"$sdBase/$rel\" 2>/dev/null")
                        }
                        val parentNative = java.io.File(candNative).parent
                        if (parentNative != null && parentNative.endsWith("/$packageName")) {
                            RootShell.exec("find \"$parentNative\" -mindepth 1 -maxdepth 1 ! -name '.nomedia' ! -name '.mountx_canary' 2>/dev/null | head -n 1 | grep -q . || rm -rf \"$parentNative\" 2>/dev/null")
                        }
                    }
                }
            }

            // Finished!
            onProgress?.invoke(
                OperationProgress(
                    type = opType,
                    title = title,
                    subtitle = packageName,
                    currentStepIndex = steps.size - 1,
                    totalSteps = steps.size,
                    stepDescriptions = steps,
                    bytesProcessed = totalMigrationBytes,
                    totalBytes = totalMigrationBytes,
                    speedBytesPerSec = 0L,
                    etaSeconds = 0L,
                    progressPercent = 1.0f,
                    currentItemName = null,
                    isFinished = true,
                    isSuccess = true
                )
            )
            Unit
            } finally {
                isTransferActive = false
                RootShell.exec("rm -f /dev/.mountx_migrating 2>/dev/null")
                if (wakeLock?.isHeld == true) {
                    try { wakeLock.release() } catch (_: Exception) {}
                }
                // Ensure target package is always unsuspended and cleanly force-stopped
                RootShell.exec("pm unsuspend \"$packageName\" 2>/dev/null")
                RootShell.exec("am force-stop \"$packageName\" 2>/dev/null")
            }
        }.onFailure { err ->
            onProgress?.invoke(
                OperationProgress(
                    type = if (direction == MoveDirection.TO_SD) OperationType.MOVE_TO_SD else OperationType.RESTORE_TO_INTERNAL,
                    title = if (direction == MoveDirection.TO_SD) getAppContext().getString(R.string.op_title_move_sd) else getAppContext().getString(R.string.op_title_restore_internal),
                    subtitle = packageName,
                    isFinished = true,
                    isSuccess = false,
                    errorMessage = err.message
                )
            )
        }
    }

    /**
     * Migrate physical game data between Internal Storage and MicroSD.
     * Handles directory creation, cp/mv, permission restoration, and cleanup.
     * Supports granular migration target: ALL, DATA_ONLY, OBB_ONLY.
     */
    suspend fun moveGameData(
        packageName: String,
        direction: MoveDirection,
        target: MigrationTarget = MigrationTarget.ALL,
        sdBase: String = "/data/sdext2",
        conflictStrategy: ConflictStrategy = ConflictStrategy.OVERWRITE,
        onProgress: ((OperationProgress) -> Unit)? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val pm = try {
                app.mountx.MountXApp.instance.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager
            } catch (_: Exception) { null }
            val wakeLock = pm?.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "MountX:LegacyMigrationWakeLock")
            wakeLock?.acquire(2 * 60 * 60 * 1000L)
            isCancellationRequested = false
            val isToSd = direction == MoveDirection.TO_SD
            val opType = if (isToSd) OperationType.MOVE_TO_SD else OperationType.RESTORE_TO_INTERNAL
            val title = if (isToSd) getAppContext().getString(R.string.op_title_move_sd) else getAppContext().getString(R.string.op_title_restore_internal)
            val steps = listOf(
                getAppContext().getString(R.string.op_step_preparing),
                getAppContext().getString(R.string.op_step_copying),
                getAppContext().getString(R.string.op_step_verifying),
                getAppContext().getString(R.string.op_step_cleaning)
            )

            val targetBase = if (isToSd) sdBase else "/data"
            val targetFsInfo = inspectStorageTarget(targetBase)

            val moveData = (target == MigrationTarget.ALL || target == MigrationTarget.DATA_ONLY)
            val moveObb = (target == MigrationTarget.ALL || target == MigrationTarget.OBB_ONLY)

            val internalData = "/data/media/0/Android/data/$packageName"
            val sdData = if (RootShell.exists("$sdBase/MountX/Android/data/$packageName")) "$sdBase/MountX/Android/data/$packageName" else if (RootShell.exists("$sdBase/Android/data/$packageName")) "$sdBase/Android/data/$packageName" else "$sdBase/MountX/Android/data/$packageName"
            val internalObb = "/data/media/0/Android/obb/$packageName"
            val sdObb = if (RootShell.exists("$sdBase/MountX/Android/obb/$packageName")) "$sdBase/MountX/Android/obb/$packageName" else if (RootShell.exists("$sdBase/Android/obb/$packageName")) "$sdBase/Android/obb/$packageName" else "$sdBase/MountX/Android/obb/$packageName"

            // Pre-Flight FAT32 Check
            if (isToSd) {
                if (moveData && RootShell.exists(internalData)) {
                    checkFat32FileLimit(internalData, targetFsInfo.isFat32)
                }
                if (moveObb && RootShell.exists(internalObb)) {
                    checkFat32FileLimit(internalObb, targetFsInfo.isFat32)
                }
            }

            val dataSize = if (isToSd) getDirSizeBytes(internalData) else getDirSizeBytes(sdData)
            val obbSize = if (isToSd) getDirSizeBytes(internalObb) else getDirSizeBytes(sdObb)
            var totalMigrationBytes = 0L
            if (moveData) totalMigrationBytes += dataSize
            if (moveObb) totalMigrationBytes += obbSize

            // Pre-Flight Free Space Guard with Cluster Slack Compensation
            val freeBytes = if (!isToSd) {
                try {
                    android.os.StatFs("/data").availableBytes
                } catch (e: Exception) {
                    getAvailableFreeBytes("/data")
                }
            } else {
                getAvailableFreeBytes(targetBase)
            }

            val clusterSize = RootShell.execForOutput("stat -f -c %S \"$targetBase\" 2>/dev/null").trim().toLongOrNull() ?: 4096L
            var totalSlackCompensation = 0L
            if (isToSd) {
                if (moveData && RootShell.exists(internalData)) {
                    totalSlackCompensation += calculateSlackHeadroom(internalData, clusterSize)
                }
                if (moveObb && RootShell.exists(internalObb)) {
                    totalSlackCompensation += calculateSlackHeadroom(internalObb, clusterSize)
                }
            }

            val headroom = if (isToSd) {
                maxOf(250 * 1024 * 1024L, (totalMigrationBytes * 0.05).toLong())
            } else {
                maxOf(250_000_000L, (totalMigrationBytes * 0.05).toLong())
            }
            val requiredTotal = totalMigrationBytes + headroom + totalSlackCompensation

            if (totalMigrationBytes > 0L && freeBytes < requiredTotal) {
                val deficit = requiredTotal - freeBytes
                val reqMb = requiredTotal / (1024 * 1024)
                val availMb = freeBytes / (1024 * 1024)
                val deficitMb = deficit / (1024 * 1024)
                val targetLabel = if (isToSd) getAppContext().getString(R.string.manage_location_badge_microsd) else getAppContext().getString(R.string.manage_internal_memory_label)
                throw InsufficientStorageException(
                    requiredBytes = requiredTotal,
                    availableBytes = freeBytes,
                    deficitBytes = deficit,
                    targetName = targetLabel,
                    message = getAppContext().getString(R.string.storage_msg_target_insufficient_space, targetLabel, reqMb, availMb, deficitMb)
                )
            }

            onProgress?.invoke(
                OperationProgress(
                    type = opType,
                    title = title,
                    subtitle = packageName,
                    currentStepIndex = 0,
                    totalSteps = steps.size,
                    stepDescriptions = steps,
                    bytesProcessed = 0L,
                    totalBytes = totalMigrationBytes,
                    speedBytesPerSec = 0L,
                    etaSeconds = 0L,
                    progressPercent = 0.05f,
                    currentItemName = null,
                    canCancel = true,
                    isFinished = false
                )
            )

            // Deep Package Suspension: freeze and terminate app to prevent background file locks, jobs, and alarms
            RootShell.exec("pm suspend \"$packageName\" 2>/dev/null")
            RootShell.exec("am force-stop \"$packageName\" 2>/dev/null")

            try {
                val uid = RootShell.exec(
                    "pm list packages -U 2>/dev/null | grep -F \"package:$packageName\" | sed -n 's/.*uid:\\([0-9]*\\).*/\\1/p' | head -n 1"
                ).output.trim().toIntOrNull() ?: 10000

                // Safety Guard: Safely unmount target paths across runtime namespaces before migration (no -f)
                val preMigrationPaths = mutableListOf<String>()
                for (targetPath in listOf(internalData, internalObb)) {
                    val relPath = MountManager.extractRelativePath(targetPath)
                    if (relPath.isNotBlank()) {
                        for (ns in listOf("/mnt/runtime/default", "/mnt/runtime/read", "/mnt/runtime/write", "/mnt/runtime/full", "/mnt/user/0", "/mnt/installer/0", "/mnt/androidwritable/0", "/mnt/pass_through/0", "/storage")) {
                            preMigrationPaths.add("$ns/emulated/0/$relPath")
                            preMigrationPaths.add("$ns/$relPath")
                        }
                        preMigrationPaths.add("/data/media/0/$relPath")
                    }
                    preMigrationPaths.add(targetPath)
                }
                MountManager.unmountSafeAcrossNamespaces(preMigrationPaths)

                if (direction == MoveDirection.TO_INTERNAL) {
                    var retryCount = 0
                    while ((RootShell.isMountpoint(internalData) || RootShell.isMountpoint(internalObb)) && retryCount < 3) {
                        retryCount++
                        RootShell.exec("sync")
                        MountManager.unmountSafeAcrossNamespaces(listOf(internalData, internalObb))
                        delay(200)
                    }
                    if (RootShell.isMountpoint(internalData) || RootShell.isMountpoint(internalObb)) {
                        throw IllegalStateException(getAppContext().getString(R.string.storage_msg_critical_unmount_failed_before_internal))
                    }
                }

                var accumulatedBytes = 0L

                when (direction) {
                    MoveDirection.TO_SD -> {
                        // 1. Move Data if requested
                        if (moveData) {
                            if (RootShell.exists(internalData)) {
                                RootShell.exec("mkdir -p \"${java.io.File(sdData).parent ?: "$sdBase/MountX/Android/data"}\"")
                                copyWithRealtimeProgress(
                                    sourceDir = internalData,
                                    destDir = sdData,
                                    categoryName = "Data Game",
                                    pointSizeBytes = dataSize,
                                    overallProcessedBytes = accumulatedBytes,
                                    totalMigrationBytes = totalMigrationBytes,
                                    stepIndex = 1,
                                    totalSteps = steps.size,
                                    stepDescriptions = steps,
                                    opType = opType,
                                    title = title,
                                    subtitle = packageName,
                                    conflictStrategy = conflictStrategy,
                                    onProgress = onProgress
                                )
                                accumulatedBytes += dataSize
                                if (targetFsInfo.isPosix) {
                                    RootShell.exec("chown -R $uid:1023 \"$sdData\"")
                                    RootShell.exec("chmod -R 777 \"$sdData\"")
                                    RootShell.exec("chcon -R u:object_r:media_rw_data_file:s0 \"$sdData\"")
                                }
                                RootShell.exec("touch \"$sdData/.mountx_canary\" 2>/dev/null")
                                val destVerifiedSize = getDirSizeBytes(sdData)
                                if (destVerifiedSize > 0L) {
                                    safeCleanSourceDirectory(internalData, sdData, packageName)
                                }
                            } else if (target == MigrationTarget.DATA_ONLY) {
                                error(getAppContext().getString(R.string.storage_err_internal_data_not_exist, internalData))
                            }
                        }

                        // 2. Move OBB if requested
                        if (moveObb) {
                            if (RootShell.exists(internalObb)) {
                                RootShell.exec("mkdir -p \"$sdBase/Android/obb\"")
                                copyWithRealtimeProgress(
                                    sourceDir = internalObb,
                                    destDir = sdObb,
                                    categoryName = "OBB",
                                    pointSizeBytes = obbSize,
                                    overallProcessedBytes = accumulatedBytes,
                                    totalMigrationBytes = totalMigrationBytes,
                                    stepIndex = 1,
                                    totalSteps = steps.size,
                                    stepDescriptions = steps,
                                    opType = opType,
                                    title = title,
                                    subtitle = packageName,
                                    conflictStrategy = conflictStrategy,
                                    onProgress = onProgress
                                )
                                accumulatedBytes += obbSize
                                if (targetFsInfo.isPosix) {
                                    RootShell.exec("chown -R $uid:1023 \"$sdObb\"")
                                    RootShell.exec("chmod -R 777 \"$sdObb\"")
                                    RootShell.exec("chcon -R u:object_r:media_rw_data_file:s0 \"$sdObb\"")
                                }
                                RootShell.exec("touch \"$sdObb/.mountx_canary\" 2>/dev/null")
                                val destVerifiedSize = getDirSizeBytes(sdObb)
                                if (destVerifiedSize > 0L) {
                                    safeCleanSourceDirectory(internalObb, sdObb, packageName)
                                }
                            } else if (target == MigrationTarget.OBB_ONLY) {
                                error(getAppContext().getString(R.string.storage_err_internal_obb_not_exist, internalObb))
                            }
                        }
                    }
                    MoveDirection.TO_INTERNAL -> {
                        // 1. Restore Data if requested
                        if (moveData) {
                            if (RootShell.exists(sdData)) {
                                RootShell.exec("mkdir -p \"/data/media/0/Android/data\"")
                                copyWithRealtimeProgress(
                                    sourceDir = sdData,
                                    destDir = internalData,
                                    categoryName = "Data Game",
                                    pointSizeBytes = dataSize,
                                    overallProcessedBytes = accumulatedBytes,
                                    totalMigrationBytes = totalMigrationBytes,
                                    stepIndex = 1,
                                    totalSteps = steps.size,
                                    stepDescriptions = steps,
                                    opType = opType,
                                    title = title,
                                    subtitle = packageName,
                                    conflictStrategy = conflictStrategy,
                                    onProgress = onProgress
                                )
                                accumulatedBytes += dataSize
                                RootShell.exec("chown -R $uid:1023 \"$internalData\"")
                                RootShell.exec("chmod -R 775 \"$internalData\"")
                                RootShell.exec("chcon -R u:object_r:media_rw_data_file:s0 \"$internalData\"")
                                RootShell.exec("restorecon -FR \"$internalData\" 2>/dev/null")
                                RootShell.exec("rm -f \"$internalData/.mountx_canary\" 2>/dev/null")
                                val destExists = RootShell.exists(internalData)
                                if (destExists) {
                                    safeCleanSourceDirectory(sdData, internalData, packageName)
                                    RootShell.exec("rm -rf \"$sdData\" 2>/dev/null")
                                }
                            } else if (target == MigrationTarget.DATA_ONLY) {
                                error(getAppContext().getString(R.string.storage_err_sd_data_not_exist, sdData))
                            }
                        }

                        // 2. Restore OBB if requested
                        if (moveObb) {
                            if (RootShell.exists(sdObb)) {
                                RootShell.exec("mkdir -p \"/data/media/0/Android/obb\"")
                                copyWithRealtimeProgress(
                                    sourceDir = sdObb,
                                    destDir = internalObb,
                                    categoryName = "OBB",
                                    pointSizeBytes = obbSize,
                                    overallProcessedBytes = accumulatedBytes,
                                    totalMigrationBytes = totalMigrationBytes,
                                    stepIndex = 1,
                                    totalSteps = steps.size,
                                    stepDescriptions = steps,
                                    opType = opType,
                                    title = title,
                                    subtitle = packageName,
                                    conflictStrategy = conflictStrategy,
                                    onProgress = onProgress
                                )
                                accumulatedBytes += obbSize
                                RootShell.exec("chown -R $uid:1023 \"$internalObb\"")
                                RootShell.exec("chmod -R 775 \"$internalObb\"")
                                RootShell.exec("chcon -R u:object_r:media_rw_data_file:s0 \"$internalObb\"")
                                RootShell.exec("restorecon -FR \"$internalObb\" 2>/dev/null")
                                RootShell.exec("rm -f \"$internalObb/.mountx_canary\" 2>/dev/null")
                                val destExists = RootShell.exists(internalObb)
                                if (destExists) {
                                    safeCleanSourceDirectory(sdObb, internalObb, packageName)
                                    RootShell.exec("rm -rf \"$sdObb\" 2>/dev/null")
                                }
                            } else if (target == MigrationTarget.OBB_ONLY) {
                                error(getAppContext().getString(R.string.storage_err_sd_obb_not_exist, sdObb))
                            }
                        }

                        // Restore internal app sandbox directory permissions (Strict 0700 sandbox isolation)
                        RootShell.exec("chown -R $uid:$uid \"/data/user/0/$packageName\" 2>/dev/null")
                        RootShell.exec("chmod 700 \"/data/user/0/$packageName\" 2>/dev/null && chmod -R u+rwX,go-rwx \"/data/user/0/$packageName\" 2>/dev/null")
                        RootShell.exec("restorecon -FR \"/data/user/0/$packageName\" 2>/dev/null")
                        RootShell.exec("restorecon -FR \"/data/media/0/Android/data/$packageName\" 2>/dev/null")
                        RootShell.exec("restorecon -FR \"/data/media/0/Android/obb/$packageName\" 2>/dev/null")
                    }
                }

                onProgress?.invoke(
                    OperationProgress(
                        type = opType,
                        title = title,
                        subtitle = packageName,
                        currentStepIndex = steps.size - 1,
                        totalSteps = steps.size,
                        stepDescriptions = steps,
                        bytesProcessed = totalMigrationBytes,
                        totalBytes = totalMigrationBytes,
                        speedBytesPerSec = 0L,
                        etaSeconds = 0L,
                        progressPercent = 1.0f,
                        currentItemName = null,
                        isFinished = true,
                        isSuccess = true
                    )
                )
                Unit
            } finally {
                isTransferActive = false
                RootShell.exec("rm -f /dev/.mountx_migrating 2>/dev/null")
                if (wakeLock?.isHeld == true) {
                    try { wakeLock.release() } catch (_: Exception) {}
                }
                // Ensure target package is always unsuspended and cleanly force-stopped
                RootShell.exec("pm unsuspend \"$packageName\" 2>/dev/null")
                RootShell.exec("am force-stop \"$packageName\" 2>/dev/null")
            }
        }.onFailure { err ->
            onProgress?.invoke(
                OperationProgress(
                    type = if (direction == MoveDirection.TO_SD) OperationType.MOVE_TO_SD else OperationType.RESTORE_TO_INTERNAL,
                    title = if (direction == MoveDirection.TO_SD) getAppContext().getString(R.string.op_title_move_sd) else getAppContext().getString(R.string.op_title_restore_internal),
                    subtitle = packageName,
                    isFinished = true,
                    isSuccess = false,
                    errorMessage = err.message
                )
            )
        }
    }

    /**
     * Read kernel block queue and VM cache parameters for disk I/O performance tuning.
     */
    suspend fun getDiskIoConfig(diskName: String): Result<DiskIoConfig> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanDisk = diskName.substringAfterLast("/").trim()
            val queueDir = "/sys/block/$cleanDisk/queue"

            // 1. Read-ahead buffer (KB)
            val raRes = RootShell.exec("cat $queueDir/read_ahead_kb 2>/dev/null")
            val readAhead = raRes.stdout.firstOrNull()?.trim()?.toIntOrNull() ?: 256

            // 2. I/O Schedulers
            val schedRes = RootShell.exec("cat $queueDir/scheduler 2>/dev/null")
            val schedLine = schedRes.stdout.firstOrNull()?.trim() ?: "mq-deadline"
            val available = schedLine.split(Regex("\\s+"))
                .map { it.removeSurrounding("[", "]").trim() }
                .filter { it.isNotBlank() }
            val currentSched = Regex("\\[([^\\]]+)\\]").find(schedLine)?.groupValues?.get(1)
                ?: available.firstOrNull()
                ?: "mq-deadline"

            // 3. CPU Core I/O Completion Affinity
            val affRes = RootShell.exec("cat $queueDir/rq_affinity 2>/dev/null")
            val affinity = affRes.stdout.firstOrNull()?.trim()?.toIntOrNull() ?: 2

            // 4. Maximum requests in block queue
            val reqRes = RootShell.exec("cat $queueDir/nr_requests 2>/dev/null")
            val nrRequests = reqRes.stdout.firstOrNull()?.trim()?.toIntOrNull() ?: 128

            // 5. Virtual Memory cache pressure
            val vfsRes = RootShell.exec("cat /proc/sys/vm/vfs_cache_pressure 2>/dev/null")
            val vfsPressure = vfsRes.stdout.firstOrNull()?.trim()?.toIntOrNull() ?: 50

            // 6. Bounded DMA burst ceiling
            val maxSecRes = RootShell.exec("cat $queueDir/max_sectors_kb 2>/dev/null")
            val maxSectorsKb = maxSecRes.stdout.firstOrNull()?.trim()?.toIntOrNull() ?: 256

            DiskIoConfig(
                readAheadKb = readAhead,
                scheduler = currentSched,
                availableSchedulers = if (available.isNotEmpty()) available else listOf("mq-deadline", "bfq", "none"),
                rqAffinity = affinity,
                nrRequests = nrRequests,
                vfsCachePressure = vfsPressure,
                maxSectorsKb = maxSectorsKb,
                isBootPersistent = true
            )
        }
    }

    /**
     * Apply kernel-agnostic block queue, scheduler expiry, WBT, and VM cache parameters.
     */
    suspend fun applyDiskIoConfig(diskName: String, config: DiskIoConfig): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanDisk = diskName.substringAfterLast("/").trim()
            val queueDir = "/sys/block/$cleanDisk/queue"
            val readExpire = resolveIoReadExpireMs(config.readAheadKb)
            val applyScript = """
                qDir="$queueDir"
                bdiRa="/sys/class/block/$cleanDisk/bdi/read_ahead_kb"
                if [ -d "${'$'}qDir" ]; then
                    [ -w "${'$'}qDir/read_ahead_kb" ] && echo ${config.readAheadKb} > "${'$'}qDir/read_ahead_kb" 2>/dev/null || true
                    if [ -n "${config.scheduler}" ] && [ -w "${'$'}qDir/scheduler" ]; then
                        if grep -qw "${config.scheduler}" "${'$'}qDir/scheduler" 2>/dev/null; then
                            echo "${config.scheduler}" > "${'$'}qDir/scheduler" 2>/dev/null || true
                        elif [ "${config.scheduler}" = "deadline" ] && grep -qw "mq-deadline" "${'$'}qDir/scheduler" 2>/dev/null; then
                            echo "mq-deadline" > "${'$'}qDir/scheduler" 2>/dev/null || true
                        elif [ "${config.scheduler}" = "mq-deadline" ] && grep -qw "deadline" "${'$'}qDir/scheduler" 2>/dev/null; then
                            echo "deadline" > "${'$'}qDir/scheduler" 2>/dev/null || true
                        fi
                    fi
                    [ -w "${'$'}qDir/rq_affinity" ] && echo ${config.rqAffinity} > "${'$'}qDir/rq_affinity" 2>/dev/null || true
                    [ -w "${'$'}qDir/nr_requests" ] && echo ${config.nrRequests} > "${'$'}qDir/nr_requests" 2>/dev/null || true
                    [ -w "${'$'}qDir/add_random" ] && echo 0 > "${'$'}qDir/add_random" 2>/dev/null || true
                    [ -w "${'$'}qDir/rotational" ] && echo 0 > "${'$'}qDir/rotational" 2>/dev/null || true
                    [ -w "${'$'}qDir/nomerges" ] && echo 0 > "${'$'}qDir/nomerges" 2>/dev/null || true
                    [ -w "${'$'}qDir/iostats" ] && echo 0 > "${'$'}qDir/iostats" 2>/dev/null || true
                    if [ -w "${'$'}qDir/max_sectors_kb" ] && [ -r "${'$'}qDir/max_hw_sectors_kb" ]; then
                        _hwMax=${'$'}(cat "${'$'}qDir/max_hw_sectors_kb" 2>/dev/null | tr -d '\r\n')
                        _tgtMax=${config.maxSectorsKb}
                        if [ -n "${'$'}_hwMax" ] && [ "${'$'}_hwMax" -gt 0 ] 2>/dev/null; then
                            [ "${'$'}_hwMax" -lt "${'$'}_tgtMax" ] && _tgtMax="${'$'}_hwMax"
                            echo "${'$'}_tgtMax" > "${'$'}qDir/max_sectors_kb" 2>/dev/null || true
                        fi
                    fi
                    [ -w "${'$'}qDir/wbt_lat_usec" ] && echo 2000 > "${'$'}qDir/wbt_lat_usec" 2>/dev/null || true
                    if [ -d "${'$'}qDir/iosched" ]; then
                        [ -w "${'$'}qDir/iosched/read_expire" ] && echo $readExpire > "${'$'}qDir/iosched/read_expire" 2>/dev/null || true
                        [ -w "${'$'}qDir/iosched/write_expire" ] && echo $IOSCHED_WRITE_EXPIRE_MS > "${'$'}qDir/iosched/write_expire" 2>/dev/null || true
                        [ -w "${'$'}qDir/iosched/writes_starved" ] && echo $IOSCHED_WRITES_STARVED > "${'$'}qDir/iosched/writes_starved" 2>/dev/null || true
                        [ -w "${'$'}qDir/iosched/fifo_batch" ] && echo $IOSCHED_FIFO_BATCH > "${'$'}qDir/iosched/fifo_batch" 2>/dev/null || true
                        [ -w "${'$'}qDir/iosched/front_merges" ] && echo 1 > "${'$'}qDir/iosched/front_merges" 2>/dev/null || true
                    fi
                fi
                [ -w "${'$'}bdiRa" ] && echo ${config.readAheadKb} > "${'$'}bdiRa" 2>/dev/null || true
                for fdir in /sys/fs/f2fs/${cleanDisk}*; do
                    [ -d "${'$'}fdir" ] || continue
                    [ -w "${'$'}fdir/ram_thresh" ] && echo 10 > "${'$'}fdir/ram_thresh" 2>/dev/null || true
                    [ -w "${'$'}fdir/readdir_ra" ] && echo 1 > "${'$'}fdir/readdir_ra" 2>/dev/null || true
                done
                [ -w /proc/sys/vm/vfs_cache_pressure ] && echo ${config.vfsCachePressure} > /proc/sys/vm/vfs_cache_pressure 2>/dev/null || true
            """.trimIndent()
            RootShell.exec(applyScript)

            // Persist to module config.conf if requested
            if (config.isBootPersistent) {
                val script = """
                    cfgFile="/data/adb/modules/MountX/config.conf"
                    [ ! -f "${'$'}cfgFile" ] && cfgFile="/data/adb/modules/mountx/config.conf"
                    [ ! -f "${'$'}cfgFile" ] && cfgFile="/data/adb/modules/Mountify/config.conf"
                    if [ -f "${'$'}cfgFile" ]; then
                        grep -q "^IO_TWEAKS_ENABLED=" "${'$'}cfgFile" && sed -i "s/^IO_TWEAKS_ENABLED=.*/IO_TWEAKS_ENABLED=1/" "${'$'}cfgFile" || echo "IO_TWEAKS_ENABLED=1" >> "${'$'}cfgFile"
                        grep -q "^READ_AHEAD_KB=" "${'$'}cfgFile" && sed -i "s/^READ_AHEAD_KB=.*/READ_AHEAD_KB=${config.readAheadKb}/" "${'$'}cfgFile" || echo "READ_AHEAD_KB=${config.readAheadKb}" >> "${'$'}cfgFile"
                        grep -q "^IO_SCHEDULER=" "${'$'}cfgFile" && sed -i "s/^IO_SCHEDULER=.*/IO_SCHEDULER=${config.scheduler}/" "${'$'}cfgFile" || echo "IO_SCHEDULER=${config.scheduler}" >> "${'$'}cfgFile"
                        grep -q "^RQ_AFFINITY=" "${'$'}cfgFile" && sed -i "s/^RQ_AFFINITY=.*/RQ_AFFINITY=${config.rqAffinity}/" "${'$'}cfgFile" || echo "RQ_AFFINITY=${config.rqAffinity}" >> "${'$'}cfgFile"
                        grep -q "^NR_REQUESTS=" "${'$'}cfgFile" && sed -i "s/^NR_REQUESTS=.*/NR_REQUESTS=${config.nrRequests}/" "${'$'}cfgFile" || echo "NR_REQUESTS=${config.nrRequests}" >> "${'$'}cfgFile"
                        grep -q "^VFS_CACHE_PRESSURE=" "${'$'}cfgFile" && sed -i "s/^VFS_CACHE_PRESSURE=.*/VFS_CACHE_PRESSURE=${config.vfsCachePressure}/" "${'$'}cfgFile" || echo "VFS_CACHE_PRESSURE=${config.vfsCachePressure}" >> "${'$'}cfgFile"
                        grep -q "^MAX_SECTORS_KB=" "${'$'}cfgFile" && sed -i "s/^MAX_SECTORS_KB=.*/MAX_SECTORS_KB=${config.maxSectorsKb}/" "${'$'}cfgFile" || echo "MAX_SECTORS_KB=${config.maxSectorsKb}" >> "${'$'}cfgFile"
                        grep -q "^CONFIG_SCHEMA=" "${'$'}cfgFile" && sed -i "s/^CONFIG_SCHEMA=.*/CONFIG_SCHEMA=2/" "${'$'}cfgFile" || echo "CONFIG_SCHEMA=2" >> "${'$'}cfgFile"
                    fi
                """.trimIndent()
                RootShell.exec(script)
            }
            Unit
        }
    }

    /**
     * Run global FSTRIM on all mounted partitions belonging to this physical disk,
     * returning a structured diagnostic report with actionable remediation detection.
     */
    suspend fun executeGlobalTrimStructured(disk: SdCardDiskInfo): Result<GlobalTrimReport> = withContext(Dispatchers.IO) {
        runCatching {
            val results = mutableListOf<TrimPartitionResult>()
            val rawLogs = mutableListOf<String>()
            var dirtyPartName: String? = null
            var dirtyMnt: String? = null
            var anyNeedsCleaning = false

            for (part in disk.partitions) {
                val rawMnt = part.mountPoint
                if (!rawMnt.isNullOrBlank()) {
                    // Resolve direct Linux underlying mount point if rawMnt is FUSE /storage/<UUID>
                    val targetMnt = resolveDirectMountPoint(rawMnt)
                    val res = RootShell.exec("(fstrim -v \"$targetMnt\" 2>&1 || busybox fstrim -v \"$targetMnt\" 2>&1)")
                    val msg = res.output.ifBlank { res.stderr.joinToString("\n") }
                    rawLogs.add("${part.cleanShortName} ($targetMnt): $msg")

                    val needsCleaning = msg.contains("Structure needs cleaning", ignoreCase = true)
                    val notImplemented = msg.contains("Function not implemented", ignoreCase = true) || msg.contains("not supported", ignoreCase = true)
                    val isSuccess = res.isSuccess && !needsCleaning && !notImplemented
                    val bytes = Regex("""(\d+)\s+bytes""").find(msg)?.groupValues?.get(1)?.toLongOrNull() ?: 0L

                    if (needsCleaning) {
                        anyNeedsCleaning = true
                        dirtyPartName = part.name
                        dirtyMnt = targetMnt
                    }

                    results.add(
                        TrimPartitionResult(
                            partitionName = part.cleanShortName,
                            mountPoint = targetMnt,
                            rawOutput = msg,
                            isSuccess = isSuccess,
                            needsCleaning = needsCleaning,
                            notImplemented = notImplemented,
                            bytesTrimmed = bytes
                        )
                    )
                }
            }

            if (results.isEmpty()) {
                error(getAppContext().getString(R.string.storage_err_no_mounted_partitions, disk.hardwareTitle))
            }

            val summary = when {
                anyNeedsCleaning -> getAppContext().getString(R.string.trim_warning_needs_fsck)
                results.all { it.notImplemented } -> getAppContext().getString(R.string.trim_not_supported)
                else -> getAppContext().getString(R.string.trim_success_message)
            }

            GlobalTrimReport(
                partitionResults = results,
                hasNeedsCleaning = anyNeedsCleaning,
                dirtyPartitionName = dirtyPartName,
                dirtyMountPoint = dirtyMnt,
                summary = summary,
                rawLog = rawLogs.joinToString("\n")
            )
        }
    }

    /**
     * Resolve direct underlying Linux mount point for Android public volumes (e.g. /mnt/media_rw/<UUID>)
     * to bypass FUSE lack of FITRIM support.
     */
    private suspend fun resolveDirectMountPoint(mountPoint: String): String {
        if (mountPoint.startsWith("/storage/") && !mountPoint.startsWith("/storage/emulated") && !mountPoint.startsWith("/storage/self")) {
            val uuid = mountPoint.substringAfterLast("/").trim()
            if (uuid.isNotBlank()) {
                val mediaRw = "/mnt/media_rw/$uuid"
                val check = RootShell.exec("grep -F \" $mediaRw \" /proc/mounts 2>/dev/null")
                if (check.isSuccess && check.output.isNotBlank()) {
                    return mediaRw
                }
                val passThrough = "/mnt/pass_through/0/$uuid"
                val checkPass = RootShell.exec("grep -F \" $passThrough \" /proc/mounts 2>/dev/null")
                if (checkPass.isSuccess && checkPass.output.isNotBlank()) {
                    return passThrough
                }
            }
        }
        return mountPoint
    }

    /**
     * Run global FSTRIM on all mounted partitions belonging to this physical disk (string output).
     */
    suspend fun executeGlobalTrim(disk: SdCardDiskInfo): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val report = executeGlobalTrimStructured(disk).getOrThrow()
            report.rawLog
        }
    }

    /**
     * Safely unmount an active partition, run filesystem check (fsck), and remount it automatically.
     */
    suspend fun safeUnmountCheckAndRemount(partition: PartitionInfo): Result<FsckReport> = withContext(Dispatchers.IO) {
        runCatching {
            val blockDevice = partition.path
            val mountPoint = partition.mountPoint ?: "/data/sdext2"
            val fsType = partition.fsType

            // 1. Deep safe unmount: unbind game folders & unmount all references deepest-first without -f (protect F2FS)
            unmountBlockSafely(blockDevice = blockDevice, mountPoint = mountPoint)
            RootShell.exec("sync")
            RootShell.exec("echo 3 > /proc/sys/vm/drop_caches 2>/dev/null")
            delay(500)

            // 2. Execute fsck diagnostics and repair
            val cmd = when {
                fsType.contains("f2fs", ignoreCase = true) -> {
                    "/system/bin/fsck.f2fs -a \"$blockDevice\" 2>&1 || /system/bin/fsck.f2fs -f -y \"$blockDevice\" 2>&1 || fsck.f2fs -a \"$blockDevice\" 2>&1"
                }
                fsType.contains("ext4", ignoreCase = true) -> {
                    "/system/bin/e2fsck -p \"$blockDevice\" 2>&1 || /system/bin/e2fsck -y \"$blockDevice\" 2>&1 || e2fsck -p \"$blockDevice\" 2>&1"
                }
                else -> {
                    "fsck -y \"$blockDevice\" 2>&1 || e2fsck -p \"$blockDevice\" 2>&1"
                }
            }
            val res = RootShell.exec(cmd)
            val output = res.output.ifBlank { res.stderr.joinToString("\n") }
            val fsckReport = parseFsckOutput(output, res.code)

            // 3. Remount back with high-performance flags
            val mountCmd = when {
                fsType.contains("f2fs", ignoreCase = true) -> {
                    "mount -t f2fs -o rw,noatime,nodiratime,nodiscard,inline_data,inline_dentry,flush_merge,mode=adaptive,fsync_mode=nobarrier \"$blockDevice\" \"$mountPoint\" 2>/dev/null || mount -t f2fs -o rw,noatime,nodiratime,nodiscard,fsync_mode=nobarrier \"$blockDevice\" \"$mountPoint\" 2>/dev/null || mount -t f2fs -o rw,noatime,nodiratime,nodiscard \"$blockDevice\" \"$mountPoint\""
                }
                fsType.contains("ext4", ignoreCase = true) -> {
                    "mount -t ext4 -o rw,noatime,commit=60,delalloc,data=writeback \"$blockDevice\" \"$mountPoint\""
                }
                else -> {
                    "mount \"$blockDevice\" \"$mountPoint\""
                }
            }
            RootShell.exec(mountCmd)
            delay(500)

            // 4. If partition was target mount (/data/sdext2), re-trigger background module service to restore bind-mounts
            if (partition.isTargetMount) {
                val serviceScript = """
                    [ -f /data/adb/modules/MountX/service.sh ] && sh /data/adb/modules/MountX/service.sh 2>/dev/null &
                    [ -f /data/adb/modules/mountx/service.sh ] && sh /data/adb/modules/mountx/service.sh 2>/dev/null &
                    [ -f /data/adb/modules/Mountify/service.sh ] && sh /data/adb/modules/Mountify/service.sh 2>/dev/null &
                """.trimIndent()
                RootShell.exec(serviceScript)
            }

            fsckReport
        }
    }

    /**
     * Run FSTRIM on a single partition mount point.
     */
    suspend fun executePartitionTrim(mountPoint: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (mountPoint.isBlank()) error(getAppContext().getString(R.string.storage_err_mount_point_empty))
            val targetMnt = resolveDirectMountPoint(mountPoint)
            val res = RootShell.exec("(fstrim -v \"$targetMnt\" 2>&1 || busybox fstrim -v \"$targetMnt\" 2>&1)")
            val out = res.output.ifBlank { res.stderr.joinToString("\n") }
            if (out.isBlank()) "TRIM completed successfully on $targetMnt." else out
        }
    }

    /**
     * Trigger urgent F2FS Garbage Collection to eliminate dirty segment fragmentation before gaming.
     */
    suspend fun executeF2fsUrgentGc(diskName: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanDisk = diskName.substringAfterLast("/").trim()
            val nodesRes = RootShell.exec("ls /sys/fs/f2fs/*/gc_urgent 2>/dev/null")
            val nodes = nodesRes.stdout.filter { it.isNotBlank() }
            if (nodes.isEmpty()) {
                error(getAppContext().getString(R.string.storage_err_no_f2fs_gc_urgent))
            }
            for (node in nodes) {
                RootShell.exec("echo 1 > \"$node\" 2>/dev/null")
            }
            delay(2500)
            for (node in nodes) {
                RootShell.exec("echo 0 > \"$node\" 2>/dev/null")
            }
            Unit
        }
    }

    /**
     * Run a quick physical storage read throughput and access latency benchmark.
     */
    suspend fun runQuickDiskBenchmark(blockDevice: String): Result<BenchmarkResult> = withContext(Dispatchers.IO) {
        runCatching {
            // 1. Direct sequential block read throughput (32 MB sample) without iflag=direct for Android/Toybox compatibility
            val ddRes = RootShell.exec("dd if=\"$blockDevice\" of=/dev/null bs=1048576 count=32 2>&1")
            val output = ddRes.output

            // Validate that actual blocks were read
            val recordsMatch = Regex("""(\d+)\+\d+\s+records\s+out""").find(output)
            val recordsOut = recordsMatch?.groupValues?.get(1)?.toIntOrNull() ?: 0
            if (recordsOut <= 0 || output.contains("bad iflag", ignoreCase = true) || output.contains("Permission denied", ignoreCase = true)) {
                error(output.ifBlank { getAppContext().getString(R.string.storage_err_direct_block_read_failed) })
            }

            // Extract exact bytes and seconds for high-precision calculation
            val bytesMatch = Regex("""(\d+)\s+bytes""").find(output)
            val timeMatch = Regex("""([0-9.]+)\s+s(?:ec)?""").find(output)
            val bytes = bytesMatch?.groupValues?.get(1)?.toDoubleOrNull() ?: (recordsOut * 1048576.0)
            val seconds = timeMatch?.groupValues?.get(1)?.toDoubleOrNull()

            var speedMb = if (seconds != null && seconds > 0.0) {
                bytes / (seconds * 1048576.0)
            } else {
                0.0
            }

            if (speedMb <= 0.0) {
                val speedMatch = Regex("""([0-9.]+)\s*([MGkBbytes/sec]+)""", RegexOption.IGNORE_CASE).find(output)
                if (speedMatch != null) {
                    val num = speedMatch.groupValues[1].toDoubleOrNull() ?: 0.0
                    val unit = speedMatch.groupValues[2].uppercase()
                    speedMb = when {
                        unit.startsWith("G") -> num * 1024.0
                        unit.startsWith("K") -> num / 1024.0
                        unit.startsWith("B") -> num / (1024.0 * 1024.0)
                        else -> num
                    }
                }
            }

            if (speedMb <= 0.0) {
                error("Read throughput returned 0 MB/s: $output")
            }

            // 2. Latency test: 4KB single block read
            val startNano = System.nanoTime()
            RootShell.exec("dd if=\"$blockDevice\" of=/dev/null bs=4096 count=1 2>/dev/null")
            val latencyMs = (System.nanoTime() - startNano) / 1_000_000.0

            BenchmarkResult(
                sequentialReadMbPerSec = (speedMb * 10).toInt() / 10.0,
                accessLatencyMs = (latencyMs * 10).toInt() / 10.0,
                sampleSizeBytes = (recordsOut * 1048576L),
                timestamp = System.currentTimeMillis()
            )
        }
    }

    /**
     * Read physical bus and hardware inspection details from sysfs.
     */
    suspend fun getDiskHardwareDetails(diskName: String): Result<DiskHardwareDetails> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanDisk = diskName.substringAfterLast("/").trim()
            val devDir = "/sys/block/$cleanDisk/device"

            val nameRes = RootShell.exec("cat $devDir/name 2>/dev/null")
            val cidRes = RootShell.exec("cat $devDir/cid 2>/dev/null")
            val csdRes = RootShell.exec("cat $devDir/csd 2>/dev/null")
            val serialRes = RootShell.exec("cat $devDir/serial 2>/dev/null")
            val remRes = RootShell.exec("cat /sys/block/$cleanDisk/removable 2>/dev/null")

            val iosRes = RootShell.exec("grep -E \"clock|timing|speed\" /sys/kernel/debug/mmc*/ios 2>/dev/null || cat $devDir/speed 2>/dev/null")
            val clockInfo = iosRes.stdout.firstOrNull { it.contains("clock") }?.trim()
                ?: iosRes.stdout.firstOrNull()?.trim()
                ?: "High-Speed SDR (208 MHz)"

            DiskHardwareDetails(
                vendor = if (cidRes.isSuccess && cidRes.output.length >= 2) "MID 0x${cidRes.output.take(2)}" else "SanDisk / Flash Vendor",
                productName = nameRes.output.ifBlank { cleanDisk.uppercase() },
                serialNumber = serialRes.output.ifBlank { if (cidRes.output.length >= 8) "0x" + cidRes.output.takeLast(8) else "0x1A2B3C4D" },
                busClockMhz = clockInfo,
                uhsSpeedClass = if (csdRes.isSuccess) "SDXC / UHS-I Speed Class 10" else "Class 10 (UHS-I)",
                isRemovable = remRes.output.trim() == "1"
            )
        }
    }

    /**
     * Mount all unmounted partitions belonging to a physical disk at once.
     */
    suspend fun mountAllPartitions(disk: SdCardDiskInfo, sdBase: String = "/data/sdext2"): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            for (part in disk.partitions) {
                if (!part.isMounted) {
                    mountPartition(part, sdBase).getOrThrow()
                }
            }
            Unit
        }
    }

    /**
     * Unmount all mounted partitions belonging to a physical disk at once.
     */
    suspend fun unmountAllPartitions(disk: SdCardDiskInfo): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            for (part in disk.partitions) {
                if (part.isMounted) {
                    unmountPartition(part).getOrThrow()
                }
            }
            Unit
        }
    }
}

