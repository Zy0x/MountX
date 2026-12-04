package app.mountx.ui.dashboard

import app.mountx.R

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.mountx.data.model.AppStatus
import app.mountx.data.model.GameEntry
import app.mountx.data.model.MountPointConfig
import app.mountx.data.model.MountStatus
import app.mountx.data.model.OperationProgress
import app.mountx.data.model.OperationType
import app.mountx.data.model.RootSolution
import app.mountx.data.repository.GameRepository
import app.mountx.data.repository.StorageRepository
import app.mountx.root.RootDetector
import app.mountx.root.RootShell
import app.mountx.util.AppPreferences
import app.mountx.root.MountManager
import com.topjohnwu.superuser.Shell
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LiveNamespaceTelemetry(
    val isMasterNamespaceActive: Boolean = true,
    val kernelMountPoints: List<String> = emptyList(),
    val mountedGamesCount: Int = 0,
    val canaryVerifiedCount: Int = 0,
    val totalCanariesExpected: Int = 0
)

@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val gameRepository: GameRepository,
    private val storageRepository: StorageRepository,
    private val appPreferences: AppPreferences,
    private val mountManager: MountManager,
    private val systemSyncMonitor: app.mountx.service.SystemSyncMonitor,
    private val mountNotificationManager: app.mountx.service.MountNotificationManager,
    private val updateChecker: app.mountx.util.UpdateChecker,
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val _operationProgress = MutableStateFlow<OperationProgress?>(null)
    val operationProgress: StateFlow<OperationProgress?> = _operationProgress.asStateFlow()

    fun clearOperationProgress() {
        _operationProgress.value = null
        mountNotificationManager.cancelOperationProgressNotification()
    }

    private val _pendingOperations = MutableStateFlow<Set<String>>(emptySet())
    val pendingOperations: StateFlow<Set<String>> = _pendingOperations.asStateFlow()

    fun cancelOperation() {
        viewModelScope.launch {
            storageRepository.cancelCurrentOperation()
        }
    }

    private val _liveTelemetry = MutableStateFlow(LiveNamespaceTelemetry())
    val liveTelemetry: StateFlow<LiveNamespaceTelemetry> = _liveTelemetry.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _isRecalculating = MutableStateFlow(false)
    val isRecalculating: StateFlow<Boolean> = _isRecalculating.asStateFlow()

    private val _isRefreshingTelemetry = MutableStateFlow(false)
    val isRefreshingTelemetry: StateFlow<Boolean> = _isRefreshingTelemetry.asStateFlow()

    private val _rootSolution = MutableStateFlow(RootSolution.NONE)
    val rootSolution: StateFlow<RootSolution> = _rootSolution.asStateFlow()

    private val _isModuleInstalled = MutableStateFlow(false)
    val isModuleInstalled: StateFlow<Boolean> = _isModuleInstalled.asStateFlow()

    private val _moduleVersion = MutableStateFlow("")
    val moduleVersion: StateFlow<String> = _moduleVersion.asStateFlow()

    private val _moduleVersionCode = MutableStateFlow(0)
    val moduleVersionCode: StateFlow<Int> = _moduleVersionCode.asStateFlow()

    private val _availableAppUpdate = MutableStateFlow<app.mountx.data.model.UpdateInfo?>(null)
    val availableAppUpdate: StateFlow<app.mountx.data.model.UpdateInfo?> = _availableAppUpdate.asStateFlow()

    private val _isUpdatingApp = MutableStateFlow(false)
    val isUpdatingApp: StateFlow<Boolean> = _isUpdatingApp.asStateFlow()

    private val _appUpdateStatusText = MutableStateFlow<String?>(null)
    val appUpdateStatusText: StateFlow<String?> = _appUpdateStatusText.asStateFlow()

    private val _isSyncingModule = MutableStateFlow(false)
    val isSyncingModule: StateFlow<Boolean> = _isSyncingModule.asStateFlow()

    private val _moduleSyncToast = MutableStateFlow<String?>(null)
    val moduleSyncToast: StateFlow<String?> = _moduleSyncToast.asStateFlow()

    fun consumeModuleSyncToast() {
        _moduleSyncToast.value = null
    }

    private val _allDisks = MutableStateFlow<List<app.mountx.data.model.SdCardDiskInfo>>(storageRepository.getCachedDisks())
    val allDisks: StateFlow<List<app.mountx.data.model.SdCardDiskInfo>> = _allDisks.asStateFlow()

    private val _diskHealthStatus = MutableStateFlow(app.mountx.data.model.DiskHealthStatus.HEALTHY)
    val diskHealthStatus: StateFlow<app.mountx.data.model.DiskHealthStatus> = _diskHealthStatus.asStateFlow()

    private val _diskErrorDetails = MutableStateFlow<String?>(null)
    val diskErrorDetails: StateFlow<String?> = _diskErrorDetails.asStateFlow()

    val internalStorageInfo: StateFlow<app.mountx.data.model.InternalStorageInfo?> = storageRepository.observeInternalStorage()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val games: StateFlow<List<GameEntry>> = gameRepository.observeGames()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val offloadedStats: StateFlow<Pair<Int, Long>> = games.map { list ->
        val mountedGames = list.filter { it.mountStatus == MountStatus.MOUNTED }
        Pair(mountedGames.size, mountedGames.sumOf { it.dataSizeBytes })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Pair(0, 0L))

    val storageInfo = storageRepository.observeStorageInfo()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val appStatus: StateFlow<AppStatus> = combine(
        _rootSolution,
        _isModuleInstalled,
        _moduleVersion,
        _moduleVersionCode,
        storageInfo,
        games
    ) { arr ->
        val root = arr[0] as RootSolution
        val module = arr[1] as Boolean
        val ver = arr[2] as String
        val verCode = arr[3] as Int
        val storage = arr[4] as app.mountx.data.model.StorageInfo?
        @Suppress("UNCHECKED_CAST")
        val gameList = arr[5] as List<GameEntry>
        AppStatus(
            rootSolution = root,
            isModuleInstalled = module,
            moduleVersion = ver,
            moduleVersionCode = verCode,
            storageInfo = storage,
            mountedGamesCount = gameList.count { it.mountStatus == MountStatus.MOUNTED },
            totalGamesCount = gameList.size
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppStatus())

    init {
        refresh()
        viewModelScope.launch(Dispatchers.IO) {
            try {
                // Delay size calculation so the initial cold-start render is not blocked
                delay(2_500L)
                games.first { it.isNotEmpty() }
                val sdBase = appPreferences.sdBasePath.first()
                gameRepository.calculateDataSizesBatch(games.value, sdBase)
            } catch (_: Exception) {}
        }
        viewModelScope.launch {
            systemSyncMonitor.events.collect { event ->
                when (event) {
                    is app.mountx.service.SystemSyncEvent.DiskError -> {
                        _diskHealthStatus.value = app.mountx.data.model.DiskHealthStatus.ERROR_IO
                        _diskErrorDetails.value = event.details
                    }
                    is app.mountx.service.SystemSyncEvent.StorageDisconnected -> {
                        _diskHealthStatus.value = app.mountx.data.model.DiskHealthStatus.DISCONNECTED
                        _diskErrorDetails.value = context.getString(app.mountx.R.string.dashboard_disk_detached_desc)
                    }
                    is app.mountx.service.SystemSyncEvent.DiskHealthRestored -> {
                        _diskHealthStatus.value = app.mountx.data.model.DiskHealthStatus.HEALTHY
                        _diskErrorDetails.value = null
                    }
                    else -> {}
                }
                refresh()
            }
        }
    }

    fun refresh(force: Boolean = true) {
        viewModelScope.launch {
            _isRefreshing.value = true
            try {
                // When force is true (manual pull-to-refresh or onResume after permission grant), force fresh detection
                val info = RootDetector.getRootAndModuleInfo(forceRefresh = force)
                _rootSolution.value = info.rootSolution
                _isModuleInstalled.value = info.isModuleInstalled
                _moduleVersion.value = info.moduleVersion
                _moduleVersionCode.value = info.moduleVersionCode

                if (force) {
                    storageRepository.refreshStorage()
                }

                val sdBase = appPreferences.sdBasePath.first()

                // If root is active, block device is configured, and sdBase is not mounted, attempt auto-mounting backing partition
                if (info.rootSolution != RootSolution.NONE && !RootShell.isMountpoint(sdBase)) {
                    val blockDevice = appPreferences.sdBlockDevice.first().trim()
                    if (blockDevice.isNotBlank() && RootShell.exists(blockDevice)) {
                        storageRepository.mountSdPartition(blockDevice, sdBase)
                    }
                }

                // Refresh game mount statuses first to detect detached storage
                gameRepository.refreshMountStatuses()

                val disks = storageRepository.getAllDisks(sdBase, force = force)
                _allDisks.value = disks

                val worstHealth = disks.map { it.effectiveHealth }.firstOrNull { it != app.mountx.data.model.DiskHealthStatus.HEALTHY }
                val hasDiskErrorFile = RootShell.exists("/dev/.mountx_disk_error")
                val currentGames = games.value
                val hasDetachedGames = currentGames.any { it.mountStatus == MountStatus.DISK_DETACHED }
                val hasConfiguredStorage = currentGames.isNotEmpty() || RootShell.isMountpoint(sdBase)

                if (hasDiskErrorFile || worstHealth == app.mountx.data.model.DiskHealthStatus.ERROR_IO) {
                    _diskHealthStatus.value = app.mountx.data.model.DiskHealthStatus.ERROR_IO
                    _diskErrorDetails.value = disks.firstOrNull { it.healthErrorDetails != null }?.healthErrorDetails ?: context.getString(app.mountx.R.string.storage_err_hardware_io)
                } else if (disks.isEmpty() && (hasDetachedGames || hasConfiguredStorage)) {
                    _diskHealthStatus.value = app.mountx.data.model.DiskHealthStatus.DISCONNECTED
                    _diskErrorDetails.value = context.getString(app.mountx.R.string.dashboard_disk_detached_desc)
                } else if (worstHealth != null) {
                    _diskHealthStatus.value = worstHealth
                    _diskErrorDetails.value = disks.firstOrNull { it.healthErrorDetails != null }?.healthErrorDetails
                } else {
                    _diskHealthStatus.value = app.mountx.data.model.DiskHealthStatus.HEALTHY
                    _diskErrorDetails.value = null
                }

                // Background calculate game sizes so real storage is displayed accurately
                launch(Dispatchers.IO) {
                    val current = games.value
                    gameRepository.calculateDataSizesBatch(current, sdBase)
                }
                loadLiveTelemetry()
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    private var lastRecordedUsedBytes: Long = -1L
    private var lastForegroundResumeTime: Long = 0L

    fun onAppForegroundResume() {
        val now = System.currentTimeMillis()
        if (now - lastForegroundResumeTime < 5_000L) return
        lastForegroundResumeTime = now
        storageRepository.refreshStorage()
        viewModelScope.launch(Dispatchers.IO) {
            gameRepository.refreshMountStatuses()
            val sdBase = appPreferences.sdBasePath.first()
            val current = games.value
            gameRepository.calculateDataSizesBatch(current, sdBase)
            loadLiveTelemetry()
        }
    }

    fun refreshStorageQuick() {
        storageRepository.refreshStorage()
        viewModelScope.launch(Dispatchers.IO) {
            val sdBase = appPreferences.sdBasePath.first()
            val current = games.value
            gameRepository.calculateDataSizesBatch(current, sdBase)
        }
    }

    private var livePulseJob: kotlinx.coroutines.Job? = null

    fun startLiveStoragePulse() {
        if (livePulseJob?.isActive == true) return
        livePulseJob = viewModelScope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(15_000L) // 15-second gentle pulse
                try {
                    val sdBase = appPreferences.sdBasePath.first()
                    val currentStorage = storageRepository.getStorageInfo(sdBase)
                    if (currentStorage != null && currentStorage.isMounted) {
                        if (lastRecordedUsedBytes > 0L && Math.abs(currentStorage.usedBytes - lastRecordedUsedBytes) > 5 * 1024 * 1024L) {
                            // Storage capacity changed (> 5 MB, e.g. game downloaded assets)
                            storageRepository.refreshStorage()
                            val mountedGames = games.value.filter { it.mountStatus == MountStatus.MOUNTED }
                            gameRepository.calculateDataSizesBatch(mountedGames, sdBase)
                        }
                        lastRecordedUsedBytes = currentStorage.usedBytes
                    }
                } catch (_: Exception) {}
            }
        }
    }

    fun stopLiveStoragePulse() {
        livePulseJob?.cancel()
        livePulseJob = null
    }

    fun loadLiveTelemetry() {
        viewModelScope.launch(Dispatchers.IO) {
            _isRefreshingTelemetry.value = true
            try {
                val sdBase = appPreferences.sdBasePath.first()
                val mountsRes = RootShell.exec("cat /proc/1/mountinfo /proc/mounts 2>/dev/null")
                val mountLines = if (mountsRes.isSuccess) {
                    mountsRes.stdout.filter { line ->
                        line.isNotBlank() && (
                            line.contains("/storage/emulated/") ||
                            line.contains("/mnt/user/") ||
                            line.contains("/mnt/runtime/") ||
                            line.contains("/data/media/") ||
                            line.contains("/data/user/") ||
                            line.contains("/data/app/") ||
                            line.contains("/data/sdext2") ||
                            (sdBase.isNotBlank() && line.contains(sdBase))
                        ) && (
                            line.contains("MountX") ||
                            line.contains("/Android/data/") ||
                            line.contains("/Android/obb/") ||
                            line.contains("/Android/media/") ||
                            line.contains("/data/sdext2") ||
                            (sdBase.isNotBlank() && line.contains(sdBase))
                        )
                    }.map { line ->
                        val parts = line.trim().split(Regex("\\s+"))
                        if (parts.size >= 5 && parts[0].all { it.isDigit() }) {
                            // /proc/1/mountinfo line: <id> <parent> <maj:min> <root> <mountpoint> ... - <fstype> <source> ...
                            val dashIdx = parts.indexOf("-")
                            val fsType = if (dashIdx >= 0 && dashIdx + 1 < parts.size) parts[dashIdx + 1] else ""
                            val srcDev = if (dashIdx >= 0 && dashIdx + 2 < parts.size) parts[dashIdx + 2] else parts[3]
                            "$srcDev ${parts[4]} $fsType".trim()
                        } else {
                            parts.take(3).joinToString(" ")
                        }
                    }.distinct()
                } else emptyList()

                val currentGames = games.value
                val mountedGames = currentGames.filter { it.mountStatus == MountStatus.MOUNTED }
                val canaryResults = mountManager.verifyCanariesBatch(mountedGames)
                val canariesVerified = canaryResults.values.count { it }

                _liveTelemetry.value = LiveNamespaceTelemetry(
                    isMasterNamespaceActive = Shell.isAppGrantedRoot() == true,
                    kernelMountPoints = mountLines,
                    mountedGamesCount = mountedGames.size,
                    canaryVerifiedCount = canariesVerified,
                    totalCanariesExpected = mountedGames.size
                )
            } finally {
                _isRefreshingTelemetry.value = false
            }
        }
    }

    fun recalculateAllSizes() {
        viewModelScope.launch(Dispatchers.IO) {
            _isRecalculating.value = true
            try {
                val sdBase = appPreferences.sdBasePath.first()
                val currentGames = games.value
                gameRepository.calculateDataSizesBatch(currentGames, sdBase)
                refresh()
            } finally {
                _isRecalculating.value = false
            }
        }
    }

    fun mountAll() {
        app.mountx.service.MountService.startMountAll(context)
        refresh()
    }

    fun unmountAll() {
        app.mountx.service.MountService.startUnmountAll(context)
        refresh()
    }

    fun toggleMount(game: GameEntry) {
        if (_pendingOperations.value.contains(game.packageName)) return
        _pendingOperations.update { it + game.packageName }
        viewModelScope.launch {
            try {
                val sdBase = appPreferences.sdBasePath.first()
                if (game.mountStatus == MountStatus.MOUNTED) {
                    gameRepository.unmountGame(game) { prog ->
                        _operationProgress.value = prog
                        mountNotificationManager.postOperationProgressNotification(prog)
                    }
                } else {
                    gameRepository.mountGame(game, sdBase) { prog ->
                        _operationProgress.value = prog
                        mountNotificationManager.postOperationProgressNotification(prog)
                    }
                }
                refresh()
            } finally {
                _pendingOperations.update { it - game.packageName }
            }
        }
    }

    fun migrateGame(game: GameEntry) {
        viewModelScope.launch {
            val sdBase = appPreferences.sdBasePath.first()
            val rawPoints = if (game.mountPoints.isNotEmpty()) game.mountPoints else gameRepository.synthesizeLegacyMountPoints(game, sdBase)
            val points = if (rawPoints.none { it.enabled }) rawPoints.map { it.copy(enabled = true) } else rawPoints
            migrateGameWithOptions(game, points, sdBase)
        }
    }

    fun migrateGameWithOptions(
        game: GameEntry,
        selectedPoints: List<MountPointConfig>,
        targetBase: String,
        conflictStrategy: app.mountx.data.model.ConflictStrategy? = null
    ) {
        if (_pendingOperations.value.contains(game.packageName)) return
        _pendingOperations.update { it + game.packageName }
        viewModelScope.launch {
            try {
                val activePoints = selectedPoints.map { it.copy(enabled = true) }
                val effectiveStrategy = conflictStrategy ?: appPreferences.conflictStrategy.first()

                // Force stop active process before migration
                RootShell.exec("am force-stop \"${game.packageName}\" 2>/dev/null")

                // Unmount if currently mounted to prevent cyclic file locks
                if (game.mountStatus == MountStatus.MOUNTED) {
                    gameRepository.unmountGame(game) { prog ->
                        _operationProgress.value = prog
                    }
                }

                val result = storageRepository.moveGameMountPoints(
                    packageName = game.packageName,
                    mountPoints = activePoints,
                    direction = app.mountx.data.model.MoveDirection.TO_SD,
                    sdBase = targetBase,
                    conflictStrategy = effectiveStrategy,
                    onProgress = { prog ->
                        _operationProgress.value = prog
                        mountNotificationManager.postOperationProgressNotification(prog)
                    }
                )
                if (result.isSuccess) {
                    val currentPoints = if (game.mountPoints.isNotEmpty()) game.mountPoints else activePoints
                    val existingUpdated = currentPoints.map { pt ->
                        val moved = activePoints.firstOrNull { it.id == pt.id || it.category == pt.category }
                        if (moved != null) moved.copy(enabled = true) else pt
                    }
                    val missing = activePoints.filter { ap ->
                        existingUpdated.none { it.id == ap.id || it.category == ap.category }
                    }
                    val updated = game.copy(
                        mountPoints = existingUpdated + missing,
                        mountStatus = MountStatus.MOUNTED,
                        isEnabled = true
                    )
                    gameRepository.updateGame(updated)
                    gameRepository.mountGame(updated, targetBase) { prog ->
                        _operationProgress.value = prog
                    }
                }
                refresh()
            } finally {
                _pendingOperations.update { it - game.packageName }
            }
        }
    }

    suspend fun isGameRunning(packageName: String): Boolean {
        return gameRepository.isGameRunning(packageName)
    }

    fun syncOutdatedModule() {
        if (_isSyncingModule.value) return
        viewModelScope.launch {
            _isSyncingModule.value = true
            try {
                val res = app.mountx.root.ModuleManager.installModuleDirectly(context)
                if (res.isSuccess) {
                    _moduleSyncToast.value = context.getString(
                        R.string.dashboard_module_sync_done,
                        app.mountx.BuildConfig.VERSION_NAME
                    )
                    mountNotificationManager.syncActiveMountNotification()
                } else {
                    _moduleSyncToast.value = res.exceptionOrNull()?.message ?: "Sync failed"
                }
            } finally {
                _isSyncingModule.value = false
                refresh(force = true)
            }
        }
    }

    fun openAppUpdateCheck() {
        viewModelScope.launch {
            val res = updateChecker.checkForUpdate(force = true)
            if (res.isSuccess) {
                val info = res.getOrNull()
                if (info != null && (info.isUpdateAvailable || info.latestVersion.isNotBlank())) {
                    _availableAppUpdate.value = info
                }
            } else {
                _moduleSyncToast.value = res.exceptionOrNull()?.message ?: context.getString(R.string.update_check_failed)
            }
        }
    }

    fun dismissAppUpdateDialog() {
        if (!_isUpdatingApp.value) {
            _availableAppUpdate.value = null
            _appUpdateStatusText.value = null
        }
    }

    fun installAppUpdateNow(info: app.mountx.data.model.UpdateInfo, onFallbackBrowser: (String) -> Unit) {
        if (_isUpdatingApp.value) return
        viewModelScope.launch {
            _isUpdatingApp.value = true
            val res = updateChecker.downloadAndInstallUpdate(context, info) { status ->
                _appUpdateStatusText.value = status
            }
            _isUpdatingApp.value = false
            if (res.isSuccess) {
                _moduleSyncToast.value = context.getString(R.string.update_install_success, info.latestVersion)
                _availableAppUpdate.value = null
                _appUpdateStatusText.value = null
                refresh(force = true)
            } else {
                val err = res.exceptionOrNull()?.message ?: "error"
                _moduleSyncToast.value = context.getString(R.string.update_install_failed_fallback, err)
                _availableAppUpdate.value = null
                _appUpdateStatusText.value = null
                onFallbackBrowser(info.downloadUrl)
            }
        }
    }

    fun directMountWithOptions(game: GameEntry, selectedPoints: List<MountPointConfig>, targetBase: String) {
        if (_pendingOperations.value.contains(game.packageName)) return
        _pendingOperations.update { it + game.packageName }
        viewModelScope.launch {
            try {
                val activePoints = selectedPoints.map { it.copy(enabled = true) }
                _operationProgress.value = OperationProgress(
                    type = OperationType.MOUNT,
                    title = context.getString(R.string.op_direct_mount_title),
                    subtitle = context.getString(R.string.op_game_categories_subtitle, game.displayName, activePoints.size),
                    progressPercent = 0.1f
                )
                gameRepository.directMountGame(game, activePoints, targetBase) { prog ->
                    _operationProgress.value = prog
                }
                refresh()
            } finally {
                _pendingOperations.update { it - game.packageName }
            }
        }
    }
}
