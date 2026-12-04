package app.mountx.data.model

import app.mountx.MountXApp
import app.mountx.R

/** Root solutions supported by MountX */
enum class RootSolution(val displayName: String, val isPersistent: Boolean) {
    MAGISK("Magisk", true),
    KERNELSU("KernelSU / KSU Next", true),
    APATCH("APatch", true),
    TEMPROOT("TempRoot (RAM Mode)", false),
    NONE("No Root", false)
}

/** Filesystem types for formatting MicroSD partitions */
enum class FilesystemType(
    val label: String,
    val command: String,
    val isRecommended: Boolean = false
) {
    F2FS("F2FS", "f2fs", isRecommended = true),
    EXT4("Ext4", "ext4"),
    FAT32("FAT32", "vfat"),
    EXFAT("exFAT", "exfat"),
    NTFS("NTFS", "ntfs")
}

/** Direction for moving game data */
enum class MoveDirection { TO_SD, TO_INTERNAL }

/** Target scope for migrating game storage */
enum class MigrationTarget {
    ALL,
    DATA_ONLY,
    OBB_ONLY
}

/** Information about the MicroSD storage partition */
@androidx.compose.runtime.Immutable
data class StorageInfo(
    val blockDevice: String,
    val mountPoint: String,
    val filesystem: String,
    val totalBytes: Long,
    val usedBytes: Long,
    val freeBytes: Long,
    val isMounted: Boolean
) {
    val usedPercent: Float get() =
        if (totalBytes > 0) usedBytes.toFloat() / totalBytes.toFloat() else 0f
}

/** Internal device storage telemetry (/data) and dynamically discovered hardware storage chip details */
@androidx.compose.runtime.Immutable
data class InternalStorageInfo(
    val totalBytes: Long = 0L,
    val usedBytes: Long = 0L,
    val freeBytes: Long = 0L,
    val isEmulatedMounted: Boolean = true,
    val storageType: String = "",
    val chipName: String = "",
    val physicalTotalBytes: Long = 0L,
    val filesystem: String = "",
    val partitionName: String = "",
    val mountPoint: String = "/data"
) {
    val usedPercent: Float
        get() = if (totalBytes > 0) usedBytes.toFloat() / totalBytes.toFloat() else 0f
}

enum class DiskType {
    MICRO_SD,
    USB_OTG
}

/** Health status of physical disk or partition */
enum class DiskHealthStatus {
    HEALTHY,
    WARNING,
    ERROR_IO,
    UNRESPONSIVE,
    DISCONNECTED
}

/** Detailed partition metadata from /proc/partitions, blkid, and /proc/mounts */
@androidx.compose.runtime.Immutable
data class PartitionInfo(
    val path: String,
    val name: String,
    val diskName: String,
    val partitionNumber: Int = 0,
    val sizeBytes: Long = 0L,
    val usedBytes: Long = 0L,
    val freeBytes: Long = 0L,
    val fsType: String = "",
    val mountPoint: String? = null,
    val label: String? = null,
    val uuid: String? = null,
    val isMounted: Boolean = false,
    val isTargetMount: Boolean = false,
    val isPortableMount: Boolean = false,
    val isMountTargetReady: Boolean = false,
    val healthStatus: DiskHealthStatus = DiskHealthStatus.HEALTHY,
    val healthErrorDetails: String? = null
) {
    val usedPercent: Float
        get() = if (sizeBytes > 0L && usedBytes > 0L) (usedBytes.toFloat() / sizeBytes.toFloat()).coerceIn(0f, 1f) else 0f

    val cleanShortName: String
        get() = if (partitionNumber > 0) "Part $partitionNumber" else name.takeLast(6)

    val shortName: String
        get() {
            val targetTag = runCatching { MountXApp.instance.getString(R.string.storage_partition_tag_target) }.getOrDefault("Target")
            val portableTag = runCatching { MountXApp.instance.getString(R.string.storage_partition_tag_portable) }.getOrDefault("Portable")
            return when {
                isTargetMount -> "Part $partitionNumber ($targetTag)"
                isPortableMount -> "Part $partitionNumber ($portableTag)"
                partitionNumber > 0 && fsType.isNotBlank() -> "Part $partitionNumber (${fsType.uppercase()})"
                partitionNumber > 0 -> "Part $partitionNumber"
                else -> name.takeLast(6)
            }
        }
}

