package app.mountx.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import app.mountx.MainActivity
import app.mountx.R
import app.mountx.data.db.GameDao
import app.mountx.data.model.GameEntry
import app.mountx.data.model.MountStatus
import app.mountx.root.MountManager
import app.mountx.root.RootShell
import app.mountx.util.AppLogger
import app.mountx.util.FormatUtils
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Unified notification manager that keeps Android notification shade
 * 100% in sync with real mount status across all lifecycle events.
 */
@Singleton
class MountNotificationManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val gameDao: GameDao,
    private val mountManager: MountManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val notificationManager = context.getSystemService(NotificationManager::class.java)

    companion object {
        private var lastRecoveryAttemptTime = 0L
        const val CHANNEL_ACTIVE_STATUS = "mountx_active_status"
        const val CHANNEL_EMERGENCY_ALERTS = "mountx_emergency_alerts"
        const val CHANNEL_OPERATIONS = "mountx_operations"
        const val CHANNEL_UPDATES = "mountx_updates"

        const val ACTIVE_NOTIF_ID = 1001
        const val OPERATIONS_NOTIF_ID = 1002
        const val EMERGENCY_NOTIF_ID = 9999
        const val HOTPLUG_NOTIF_ID = 9998
        const val DISK_ERROR_NOTIF_ID = 9997
        const val UNMOUNTED_ALERT_NOTIF_ID = 9996
        const val UPDATE_NOTIF_ID = 2002
        const val MODULE_MISMATCH_NOTIF_ID = 2003

        internal fun isInternalSystemBlockDevice(blockDevice: String): Boolean {
            val name = blockDevice.substringAfterLast("/")
            return name.startsWith("dm-") ||
                name.startsWith("zram") ||
                name.startsWith("ram") ||
                blockDevice.contains("/by-name/userdata") ||
                blockDevice.contains("/by-name/super") ||
                blockDevice.contains("/by-name/system")
        }

        internal fun parseBlockMountEntries(procMountsLines: List<String>): List<Pair<String, String>> {
            return procMountsLines.mapNotNull { line ->
                val parts = line.trim().split(Regex("\\s+"))
                if (parts.size >= 2 && parts[0].startsWith("/dev/block/")) {
                    parts[0] to parts[1].replace("\\040", " ")
                } else {
                    null
                }
            }
        }

        /**
         * Resolves the backing external block device for a mounted [game] from parsed `/proc/mounts` entries.
         * Ignores nested third-party/kernel sub-mounts (e.g. `dm-2` over `.../files/UnityShaderBin`)
         * by requiring exact mount-point matches and filtering internal system block devices.
         */
        internal fun resolveGameBlockDeviceFromMounts(
            game: GameEntry,
            mountEntries: List<Pair<String, String>>,
            sdBase: String = "/data/sdext2"
        ): String? {
            val externalEntries = mountEntries.filterNot { (dev, _) -> isInternalSystemBlockDevice(dev) }
            val nonLoopEntries = externalEntries.filterNot { (dev, _) -> dev.substringAfterLast("/").startsWith("loop") }

            val exactTargets = buildList {
                add("/Android/data/${game.packageName}")
                add("/Android/obb/${game.packageName}")
                add("/Android/media/${game.packageName}")
                add("/data/user/0/${game.packageName}")
                add("/data/user_de/0/${game.packageName}")
                add("/data/data/${game.packageName}")
            }
            val configuredTargets = game.mountPoints
                .filter { it.enabled && it.targetPath.isNotBlank() }
                .map { it.targetPath.trimEnd('/') }
                .distinct()

            fun matchesExactGameMount(mnt: String): Boolean {
                val norm = mnt.trimEnd('/')
                if (exactTargets.any { norm == it || norm.endsWith(it) }) {
                    return true
                }
                return configuredTargets.any { target ->
                    if (norm == target) return@any true
                    val rel = when {
                        target.contains("/Android/") -> "/Android/" + target.substringAfter("/Android/")
                        target.startsWith("/sdcard/") -> "/" + target.removePrefix("/sdcard/")
                        target.startsWith("/storage/emulated/0/") -> "/" + target.removePrefix("/storage/emulated/0/")
                        target.startsWith("/data/media/0/") -> "/" + target.removePrefix("/data/media/0/")
                        else -> ""
                    }
                    rel.isNotBlank() && norm.endsWith(rel)
                }
            }

            // 1. Prefer real external block devices (mmcblk/sd/nvme) directly matching the game's mountpoint
            nonLoopEntries.firstOrNull { (_, mnt) -> matchesExactGameMount(mnt) }?.first?.let { return it }

            // 2. Next check configured disk roots inferred from sourcePath (e.g. /mnt/media_rw/<UUID>, /data/sdext2)
            val sourceRoots = game.mountPoints
                .filter { it.enabled && it.sourcePath.isNotBlank() }
                .mapNotNull { mp ->
                    val src = mp.sourcePath.trimEnd('/')
                    when {
                        src.startsWith("/mnt/media_rw/") -> src.split("/").take(4).joinToString("/")
                        src.startsWith("/mnt/expand/") -> src.split("/").take(3).joinToString("/")
                        src.startsWith("/data/sdext") -> src.split("/").take(3).joinToString("/")
                        else -> sdBase.trimEnd('/')
                    }
                }
                .distinct()

            for (root in sourceRoots) {
                nonLoopEntries.firstOrNull { (_, mnt) -> mnt.trimEnd('/') == root }?.first?.let { return it }
            }

            // 3. Fallback to loop mount match or primary sdBase block device
            externalEntries.firstOrNull { (_, mnt) -> matchesExactGameMount(mnt) }?.first?.let { return it }
            return nonLoopEntries.firstOrNull { (_, mnt) -> mnt.trimEnd('/') == sdBase.trimEnd('/') }?.first
        }
    }

    /**
     * Initializes notification channels for MountX.
     */
    fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val statusChannel = NotificationChannel(
                CHANNEL_ACTIVE_STATUS,
                context.getString(R.string.notif_channel_active_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = context.getString(R.string.notif_channel_active_desc)
                setShowBadge(false)
                setSound(null, null)
            }

            val emergencyChannel = NotificationChannel(
                CHANNEL_EMERGENCY_ALERTS,
                context.getString(R.string.notif_channel_emergency_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.notif_channel_emergency_desc)
                enableVibration(true)
            }

            val operationsChannel = NotificationChannel(
                CHANNEL_OPERATIONS,
                context.getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.notif_channel_desc)
                setShowBadge(false)
            }

            val updatesChannel = NotificationChannel(
                CHANNEL_UPDATES,
                context.getString(R.string.notif_channel_updates_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = context.getString(R.string.notif_channel_updates_desc)
                setShowBadge(true)
            }

            notificationManager.createNotificationChannel(statusChannel)
            notificationManager.createNotificationChannel(emergencyChannel)
            notificationManager.createNotificationChannel(operationsChannel)
            notificationManager.createNotificationChannel(updatesChannel)

            if (notificationManager.getNotificationChannel(MountService.CHANNEL_ID) != null) {
                val serviceChannel = NotificationChannel(
                    MountService.CHANNEL_ID,
                    context.getString(R.string.notif_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = context.getString(R.string.notif_channel_desc)
                    setShowBadge(false)
                }
                notificationManager.createNotificationChannel(serviceChannel)
            }
        }
    }

    /**
     * Synchronizes the persistent/ongoing active mount notification.
     * When apps are mounted, displays active status with unmount & open actions.
     * When 0 apps are mounted, automatically cancels the notification.
     */
    fun syncActiveMountNotification() {
        scope.launch {
            try {
                createNotificationChannels()
                val games = gameDao.getAllGamesSync()
                val dbMountedGames = games.filter { it.isEnabled && it.mountStatus == MountStatus.MOUNTED }
                if (dbMountedGames.isEmpty()) {
                    notificationManager.cancel(ACTIVE_NOTIF_ID)
                    return@launch
                }
                dismissUnmountedGameWarningNotification()

                val openIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val openPendingIntent = PendingIntent.getActivity(
                    context, 0, openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                // Wait cleanly for any active module boot/mount lock before auditing or triggering recovery
                RootShell.awaitServiceMountCycleIfActive(timeoutMillis = 45_000L)

                // Authoritative Real-time VFS + Zygote + Canary Integrity & Soft-Restart Recovery across ALL mounted apps
                val verifiedMap = mountManager.verifyCanariesBatch(dbMountedGames)
                val mountedGames = dbMountedGames.filter { verifiedMap[it.packageName] == true }
                val unverifiedGames = dbMountedGames.filter { verifiedMap[it.packageName] != true }

                val moduleBusy = RootShell.exists("/dev/.mountx_boot_active") || RootShell.exists("/dev/.mountx_apply.lock")
                if (unverifiedGames.isNotEmpty() && !moduleBusy && !RootShell.exists("/dev/.mountx_unmounted") && !RootShell.exists("/dev/.mountx_migrating") && !RootShell.exists("/dev/.mountx_disk_error")) {
                    val now = System.currentTimeMillis()
                    if (now - lastRecoveryAttemptTime > 30_000L) {
                        lastRecoveryAttemptTime = now
                        val missingNames = unverifiedGames.joinToString(", ") { it.displayName }
                        AppLogger.warn("Notification", "Active mount notification detected VFS/Zygote mount loss for [$missingNames]. Triggering background recovery...")
                        val recoveringBuilder = NotificationCompat.Builder(context, CHANNEL_ACTIVE_STATUS)
                            .setSmallIcon(R.drawable.ic_notification)
                            .setColor(0xFFFF9100.toInt())
                            .setContentTitle(context.getString(R.string.notif_recovering_mounts))
                            .setContentText(context.getString(R.string.notif_mounting_games))
                            .setOngoing(true)
                            .setContentIntent(openPendingIntent)
                        notificationManager.notify(ACTIVE_NOTIF_ID, recoveringBuilder.build())

                        MountService.startMountAll(context)
                        return@launch
                    }
                }

                if (mountedGames.isEmpty()) {
                    notificationManager.cancel(ACTIVE_NOTIF_ID)
                    return@launch
                }

                // Dynamic Multi-Disk Resolution
                val gameDisks = resolveMountedGamesDisks(mountedGames)
                val uniqueDisks = gameDisks.values.distinct()

                val totalBytes = mountedGames.sumOf { it.dataSizeBytes }
                val formattedSize = if (totalBytes > 0) FormatUtils.formatBytes(totalBytes) else ""
                val count = mountedGames.size

                val unmountAllIntent = Intent(context, MountActionReceiver::class.java).apply {
                    action = MountActionReceiver.ACTION_UNMOUNT_ALL
                }
                val unmountAllPendingIntent = PendingIntent.getBroadcast(
                    context, 1, unmountAllIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                // 1. Dynamic Storage Subtext / Summary (e.g. "MicroSD · Hemat 47.3 GB" or "MicroSD + USB SSD · Hemat 62.5 GB")
                val diskSummary = when {
                    uniqueDisks.isEmpty() -> context.getString(R.string.disk_type_microsd)
                    uniqueDisks.size == 1 -> uniqueDisks.first()
                    uniqueDisks.size == 2 -> "${uniqueDisks[0]} + ${uniqueDisks[1]}"
                    else -> context.getString(R.string.notif_multi_drives_count, uniqueDisks.size)
                }

                val headerSummary = if (formattedSize.isNotBlank()) {
                    val savedStr = context.getString(R.string.notif_saved_bytes, formattedSize)
                    "$diskSummary · $savedStr"
                } else {
                    diskSummary
                }

                // 2. Check physical disk error state
                val isDiskError = RootShell.exists("/dev/.mountx_disk_error")

                // 3. Notification Title & Colors
                val notifColor = if (isDiskError) 0xFFFF1744.toInt() else 0xFF00E5FF.toInt()
                val finalTitle = if (isDiskError) {
                    context.getString(R.string.notif_active_status_title_error)
                } else if (count == 1) {
                    context.getString(R.string.notif_active_status_title_single, mountedGames.first().displayName)
                } else {
                    context.getString(R.string.notif_active_status_title, count)
                }

                // 4. Collapsed Content Text
                val finalHeaderSummary = if (isDiskError) {
                    context.getString(R.string.notif_active_status_error_summary)
                } else headerSummary

                val collapsedContent = if (isDiskError) {
                    context.getString(R.string.notif_active_status_error_summary)
                } else if (count == 1) {
                    headerSummary
                } else {
                    val names = mountedGames.take(3).joinToString(", ") { it.displayName }
                    if (mountedGames.size > 3) "$names +${mountedGames.size - 3}" else names
                }

                // 5. Expanded Content (InboxStyle with elegant bullets • and optional disk tag on multi-disk)
                val bigStyle = NotificationCompat.InboxStyle()
                    .setBigContentTitle(finalTitle)
                    .setSummaryText(finalHeaderSummary)

                if (isDiskError) {
                    bigStyle.addLine("• ⚠️ ${context.getString(R.string.notif_active_status_error_summary)}")
                }

                for (g in mountedGames.take(6)) {
                    val gSize = if (g.dataSizeBytes > 0) " (${FormatUtils.formatBytes(g.dataSizeBytes)})" else ""
                    val diskTag = if (uniqueDisks.size > 1) " [${gameDisks[g.packageName]}]" else ""
                    bigStyle.addLine("• ${g.displayName}$gSize$diskTag")
                }
                if (mountedGames.size > 6) {
                    bigStyle.addLine(context.getString(R.string.notif_more_apps_count, mountedGames.size - 6))
                }

                // 6. Notification Builder (Clean, single high-value Unmount action, tap opens app)
                val builder = NotificationCompat.Builder(context, CHANNEL_ACTIVE_STATUS)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setColor(notifColor)
                    .setContentTitle(finalTitle)
                    .setContentText(collapsedContent)
                    .setSubText(finalHeaderSummary)
                    .setStyle(bigStyle)
                    .setPriority(if (isDiskError) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
                    .setOngoing(true)
                    .setContentIntent(openPendingIntent)
                    .addAction(
                        0,
                        context.getString(R.string.notif_action_unmount_all),
                        unmountAllPendingIntent
                    )

                notificationManager.notify(ACTIVE_NOTIF_ID, builder.build())
                syncVersionMismatchNotification(openPendingIntent)
                AppLogger.info("Notification", "Active mount notification synced: $count games active on $diskSummary (isDiskError=$isDiskError).")
            } catch (e: Exception) {
                AppLogger.error("Notification", "Failed to sync notification: ${e.message}")
            }
        }
    }

    private suspend fun syncVersionMismatchNotification(openPendingIntent: PendingIntent) {
        val modInfo = app.mountx.root.RootDetector.getRootAndModuleInfo(forceRefresh = true)
        val modCode = modInfo.moduleVersionCode
        val appCode = app.mountx.BuildConfig.VERSION_CODE
        if (modInfo.isModuleInstalled && modCode > 0 && modCode != appCode) {
            val modLabel = modInfo.moduleVersion.ifBlank { modCode.toString() }
            val appLabel = "v${app.mountx.BuildConfig.VERSION_NAME}"
            val builder = NotificationCompat.Builder(context, CHANNEL_EMERGENCY_ALERTS)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(0xFFFF9100.toInt())
                .setContentTitle(context.getString(R.string.notif_module_mismatch_title))
                .setContentText(context.getString(R.string.notif_module_mismatch_body, appLabel, modLabel))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(openPendingIntent)
            notificationManager.notify(MODULE_MISMATCH_NOTIF_ID, builder.build())
        } else {
            notificationManager.cancel(MODULE_MISMATCH_NOTIF_ID)
        }
    }

    /**
     * Posts high-importance heads-up alert when storage suffers hardware I/O or controller error.
     */
    fun postDiskErrorNotification(diskName: String = "MicroSD", reason: String = "") {
        scope.launch {
            try {
                createNotificationChannels()

                val openIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val pendingIntent = PendingIntent.getActivity(
                    context, 97, openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val unmountAllIntent = Intent(context, MountActionReceiver::class.java).apply {
                    action = MountActionReceiver.ACTION_UNMOUNT_ALL
                }
                val unmountAllPendingIntent = PendingIntent.getBroadcast(
                    context, 2, unmountAllIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val builder = NotificationCompat.Builder(context, CHANNEL_EMERGENCY_ALERTS)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setColor(0xFFFF1744.toInt())
                    .setContentTitle(context.getString(R.string.notif_disk_error_title))
                    .setContentText(context.getString(R.string.notif_disk_error_desc))
                    .setStyle(
                        NotificationCompat.BigTextStyle()
                            .bigText("${context.getString(R.string.notif_disk_error_desc)}\n\n${context.getString(R.string.disk_health_troubleshoot_step1)}")
                    )
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setAutoCancel(true)
                    .setContentIntent(pendingIntent)
                    .addAction(
                        0,
                        context.getString(R.string.notif_action_unmount_all),
                        unmountAllPendingIntent
                    )

                notificationManager.notify(DISK_ERROR_NOTIF_ID, builder.build())
                syncActiveMountNotification()
            } catch (e: Exception) {
                AppLogger.error("Notification", "Failed to post disk error notification: ${e.message}")
            }
        }
    }

    /**
     * Resolves user-facing label for a block device (e.g. /dev/block/mmcblk0p3 -> "MicroSD" or volume label).
     */
    private suspend fun resolveBlockDeviceLabel(blockDevice: String): String {
        val devName = blockDevice.substringAfterLast("/")
        val parentDisk = devName.replace(Regex("p?[0-9]+$"), "")

        // 1. Try sysfs device name/model — most reliable on Android (no blkid flag dependencies)
        if (parentDisk.isNotBlank() && !isInternalSystemBlockDevice(blockDevice) && !devName.startsWith("loop")) {
            val name = RootShell.execForOutput("cat /sys/block/$parentDisk/device/name 2>/dev/null").trim()
            if (name.isNotBlank() && !name.equals("mmc", ignoreCase = true)) {
                return name
            }
            val model = RootShell.execForOutput("cat /sys/block/$parentDisk/device/model 2>/dev/null").trim()
            if (model.isNotBlank()) {
                return model
            }
        }

        // 2. Try blkid with safe Kotlin regex parsing (avoids -o value / -s LABEL flags unsupported on some Android blkid)
        val blkidOut = RootShell.execForOutput("blkid \"$blockDevice\" 2>/dev/null").trim()
        if (blkidOut.isNotBlank()) {
            val labelMatch = Regex("""LABEL="([^"]+)"""").find(blkidOut)
            if (labelMatch != null) {
                return labelMatch.groupValues[1]
            }
        }

        // 3. Fallback to physical hardware category (localized)
        return when {
            devName.startsWith("mmcblk") -> context.getString(R.string.disk_type_microsd)
            devName.startsWith("nvme") -> context.getString(R.string.disk_type_nvme)
            devName.startsWith("sd") -> context.getString(R.string.disk_type_usb_ssd)
            devName.startsWith("loop") -> context.getString(R.string.disk_type_microsd)
            else -> context.getString(R.string.disk_type_external)
        }
    }

    /**
     * Maps each mounted game to its active physical disk label.
     * Inspects /proc/mounts once in a single batched query to ensure zero UI delay.
     */
    private suspend fun resolveMountedGamesDisks(mountedGames: List<GameEntry>): Map<String, String> {
        val gameToLabel = mutableMapOf<String, String>()
        val deviceToLabelCache = mutableMapOf<String, String>()

        val procMounts = RootShell.execForOutput("cat /proc/mounts 2>/dev/null").lines()
        val mountEntries = parseBlockMountEntries(procMounts)

        for (g in mountedGames) {
            var matchedDev = resolveGameBlockDeviceFromMounts(g, mountEntries)
            if (matchedDev != null && matchedDev.substringAfterLast("/").startsWith("loop")) {
                val loopName = matchedDev.substringAfterLast("/")
                val backingFile = RootShell.execForOutput("cat /sys/block/$loopName/loop/backing_file 2>/dev/null").trim()
                if (backingFile.isNotBlank()) {
                    val hostDev = mountEntries
                        .filterNot { (dev, _) ->
                            isInternalSystemBlockDevice(dev) || dev.substringAfterLast("/").startsWith("loop")
                        }
                        .filter { (_, mnt) ->
                            val norm = mnt.trimEnd('/')
                            norm.isNotBlank() && (backingFile == norm || backingFile.startsWith("$norm/"))
                        }
                        .maxByOrNull { (_, mnt) -> mnt.length }
                        ?.first
                    if (hostDev != null) {
                        matchedDev = hostDev
                    }
                }
            }

            if (matchedDev != null) {
                val label = deviceToLabelCache.getOrPut(matchedDev) {
                    resolveBlockDeviceLabel(matchedDev)
                }
                gameToLabel[g.packageName] = label
            } else {
                gameToLabel[g.packageName] = context.getString(R.string.disk_type_microsd)
            }
        }
        return gameToLabel
    }

    /**
     * Posts high-importance heads-up alert when storage is abruptly ejected/disconnected.
     */
    fun postEmergencyDisconnectedNotification() {
        scope.launch {
            try {
                createNotificationChannels()
                notificationManager.cancel(ACTIVE_NOTIF_ID)

                val openIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val pendingIntent = PendingIntent.getActivity(
                    context, 99, openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val builder = NotificationCompat.Builder(context, CHANNEL_EMERGENCY_ALERTS)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setColor(0xFFFF1744.toInt())
                    .setContentTitle(context.getString(R.string.notif_emergency_eject_title))
                    .setContentText(context.getString(R.string.notif_emergency_eject_body))
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setAutoCancel(true)
                    .setContentIntent(pendingIntent)

                notificationManager.notify(EMERGENCY_NOTIF_ID, builder.build())
            } catch (e: Exception) {
                AppLogger.error("Notification", "Failed to post emergency notification: ${e.message}")
            }
        }
    }

    /**
     * Posts notification when external storage is reconnected / hot-plugged.
     */
    fun postHotPlugConnectedNotification(count: Int, diskName: String = "MicroSD") {
        scope.launch {
            try {
                createNotificationChannels()
                notificationManager.cancel(EMERGENCY_NOTIF_ID)

                val openIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val pendingIntent = PendingIntent.getActivity(
                    context, 98, openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val builder = NotificationCompat.Builder(context, CHANNEL_ACTIVE_STATUS)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setColor(0xFF00E5FF.toInt())
                    .setContentTitle(context.getString(R.string.notif_hotplug_title))
                    .setContentText(context.getString(R.string.notif_hotplug_body, count))
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .setAutoCancel(true)
                    .setContentIntent(pendingIntent)

                notificationManager.notify(HOTPLUG_NOTIF_ID, builder.build())
                syncActiveMountNotification()
            } catch (e: Exception) {
                AppLogger.error("Notification", "Failed to post hotplug notification: ${e.message}")
            }
        }
    }

    /**
     * Posts notification when a new version of MountX is available.
     */
    fun postUpdateAvailableNotification(version: String, downloadUrl: String) {
        scope.launch {
            try {
                createNotificationChannels()

                val intent = if (downloadUrl.isNotBlank()) {
                    Intent(Intent.ACTION_VIEW, android.net.Uri.parse(downloadUrl)).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                } else {
                    Intent(context, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    }
                }
                val pendingIntent = PendingIntent.getActivity(
                    context, UPDATE_NOTIF_ID, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val builder = NotificationCompat.Builder(context, CHANNEL_UPDATES)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setColor(0xFF4F46E5.toInt())
                    .setContentTitle(context.getString(R.string.notif_update_title, version))
                    .setContentText(context.getString(R.string.notif_update_body))
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .setAutoCancel(true)
                    .setContentIntent(pendingIntent)

                notificationManager.notify(UPDATE_NOTIF_ID, builder.build())
            } catch (e: Exception) {
                AppLogger.error("Notification", "Failed to post update notification: ${e.message}")
            }
        }
    }

    private var lastProgressNotificationTime = 0L

    /**
     * Updates an ongoing notification with real-time transfer progress (speed, ETA, percent).
     * Gives users full visibility even when MountX is in background or screen is locked.
     * Throttles IPC notifications to at most once per 500ms to prevent Android NotificationManagerService ANR.
     */
    fun postOperationProgressNotification(progress: app.mountx.data.model.OperationProgress) {
        val now = System.currentTimeMillis()
        if (!progress.isFinished && (now - lastProgressNotificationTime < 500L)) {
            return
        }
        lastProgressNotificationTime = now
        scope.launch {
            try {
                createNotificationChannels()
                if (progress.isFinished) {
                    if (progress.isSuccess) {
                        val openIntent = Intent(context, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        }
                        val pendingIntent = PendingIntent.getActivity(
                            context, OPERATIONS_NOTIF_ID, openIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                        val builder = NotificationCompat.Builder(context, CHANNEL_OPERATIONS)
                            .setSmallIcon(R.drawable.ic_notification)
                            .setColor(0xFF00E676.toInt())
                            .setContentTitle(progress.title)
                            .setContentText(progress.subtitle.ifBlank { context.getString(R.string.storage_msg_operation_complete) })
                            .setPriority(NotificationCompat.PRIORITY_LOW)
                            .setAutoCancel(true)
                            .setContentIntent(pendingIntent)
                        notificationManager.notify(OPERATIONS_NOTIF_ID, builder.build())
                    } else {
                        cancelOperationProgressNotification()
                    }
                    return@launch
                }

                val openIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val pendingIntent = PendingIntent.getActivity(
                    context, OPERATIONS_NOTIF_ID, openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val pct = (progress.progressPercent * 100).toInt().coerceIn(0, 100)
                val speedStr = if (progress.speedBytesPerSec > 0L) "${FormatUtils.formatBytes(progress.speedBytesPerSec)}/s" else ""
                val etaStr = if (progress.etaSeconds > 0L) {
                    val m = progress.etaSeconds / 60
                    val s = progress.etaSeconds % 60
                    if (m > 0) "${m}m ${s}s" else "${s}s"
                } else ""

                val details = listOfNotNull(
                    if (speedStr.isNotBlank()) speedStr else null,
                    if (etaStr.isNotBlank()) "ETA $etaStr" else null,
                    progress.currentItemName
                ).joinToString(" • ")

                val contentText = if (details.isNotBlank()) "$pct% • $details" else "$pct%"

                val builder = NotificationCompat.Builder(context, CHANNEL_OPERATIONS)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setColor(0xFF00E5FF.toInt())
                    .setContentTitle(progress.title)
                    .setContentText(contentText)
                    .setProgress(100, pct, progress.totalBytes <= 0L)
                    .setOngoing(true)
                    .setPriority(NotificationCompat.PRIORITY_LOW)
                    .setContentIntent(pendingIntent)

                notificationManager.notify(OPERATIONS_NOTIF_ID, builder.build())
            } catch (e: Exception) {
                AppLogger.error("Notification", "Failed to update operation progress notification: ${e.message}")
            }
        }
    }

    /**
     * Cancels active operation progress notification.
     */
    fun cancelOperationProgressNotification() {
        notificationManager.cancel(OPERATIONS_NOTIF_ID)
    }

    /**
     * Posts a high-priority warning notification if game data folders are unmounted after reboot,
     * protecting users from accidental data redownloads before TempRoot or Mount All is executed.
     */
    fun showUnmountedGameWarningNotification(unmountedCount: Int) {
        scope.launch {
            try {
                createNotificationChannels()
                val openIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val pendingIntent = PendingIntent.getActivity(
                    context, UNMOUNTED_ALERT_NOTIF_ID, openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val mountAllIntent = Intent(context, MountActionReceiver::class.java).apply {
                    action = MountActionReceiver.ACTION_MOUNT_ALL
                }
                val mountAllPendingIntent = PendingIntent.getBroadcast(
                    context, 10, mountAllIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val builder = NotificationCompat.Builder(context, CHANNEL_EMERGENCY_ALERTS)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setColor(0xFFFF9100.toInt())
                    .setContentTitle(context.getString(R.string.notif_unmounted_warning_title))
                    .setContentText(context.getString(R.string.notif_unmounted_warning_desc, unmountedCount))
                    .setStyle(
                        NotificationCompat.BigTextStyle()
                            .bigText(context.getString(R.string.notif_unmounted_warning_big_desc, unmountedCount))
                    )
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setAutoCancel(true)
                    .setContentIntent(pendingIntent)
                    .addAction(
                        0,
                        context.getString(R.string.dashboard_temproot_btn_mount_all),
                        mountAllPendingIntent
                    )

                notificationManager.notify(UNMOUNTED_ALERT_NOTIF_ID, builder.build())
                AppLogger.warn("Notification", "Posted unmounted game warning notification ($unmountedCount games).")
            } catch (e: Exception) {
                AppLogger.error("Notification", "Failed to post unmounted warning notification: ${e.message}")
            }
        }
    }

    /**
     * Dismisses the post-reboot unmounted warning notification.
     */
    fun dismissUnmountedGameWarningNotification() {
        notificationManager.cancel(UNMOUNTED_ALERT_NOTIF_ID)
    }
}