/** Physical MicroSD / USB OTG disk hardware metadata */
@androidx.compose.runtime.Immutable
data class SdCardDiskInfo(
    val devicePath: String = "",
    val diskName: String = "",
    val vendorName: String = "MicroSD Card",
    val modelName: String = "",
    val totalSizeBytes: Long = 0L,
    val totalUsedBytes: Long = 0L,
    val totalFreeBytes: Long = 0L,
    val diskType: DiskType = DiskType.MICRO_SD,
    val partitions: List<PartitionInfo> = emptyList(),
    val healthStatus: DiskHealthStatus = DiskHealthStatus.HEALTHY,
    val healthErrorDetails: String? = null
) {
    val effectiveHealth: DiskHealthStatus
        get() = if (healthStatus != DiskHealthStatus.HEALTHY) {
            healthStatus
        } else {
            partitions.firstOrNull { it.healthStatus != DiskHealthStatus.HEALTHY }?.healthStatus ?: DiskHealthStatus.HEALTHY
        }

    val hardwareTitle: String get() {
        val modelPart = if (modelName.isNotBlank()) " $modelName" else ""
        return "$vendorName$modelPart".trim()
    }

    val displayName: String get() {
        val modelPart = if (modelName.isNotBlank()) " $modelName" else ""
        return if (totalSizeBytes > 0L) {
            val sizeGb = String.format(java.util.Locale.US, "%.1f GB", totalSizeBytes / (1024.0 * 1024.0 * 1024.0))
            "$vendorName$modelPart ($sizeGb)"
        } else {
            "$vendorName$modelPart".trim()
        }
    }

    val usedPercent: Float
        get() = if (totalSizeBytes > 0L && totalUsedBytes > 0L) (totalUsedBytes.toFloat() / totalSizeBytes.toFloat()).coerceIn(0f, 1f) else 0f

    val primaryPartition: PartitionInfo?
        get() = partitions.firstOrNull { it.isTargetMount }
            ?: partitions.firstOrNull { it.isMounted }
            ?: partitions.firstOrNull()

    val uuid: String?
        get() = primaryPartition?.uuid ?: partitions.firstOrNull { !it.uuid.isNullOrBlank() }?.uuid

    val mountPath: String
        get() = primaryPartition?.mountPoint ?: partitions.firstOrNull { !it.mountPoint.isNullOrBlank() }?.mountPoint ?: (if (app.mountx.root.RootDetector.cachedInfo?.rootSolution == RootSolution.TEMPROOT) "/dev/mountx/sdext2" else "/data/sdext2")

    val isMounted: Boolean
        get() = partitions.any { it.isMounted }
}

/** Combined storage hierarchy result containing both discovered partitions and physical disks */
@androidx.compose.runtime.Immutable
data class StorageHierarchyResult(
    val partitions: List<PartitionInfo> = emptyList(),
    val disks: List<SdCardDiskInfo> = emptyList()
)

/** Specification for creating a partition in the Partition Wizard */
/** Partition table layout type */
enum class PartitionTableType(val label: String) {
    GPT("GPT"),
    MBR("MBR")
}

/** One-click partition scheme presets */
enum class PartitionPreset {
    GAMER_HYBRID,
    PURE_GAME,
    UNIVERSAL_MEDIA
}

data class PartitionSchemeConfig(
    val partitionIndex: Int = 1,
    val sizeKb: Long = 0L,
    val fsType: FilesystemType = FilesystemType.FAT32,
    val label: String = "STORAGE",
    val isPrimary: Boolean = true
) {
    val sizeBytes: Long get() = sizeKb * 1024L
    val sizeMb: Double get() = sizeKb / 1024.0
    val sizeGb: Double get() = sizeKb / (1024.0 * 1024.0)
}

/** Overall app status shown on Dashboard */
data class AppStatus(
    val rootSolution: RootSolution = RootSolution.NONE,
    val isModuleInstalled: Boolean = false,
    val moduleVersion: String = "",
    val moduleVersionCode: Int = 0,
    val storageInfo: StorageInfo? = null,
    val mountedGamesCount: Int = 0,
    val totalGamesCount: Int = 0
)

/** GitHub Release info for update checker */
data class UpdateInfo(
    val latestVersion: String,
    val downloadUrl: String,
    val changelog: String,
    val isUpdateAvailable: Boolean,
    val directApkUrl: String = "",
    val latestVersionCode: Int = 0
)

/** Result of a shell command execution */
data class ShellResult(
    val stdout: List<String>,
    val stderr: List<String>,
    val code: Int
) {
    val isSuccess: Boolean get() = code == 0
    val output: String get() = stdout.joinToString("\n")
}

/** Preset tuning profiles for block device I/O */
enum class IoPreset(
    val label: String,
    val readAheadKb: Int,
    val rqAffinity: Int,
    val nrRequests: Int,
    val vfsCachePressure: Int,
    val maxSectorsKb: Int
) {
    /** Low-latency profile for random game asset streaming (.blk slices), keeping DMA bursts bounded. */
    GAMING_ULTRA("Gaming Ultra", 64, 2, 256, 50, 128),
    /** Empirically verified universal sweet spot for daily use, extraction, and mixed MicroSD/flash I/O. */
    BALANCED("Balanced", 256, 2, 128, 50, 256),
    DEFAULT_SYSTEM("Default", 128, 1, 128, 100, 256);

    /**
     * Resolves the best available kernel I/O scheduler for this preset across Linux 3.x-6.x kernels.
     */
    fun resolveScheduler(availableSchedulers: List<String>, fallback: String = "mq-deadline"): String {
        val candidates = when (this) {
            GAMING_ULTRA -> listOf("mq-deadline", "deadline", "bfq", "kyber", "none", "noop")
            BALANCED -> listOf("mq-deadline", "deadline", "kyber", "cfq", "bfq", "none", "noop")
            DEFAULT_SYSTEM -> return availableSchedulers.firstOrNull {
                it.equals("none", ignoreCase = true) || it.equals("noop", ignoreCase = true)
            } ?: availableSchedulers.firstOrNull() ?: fallback
        }
        for (cand in candidates) {
            availableSchedulers.firstOrNull { it.equals(cand, ignoreCase = true) }?.let { return it }
        }
        return availableSchedulers.firstOrNull() ?: fallback
    }

    companion object {
        /** Returns a safe upper bound for DMA transfer size to avoid head-of-line read stalls. */
        fun recommendedMaxSectorsKb(readAheadKb: Int): Int = if (readAheadKb <= 64) 128 else 256
    }
}

/** Disk-level I/O performance tuning configuration */
data class DiskIoConfig(
    val readAheadKb: Int = 256,
    val scheduler: String = "mq-deadline",
    val availableSchedulers: List<String> = emptyList(),
    val rqAffinity: Int = 2,
    val nrRequests: Int = 128,
    val vfsCachePressure: Int = 50,
    val maxSectorsKb: Int = 256,
    val isBootPersistent: Boolean = true
)

/** Storage read/write benchmark result */
data class BenchmarkResult(
    val sequentialReadMbPerSec: Double = 0.0,
    val accessLatencyMs: Double = 0.0,
    val sampleSizeBytes: Long = 64L * 1024 * 1024,
    val timestamp: Long = System.currentTimeMillis()
)

/** Hardware inspection metadata from /sys/block/<disk>/device */
data class DiskHardwareDetails(
    val vendor: String = "",
    val productName: String = "",
    val serialNumber: String = "",
    val busClockMhz: String = "",
    val uhsSpeedClass: String = "",
    val isRemovable: Boolean = true
)

enum class FsckStatus {
    CLEAN,
    REPAIRED,
    DIRTY_WARNING,
    ERROR
}

data class FsckReport(
    val status: FsckStatus,
    val summary: String,
    val filesCount: Long = 0,
    val totalFiles: Long = 0,
    val blocksCount: Long = 0,
    val totalBlocks: Long = 0,
    val rawLog: String = ""
)

data class SupportedFilesystemInfo(
    val fsType: FilesystemType,
    val isKernelSupported: Boolean,
    val isToolSupported: Boolean,
    val description: String
) {
    val isFullySupported: Boolean get() = isKernelSupported && isToolSupported
}

data class TrimPartitionResult(
    val partitionName: String,
    val mountPoint: String,
    val rawOutput: String,
    val isSuccess: Boolean,
    val needsCleaning: Boolean = false,
    val notImplemented: Boolean = false,
    val bytesTrimmed: Long = 0L
)

data class GlobalTrimReport(
    val partitionResults: List<TrimPartitionResult>,
    val hasNeedsCleaning: Boolean,
    val dirtyPartitionName: String? = null,
    val dirtyMountPoint: String? = null,
    val summary: String,
    val rawLog: String
)

