package app.mountx.ui.apps

import app.mountx.R

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.mountx.data.catalog.DiscoveredGame
import app.mountx.data.model.ConflictStrategy
import app.mountx.data.model.AppStorageBreakdown
import app.mountx.data.model.AppEntry
import app.mountx.data.model.GameEntry
import app.mountx.data.model.InstalledAppInfo
import app.mountx.data.model.InternalMigrationMethod
import app.mountx.data.model.MigrationTarget
import app.mountx.data.model.MountMode
import app.mountx.data.model.MountStatus
import app.mountx.data.model.MoveDirection
import app.mountx.data.model.OperationProgress
import app.mountx.data.model.OperationType
import app.mountx.data.repository.AppRepository
import app.mountx.data.repository.StorageRepository
import app.mountx.root.MountManager
import app.mountx.root.RootShell
import app.mountx.util.AppPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class GameFilterStatus {
    ALL,
    MOUNTED,
    UNMOUNTED
}

enum class GameSortOption {
    SIZE_DESC,
    NAME_ASC
}

@HiltViewModel
class AppsViewModel @Inject constructor(
    private val appRepository: AppRepository,
    private val storageRepository: StorageRepository,
    private val appPreferences: AppPreferences,
    private val systemSyncMonitor: app.mountx.service.SystemSyncMonitor,
    private val mountNotificationManager: app.mountx.service.MountNotificationManager,
    private val diagnosticManager: app.mountx.data.diagnostics.DiagnosticManager,
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val gameRepository get() = appRepository

    val apps: StateFlow<List<AppEntry>> = appRepository.observeApps()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val games: StateFlow<List<AppEntry>> get() = apps

    fun removeApp(packageName: String, restoreToInternal: Boolean) {
        removeGameWithOption(context, packageName, restoreToInternal)
    }

    private val _discoveredGames = MutableStateFlow<List<DiscoveredGame>>(emptyList())
    val discoveredGames: StateFlow<List<DiscoveredGame>> = _discoveredGames.asStateFlow()

    private val _sdApkStatuses = MutableStateFlow<Map<String, app.mountx.root.SdApkInstallStatus>>(emptyMap())
    val sdApkStatuses: StateFlow<Map<String, app.mountx.root.SdApkInstallStatus>> = _sdApkStatuses.asStateFlow()

    private val _suspendedPackages = MutableStateFlow<Set<String>>(emptySet())
    val suspendedPackages: StateFlow<Set<String>> = _suspendedPackages.asStateFlow()

    private val _unsuspendingPackage = MutableStateFlow<String?>(null)
    val unsuspendingPackage: StateFlow<String?> = _unsuspendingPackage.asStateFlow()

    private val _isImportingDiscovered = MutableStateFlow(false)
    val isImportingDiscovered: StateFlow<Boolean> = _isImportingDiscovered.asStateFlow()

    private val _importDiscoveredProgress = MutableStateFlow(Pair(0, 0))
    val importDiscoveredProgress: StateFlow<Pair<Int, Int>> = _importDiscoveredProgress.asStateFlow()

    private val _isRestructuring = MutableStateFlow(false)
    val isRestructuring: StateFlow<Boolean> = _isRestructuring.asStateFlow()

    private val _restructureProgressMessage = MutableStateFlow<String?>(null)
    val restructureProgressMessage: StateFlow<String?> = _restructureProgressMessage.asStateFlow()

    private val _availableDisks = MutableStateFlow<List<app.mountx.data.model.SdCardDiskInfo>>(storageRepository.getCachedDisks())
    val availableDisks: StateFlow<List<app.mountx.data.model.SdCardDiskInfo>> = _availableDisks.asStateFlow()

    val sdBasePath: StateFlow<String> = appPreferences.sdBasePath
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "/data/sdext2")

    private val _isScanningDisks = MutableStateFlow(false)
    val isScanningDisks: StateFlow<Boolean> = _isScanningDisks.asStateFlow()

    val internalStorageInfo: StateFlow<app.mountx.data.model.InternalStorageInfo?> = storageRepository.observeInternalStorage()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _candidateDirectories = MutableStateFlow<List<app.mountx.data.repository.CandidateDirectory>>(emptyList())
    val candidateDirectories: StateFlow<List<app.mountx.data.repository.CandidateDirectory>> = _candidateDirectories.asStateFlow()

    private val _isScanningCandidates = MutableStateFlow(false)
    val isScanningCandidates: StateFlow<Boolean> = _isScanningCandidates.asStateFlow()

    private val _isScanningDiscovered = MutableStateFlow(false)
    val isScanningDiscovered: StateFlow<Boolean> = _isScanningDiscovered.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _pendingOperations = MutableStateFlow<Set<String>>(emptySet())
    val pendingOperations: StateFlow<Set<String>> = _pendingOperations.asStateFlow()

    private val _selectedGameForDetail = MutableStateFlow<GameEntry?>(null)
    val selectedGameForDetail: StateFlow<GameEntry?> = _selectedGameForDetail.asStateFlow()

    fun selectGameForDetail(game: GameEntry?) {
        _selectedGameForDetail.value = game
    }

    init {
        loadAvailableDisks()
        viewModelScope.launch {
            systemSyncMonitor.events.collect { event ->
                when (event) {
                    is app.mountx.service.SystemSyncEvent.StorageMounted,
                    is app.mountx.service.SystemSyncEvent.StorageDisconnected,
                    is app.mountx.service.SystemSyncEvent.DiskError,
                    is app.mountx.service.SystemSyncEvent.DiskHealthRestored,
                    is app.mountx.service.SystemSyncEvent.RefreshAll -> {
                        refresh()
                    }
                    is app.mountx.service.SystemSyncEvent.PackageInstalled,
                    is app.mountx.service.SystemSyncEvent.PackageRemoved -> {
                        appRepository.invalidateInstalledAppsCache()
                        loadInstalledApps(force = true)
                        refresh()
                    }
                }
            }
        }
    }

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _filterStatus = MutableStateFlow(GameFilterStatus.ALL)
    val filterStatus: StateFlow<GameFilterStatus> = _filterStatus.asStateFlow()

    private val _sortOption = MutableStateFlow(GameSortOption.SIZE_DESC)
    val sortOption: StateFlow<GameSortOption> = _sortOption.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _isRefreshingInstalledApps = MutableStateFlow(false)
    val isRefreshingInstalledApps: StateFlow<Boolean> = _isRefreshingInstalledApps.asStateFlow()

    private val _isMovingData = MutableStateFlow(false)
    val isMovingData: StateFlow<Boolean> = _isMovingData.asStateFlow()

    private val _moveMessage = MutableStateFlow<String?>(null)
    val moveMessage: StateFlow<String?> = _moveMessage.asStateFlow()

    private val _storageBreakdown = MutableStateFlow<Pair<Long, Long>>(Pair(0L, 0L))
    val storageBreakdown: StateFlow<Pair<Long, Long>> = _storageBreakdown.asStateFlow()

    private val _storageBreakdownMap = MutableStateFlow<Map<String, AppStorageBreakdown>>(emptyMap())
    private val _activePackageName = MutableStateFlow<String?>(null)

    private val _detailedStorage = MutableStateFlow<AppStorageBreakdown?>(null)
    val detailedStorage: StateFlow<AppStorageBreakdown?> = _detailedStorage.asStateFlow()

    private val _appHealth = MutableStateFlow<app.mountx.data.diagnostics.AppHealthTelemetry?>(null)
    val appHealth: StateFlow<app.mountx.data.diagnostics.AppHealthTelemetry?> = _appHealth.asStateFlow()

    private val _operationProgress = MutableStateFlow<OperationProgress?>(null)
    val operationProgress: StateFlow<OperationProgress?> = _operationProgress.asStateFlow()

    fun clearOperationProgress() {
        _operationProgress.value = null
        mountNotificationManager.cancelOperationProgressNotification()
    }

    fun cancelOperation() {
        viewModelScope.launch {
            storageRepository.cancelCurrentOperation()
        }
    }

    fun clearDetailedStorage() {
        _activePackageName.value = null
        _detailedStorage.value = null
        _appHealth.value = null
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setFilterStatus(status: GameFilterStatus) {
        _filterStatus.value = status
    }

    fun setSortOption(option: GameSortOption) {
        _sortOption.value = option
    }

    fun loadInstalledApps(force: Boolean = false) {
        if (!force && _installedApps.value.isNotEmpty()) return
        viewModelScope.launch {
            if (force) {
                appRepository.invalidateInstalledAppsCache()
            }
            val apps = gameRepository.getInstalledApps(context, force = force)
            _installedApps.value = apps
            // Background pre-warming of all app icons into memory cache
            app.mountx.ui.components.AppIconManager.prewarmIcons(context, apps.map { it.packageName })
        }
    }

    fun refreshInstalledApps() {
        viewModelScope.launch {
            app.mountx.util.AppLogger.info("AppsViewModel", "Refreshing installed apps...")
            _isRefreshingInstalledApps.value = true
            try {
                appRepository.invalidateInstalledAppsCache()
                val apps = gameRepository.getInstalledApps(context, force = true)
                _installedApps.value = apps
                app.mountx.ui.components.AppIconManager.prewarmIcons(context, apps.map { it.packageName })
                app.mountx.util.AppLogger.info("AppsViewModel", "Installed apps refreshed: ${apps.size} apps found")
            } catch (e: Exception) {
                app.mountx.util.AppLogger.error("AppsViewModel", "Failed to refresh installed apps: ${e.message}")
            } finally {
                _isRefreshingInstalledApps.value = false
            }
        }
    }

    fun loadStorageBreakdown(packageName: String, force: Boolean = false) {
        _activePackageName.value = packageName
        val cached = _storageBreakdownMap.value[packageName]
        if (cached != null && cached.totalBytes > 0L && !force) {
            _detailedStorage.value = cached
            _storageBreakdown.value = Pair(cached.ext1Bytes, cached.ext2Bytes)
            viewModelScope.launch {
                _appHealth.value = diagnosticManager.getAppHealth(packageName)
            }
            return
        }
        // When switching to a new package without cache, clear detailedStorage to avoid stale cross-game data leak
        _detailedStorage.value = null
        _appHealth.value = null
        viewModelScope.launch {
            try {
                app.mountx.util.AppLogger.info("GamesVM", "loadStorageBreakdown started for $packageName")
                val sdBase = appPreferences.sdBasePath.first()
                app.mountx.util.AppLogger.info("GamesVM", "sdBase: $sdBase")
                val breakdown = gameRepository.getDetailedStorageBreakdown(context, packageName, sdBase)
                app.mountx.util.AppLogger.info("GamesVM", "breakdown: total=${breakdown.totalBytes}, ext1=${breakdown.ext1Bytes}, ext2=${breakdown.ext2Bytes}, data=${breakdown.ext1DataBytes}")
                _storageBreakdownMap.update { it + (packageName to breakdown) }
                if (_activePackageName.value == packageName) {
                    _detailedStorage.value = breakdown
                    _storageBreakdown.value = Pair(breakdown.ext1Bytes, breakdown.ext2Bytes)
                }
                _appHealth.value = diagnosticManager.getAppHealth(packageName)
            } catch (e: Exception) {
                app.mountx.util.AppLogger.error("GamesVM", "loadStorageBreakdown failed for $packageName: ${e.message}")
            }
        }
    }

    private val _isRefreshingDetail = MutableStateFlow(false)
    val isRefreshingDetail: StateFlow<Boolean> = _isRefreshingDetail.asStateFlow()

    fun refreshAppDetail(packageName: String, displayName: String) {
        viewModelScope.launch {
            _isRefreshingDetail.value = true
            try {
                val sdBase = appPreferences.sdBasePath.first()
                // 1. Force reload detailed storage breakdown and update Room DB dataSizeBytes in 1 pass
                val breakdown = gameRepository.getDetailedStorageBreakdown(context, packageName, sdBase)
                _storageBreakdownMap.update { it + (packageName to breakdown) }
                if (_activePackageName.value == packageName) {
                    _detailedStorage.value = breakdown
                    _storageBreakdown.value = Pair(breakdown.ext1Bytes, breakdown.ext2Bytes)
                }
                // 2. Rescan candidate directories if candidate list is active
                if (_candidateDirectories.value.isNotEmpty()) {
                    _candidateDirectories.value = gameRepository.scanCandidateDirectories(packageName, displayName, sdBase)
                }
                // 3. Sync mount status without global multi-app rescan
                gameRepository.refreshMountStatuses()
                // 4. Update live health telemetry & suspended state
                _appHealth.value = diagnosticManager.getAppHealth(packageName)
                val isSusp = app.mountx.root.AppPackageInspector.isPackageSuspendedFast(context, packageName) ||
                    app.mountx.root.AppPackageInspector.isPackageSuspendedRoot(packageName)
                _suspendedPackages.update { cur ->
                    if (isSusp) cur + packageName else cur - packageName
                }
            } catch (e: Exception) {
                app.mountx.util.AppLogger.error("GamesVM", "refreshAppDetail failed for $packageName: ${e.message}")
            } finally {
                _isRefreshingDetail.value = false
            }
        }
    }

    fun updateGameMode(packageName: String, mode: MountMode) {
        viewModelScope.launch {
            gameRepository.updateGameMode(packageName, mode)
        }
    }

    fun addGame(packageName: String, displayName: String, mode: MountMode) {
        viewModelScope.launch {
            gameRepository.addGame(packageName, displayName, mode)
            val sdBase = appPreferences.sdBasePath.first()
            gameRepository.calculateDataSize(packageName, sdBase)
        }
    }

    private val _isRestoring = MutableStateFlow(false)
    val isRestoring: StateFlow<Boolean> = _isRestoring.asStateFlow()
    private val _isUnmounting = MutableStateFlow(false)
    val isUnmounting: StateFlow<Boolean> = _isUnmounting.asStateFlow()
    private val _isPurging = MutableStateFlow(false)
    val isPurging: StateFlow<Boolean> = _isPurging.asStateFlow()
    private val _restoreProgress = MutableStateFlow(0f)
    val restoreProgress: StateFlow<Float> = _restoreProgress.asStateFlow()
    private val _restoreMessage = MutableStateFlow("")
    val restoreMessage: StateFlow<String> = _restoreMessage.asStateFlow()

    fun purgeGamePermanently(
        context: Context,
        packageName: String,
        onComplete: ((Boolean, String?) -> Unit)? = null
    ) {
        if (_pendingOperations.value.contains(packageName)) return
        _pendingOperations.update { it + packageName }
        viewModelScope.launch {
            try {
                _isRestoring.value = false
                _isUnmounting.value = false
                _isPurging.value = true
                _restoreProgress.value = 0f
                _restoreMessage.value = context.getString(app.mountx.R.string.dialog_delete_purging_desc)
                val sdBase = appPreferences.sdBasePath.first()
                val result = gameRepository.purgeGamePermanently(
                    context = context,
                    packageName = packageName,
                    sdBase = sdBase
                ) { progress, msg ->
                    _restoreProgress.value = progress
                    _restoreMessage.value = msg
                }
                _isPurging.value = false
                _restoreProgress.value = 0f
                _restoreMessage.value = ""
                _storageBreakdownMap.update { it - packageName }
                refresh()
                scanDiscoveredGames()
                onComplete?.invoke(result.isSuccess, result.exceptionOrNull()?.message)
            } finally {
                _pendingOperations.update { it - packageName }
            }
        }
    }

    fun removeGame(packageName: String) {
        viewModelScope.launch {
            val sdBase = appPreferences.sdBasePath.first()
            gameRepository.removeGame(packageName, sdBase)
            refresh()
        }
    }

    fun removeGameWithOption(
        context: Context,
        packageName: String,
        restoreToInternal: Boolean,
        onComplete: ((Boolean, String?) -> Unit)? = null
    ) {
        if (_pendingOperations.value.contains(packageName)) return
        _pendingOperations.update { it + packageName }
        viewModelScope.launch {
            try {
                if (restoreToInternal) {
                    _isRestoring.value = true
                    _isUnmounting.value = false
                } else {
                    _isRestoring.value = false
                    _isUnmounting.value = true
                }
                _restoreProgress.value = 0f
                _restoreMessage.value = ""
                val sdBase = appPreferences.sdBasePath.first()
                val result = gameRepository.removeGameWithOption(
                    context = context,
                    packageName = packageName,
                    restoreToInternal = restoreToInternal,
                    sdBase = sdBase
                ) { progress, msg ->
                    _restoreProgress.value = progress
                    _restoreMessage.value = msg
                }
                _isRestoring.value = false
                _isUnmounting.value = false
                _restoreProgress.value = 0f
                _restoreMessage.value = ""
                _storageBreakdownMap.update { it - packageName }
                refresh()
                onComplete?.invoke(result.isSuccess, result.exceptionOrNull()?.message)
            } finally {
                _pendingOperations.update { it - packageName }
            }
        }
    }

    fun toggleMount(game: GameEntry) {
        if (game.mountStatus == app.mountx.data.model.MountStatus.MOUNTED) {
            unmountGame(game)
        } else {
            mountGame(game)
        }
    }

    fun mountGame(game: GameEntry) {
        if (_pendingOperations.value.contains(game.packageName)) return
        _pendingOperations.update { it + game.packageName }
        viewModelScope.launch {
            try {
                val sdBase = appPreferences.sdBasePath.first()
                gameRepository.mountGame(game, sdBase) { prog ->
                    _operationProgress.value = prog
                    mountNotificationManager.postOperationProgressNotification(prog)
                }
                val breakdown = gameRepository.getDetailedStorageBreakdown(context, game.packageName, sdBase)
                _storageBreakdownMap.update { it + (game.packageName to breakdown) }
                if (_activePackageName.value == game.packageName) {
                    _detailedStorage.value = breakdown
                    _storageBreakdown.value = Pair(breakdown.ext1Bytes, breakdown.ext2Bytes)
                }
                refresh()
            } finally {
                _pendingOperations.update { it - game.packageName }
            }
        }
    }

    fun unmountGame(game: GameEntry) {
        if (_pendingOperations.value.contains(game.packageName)) return
        _pendingOperations.update { it + game.packageName }
        viewModelScope.launch {
            try {
                gameRepository.unmountGame(game) { prog ->
                    _operationProgress.value = prog
                    mountNotificationManager.postOperationProgressNotification(prog)
                }
                val sdBase = appPreferences.sdBasePath.first()
                val breakdown = gameRepository.getDetailedStorageBreakdown(context, game.packageName, sdBase)
                _storageBreakdownMap.update { it + (game.packageName to breakdown) }
                if (_activePackageName.value == game.packageName) {
                    _detailedStorage.value = breakdown
                    _storageBreakdown.value = Pair(breakdown.ext1Bytes, breakdown.ext2Bytes)
                }
                refresh()
            } finally {
                _pendingOperations.update { it - game.packageName }
            }
        }
    }

    fun mountAllGames() {
        app.mountx.service.MountService.startMountAll(context)
        refresh()
    }

    fun unmountAllGames() {
        app.mountx.service.MountService.startUnmountAll(context)
        refresh()
    }

    fun refreshSizes() {
        viewModelScope.launch {
            val sdBase = appPreferences.sdBasePath.first()
            games.value.forEach { g ->
                gameRepository.calculateDataSize(g.packageName, sdBase)
            }
        }
    }

    fun loadAvailableDisks(force: Boolean = false) {
        viewModelScope.launch {
            val sdBase = appPreferences.sdBasePath.first()
            val detected = storageRepository.detectPartitions(sdBase, force = force)
            _availableDisks.value = storageRepository.getAllDisks(sdBase, detected, force = force)
        }
    }

    fun refreshDisks() {
        viewModelScope.launch {
            _isScanningDisks.value = true
            try {
                val sdBase = appPreferences.sdBasePath.first()
                val detected = storageRepository.detectPartitions(sdBase, force = true)
                _availableDisks.value = storageRepository.getAllDisks(sdBase, detected, force = true)
            } finally {
                _isScanningDisks.value = false
            }
        }
    }

    fun quickMountPartition(partition: app.mountx.data.model.PartitionInfo) {
        viewModelScope.launch {
            val sdBase = appPreferences.sdBasePath.first()
            storageRepository.mountPartition(partition, sdBase)
            val detected = storageRepository.detectPartitions(sdBase)
            _availableDisks.value = storageRepository.getAllDisks(sdBase, detected)
        }
    }

    fun quickMountDisk(disk: app.mountx.data.model.SdCardDiskInfo) {
        viewModelScope.launch {
            val sdBase = appPreferences.sdBasePath.first()
            storageRepository.mountAllPartitions(disk, sdBase)
            val detected = storageRepository.detectPartitions(sdBase)
            _availableDisks.value = storageRepository.getAllDisks(sdBase, detected)
        }
    }

    fun refresh() {
        viewModelScope.launch {
            _isRefreshing.value = true
            try {
                val sdBase = appPreferences.sdBasePath.first()
                loadAvailableDisks(force = true)
                gameRepository.refreshMountStatuses()
                gameRepository.calculateDataSizesBatch(games.value, sdBase)
                val activePkg = _activePackageName.value ?: _selectedGameForDetail.value?.packageName
                if (!activePkg.isNullOrBlank()) {
                    refreshActiveAppUiState(activePkg, sdBase, refreshStatusFirst = false)
                }
                scanDiscoveredGames()
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    suspend fun isGameRunning(packageName: String): Boolean {
        return appRepository.isGameRunning(packageName)
    }

    private suspend fun verifyAndMountAfterMigration(game: GameEntry, sdBase: String): Boolean {
        val mountRes = gameRepository.mountGame(game, sdBase) { prog ->
            _operationProgress.value = prog
            mountNotificationManager.postOperationProgressNotification(prog)
        }
        if (mountRes.isSuccess) {
            gameRepository.syncModuleGamelist()
            refreshActiveAppUiState(game.packageName, sdBase)
            _moveMessage.value = "SUCCESS"
            return true
        }
        val errMsg = mountRes.exceptionOrNull()?.message ?: context.getString(R.string.op_err_mount_failed)
        refreshActiveAppUiState(game.packageName, sdBase)
        _moveMessage.value = errMsg
        val failedProg = OperationProgress(
            type = OperationType.MOUNT,
            title = context.getString(R.string.op_err_mount_failed),
            subtitle = game.packageName,
            isFinished = true,
            isSuccess = false,
            errorMessage = errMsg
        )
        _operationProgress.value = failedProg
        mountNotificationManager.postOperationProgressNotification(failedProg)
        return false
    }

    private suspend fun refreshActiveAppUiState(
        packageName: String,
        sdBase: String,
        refreshStatusFirst: Boolean = true
    ) {
        if (refreshStatusFirst) {
            gameRepository.refreshMountStatuses()
        }
        gameRepository.calculateDataSize(packageName, sdBase)
        val breakdown = gameRepository.getDetailedStorageBreakdown(context, packageName, sdBase)
        _storageBreakdownMap.update { it + (packageName to breakdown) }
        if (_activePackageName.value == packageName || _selectedGameForDetail.value?.packageName == packageName) {
            _detailedStorage.value = breakdown
            _storageBreakdown.value = Pair(breakdown.ext1Bytes, breakdown.ext2Bytes)
            gameRepository.getGame(packageName)?.let { refreshed ->
                _selectedGameForDetail.value = refreshed
            }
            _appHealth.value = diagnosticManager.getAppHealth(packageName)
        }
    }

    private suspend fun refreshAppStateAfterOp(packageName: String, sdBase: String) {
        refreshActiveAppUiState(packageName, sdBase)
        gameRepository.syncDiskCatalog(sdBase)
    }

    fun moveMountPoints(
        packageName: String,
        mountPoints: List<app.mountx.data.model.MountPointConfig>,
        direction: MoveDirection,
        targetDiskBase: String? = null,
        conflictStrategy: ConflictStrategy? = null,
        initialEntry: GameEntry? = null
    ) {
        if (_pendingOperations.value.contains(packageName)) return
        _pendingOperations.update { it + packageName }
        viewModelScope.launch {
            try {
                _isMovingData.value = true
                _moveMessage.value = null
                val defaultSdBase = appPreferences.sdBasePath.first()
                val sdBase = targetDiskBase ?: defaultSdBase
                val effectiveConflictStrategy = conflictStrategy ?: appPreferences.conflictStrategy.first()
                var game = gameRepository.getGame(packageName) ?: games.value.firstOrNull { it.packageName == packageName }
                if (game == null && initialEntry != null) {
                    gameRepository.addGame(
                        packageName = initialEntry.packageName,
                        displayName = initialEntry.displayName,
                        mode = MountMode.PKG,
                        mountPoints = initialEntry.mountPoints,
                        initialSizeBytes = initialEntry.dataSizeBytes
                    )
                    game = gameRepository.getGame(packageName) ?: initialEntry
                }
                val rawPoints = if (mountPoints.isNotEmpty()) mountPoints else {
                    game?.let { gameRepository.synthesizeLegacyMountPoints(it, sdBase) } ?: emptyList()
                }
                val basePoints = if (direction == MoveDirection.TO_SD && rawPoints.none { it.enabled }) {
                    rawPoints.map { it.copy(enabled = true) }
                } else {
                    rawPoints
                }
                val sdInspection = if (direction == MoveDirection.TO_SD) storageRepository.inspectStorageTarget(sdBase) else null
                val effectivePoints = basePoints.map { pt ->
                    if (direction == MoveDirection.TO_SD && pt.isInternalSandboxOrPackageCategory() && sdInspection != null) {
                        val useContainer = when (pt.migrationMethod) {
                            InternalMigrationMethod.AUTO -> sdInspection.isNonPosix
                            InternalMigrationMethod.NATIVE_FOLDER -> false
                            InternalMigrationMethod.CONTAINER_IMG -> true
                        }
                        val targetSrc = if (useContainer) {
                            pt.containerImgPath?.ifBlank { null } ?: pt.resolveContainerImgPath(sdBase, packageName)
                        } else {
                            pt.resolveNativeFolderPath(sdBase, packageName)
                        }
                        pt.copy(
                            sourcePath = targetSrc,
                            isVirtualContainer = useContainer,
                            containerImgPath = if (useContainer) targetSrc else null
                        )
                    } else {
                        pt
                    }
                }

                // Determine upfront whether VFS mounting must run after copy so we don't flash "Done" prematurely
                val needsPostMigrationMount = direction == MoveDirection.TO_SD ||
                    (game?.mountPoints?.any { pt -> pt.enabled && effectivePoints.none { it.isSameTargetAs(pt) } } == true)

                // Flag migration in progress to prevent background watchdog auto-recovery from interfering
                RootShell.exec("touch /dev/.mountx_migrating")

                // Force stop active process cleanly (exact package match, never substring pkill -f)
                RootShell.exec("am force-stop \"$packageName\" 2>/dev/null")

                // Always unmount from runtime namespaces first before moving data in either direction
                // to avoid circular reading/writing across bind mounts
                if (game != null) {
                    gameRepository.unmountGame(game) { prog ->
                        val heldProg = if (prog.isFinished && prog.isSuccess) {
                            prog.copy(isFinished = false, progressPercent = 0.01f)
                        } else {
                            prog
                        }
                        _operationProgress.value = heldProg
                    }
                }

                val result = storageRepository.moveGameMountPoints(
                    packageName = packageName,
                    mountPoints = effectivePoints,
                    direction = direction,
                    sdBase = sdBase,
                    conflictStrategy = effectiveConflictStrategy,
                    onProgress = { prog ->
                        val adjustedProg = if (needsPostMigrationMount && prog.isFinished && prog.isSuccess) {
                            prog.copy(isFinished = false, progressPercent = 0.96f)
                        } else {
                            prog
                        }
                        _operationProgress.value = adjustedProg
                        mountNotificationManager.postOperationProgressNotification(adjustedProg)
                    }
                )
                _isMovingData.value = false
                if (result.isSuccess) {
                    var latestGame = gameRepository.getGame(packageName) ?: game ?: games.value.firstOrNull { it.packageName == packageName }
                    if (latestGame == null && direction == MoveDirection.TO_SD) {
                        val seededPoints = effectivePoints.map { it.copy(enabled = true) }
                        val fallbackDisplay = initialEntry?.displayName ?: packageName
                        gameRepository.addGame(
                            packageName = packageName,
                            displayName = fallbackDisplay,
                            mode = MountMode.PKG,
                            mountPoints = seededPoints,
                            initialSizeBytes = initialEntry?.dataSizeBytes ?: 0L
                        )
                        latestGame = gameRepository.getGame(packageName) ?: GameEntry(
                            packageName = packageName,
                            displayName = fallbackDisplay,
                            mode = MountMode.PKG,
                            mountStatus = MountStatus.UNMOUNTED,
                            isEnabled = true,
                            mountPoints = seededPoints
                        )
                    }

                    if (latestGame != null) {
                        if (direction == MoveDirection.TO_INTERNAL) {
                            // Mark moved points as disabled, keep remaining enabled points mounted if any
                            val currentPoints = if (latestGame.mountPoints.isNotEmpty()) latestGame.mountPoints else effectivePoints
                            val updatedPoints = currentPoints.map { pt ->
                                val moved = effectivePoints.firstOrNull { it.isSameTargetAs(pt) }
                                if (moved != null) {
                                    moved.copy(enabled = false)
                                } else {
                                    pt
                                }
                            }
                            val allDisabled = updatedPoints.none { it.enabled }
                            val updated = latestGame.copy(
                                mountPoints = updatedPoints,
                                mountStatus = MountStatus.UNMOUNTED,
                                isEnabled = if (allDisabled) false else latestGame.isEnabled
                            )
                            gameRepository.updateGame(updated)

                            // Unmount ONLY the moved points across all namespaces (safely, without -f)
                            for (moved in effectivePoints) {
                                MountManager.sweepUnmountTarget(moved.targetPath)
                                val rel = MountManager.extractRelativePath(moved.targetPath)
                                if (rel.isNotBlank()) {
                                    val paths = mutableListOf<String>()
                                    for (uid in MountManager.getActiveUserIds()) {
                                        for (ns in MountManager.getTargetNamespaces(uid)) {
                                            paths.add("$ns/$rel")
                                        }
                                    }
                                    MountManager.unmountSafeAcrossNamespaces(paths)
                                }
                            }

                            if (effectivePoints.any { it.resolveCategory() == app.mountx.data.model.MountPointCategory.APP_PACKAGE && !it.isLibTarget() }) {
                                RootShell.exec("rm -rf \"$sdBase/.mountx/apk_backup/$packageName\" 2>/dev/null")
                            }

                            // If there are still remaining enabled points, verify & keep them actively mounted
                            if (!allDisabled) {
                                verifyAndMountAfterMigration(updated, sdBase)
                            } else {
                                MountManager.sweepUnmountPackage(packageName)
                                gameRepository.syncModuleGamelist()
                                refreshActiveAppUiState(packageName, sdBase)
                                _moveMessage.value = "SUCCESS"
                            }
                        } else {
                            // TO_SD: persist mountPoints first, then ONLY mark MOUNTED/SUCCESS if mountGame succeeds
                            val currentPoints = if (latestGame.mountPoints.isNotEmpty()) latestGame.mountPoints else effectivePoints
                            val existingUpdated = currentPoints.map { pt ->
                                val moved = effectivePoints.firstOrNull { it.isSameTargetAs(pt) }
                                if (moved != null) moved.copy(enabled = true) else pt
                            }
                            val missingPoints = effectivePoints.filter { ep ->
                                existingUpdated.none { it.isSameTargetAs(ep) }
                            }.map { it.copy(enabled = true) }
                            val finalPoints = existingUpdated + missingPoints
                            val updated = latestGame.copy(
                                mountPoints = if (finalPoints.isNotEmpty()) finalPoints else effectivePoints.map { it.copy(enabled = true) },
                                mountStatus = MountStatus.UNMOUNTED,
                                isEnabled = true
                            )
                            gameRepository.updateGame(updated)
                            if (effectivePoints.any { it.resolveCategory() == app.mountx.data.model.MountPointCategory.APP_PACKAGE && !it.isLibTarget() }) {
                                app.mountx.root.AppPackageInspector.ensureApkHardlinkBackup(packageName, sdBase)
                            }
                            verifyAndMountAfterMigration(updated, sdBase)
                        }
                    } else {
                        gameRepository.syncModuleGamelist()
                        refreshActiveAppUiState(packageName, sdBase)
                        _moveMessage.value = "SUCCESS"
                    }

                    gameRepository.syncDiskCatalog(sdBase)
                } else {
                    _moveMessage.value = result.exceptionOrNull()?.message ?: context.getString(R.string.op_err_move_failed)
                }
            } finally {
                _isMovingData.value = false
                _pendingOperations.update { it - packageName }
                RootShell.exec("rm -f /dev/.mountx_migrating 2>/dev/null")
                RootShell.exec("am force-stop \"$packageName\" 2>/dev/null")
            }
        }
    }

    fun directMount(
        packageName: String,
        points: List<app.mountx.data.model.MountPointConfig>,
        targetBase: String,
        initialEntry: GameEntry? = null
    ) {
        if (_pendingOperations.value.contains(packageName)) return
        _pendingOperations.update { it + packageName }
        viewModelScope.launch {
            try {
                var game = gameRepository.getGame(packageName) ?: games.value.firstOrNull { it.packageName == packageName }
                if (game == null && initialEntry != null) {
                    gameRepository.addGame(
                        packageName = initialEntry.packageName,
                        displayName = initialEntry.displayName,
                        mode = MountMode.PKG,
                        mountPoints = initialEntry.mountPoints,
                        initialSizeBytes = initialEntry.dataSizeBytes
                    )
                    game = gameRepository.getGame(packageName) ?: initialEntry
                }
                if (game == null) {
                    _moveMessage.value = context.getString(R.string.op_err_direct_mount_failed)
                    return@launch
                }
                _isMovingData.value = true
                val initialProgress = OperationProgress(
                    type = OperationType.MOUNT,
                    title = context.getString(R.string.op_direct_mount_title),
                    subtitle = context.getString(R.string.op_game_categories_subtitle, game.displayName, points.size),
                    progressPercent = 0.1f
                )
                _operationProgress.value = initialProgress
                mountNotificationManager.postOperationProgressNotification(initialProgress)

                val result = gameRepository.directMountGame(game, points, targetBase) { prog ->
                    _operationProgress.value = prog
                    mountNotificationManager.postOperationProgressNotification(prog)
                }

                _isMovingData.value = false
                if (result.isSuccess) {
                    gameRepository.syncModuleGamelist()
                    refreshActiveAppUiState(packageName, targetBase)
                    _moveMessage.value = "SUCCESS"
                    gameRepository.syncDiskCatalog(targetBase)
                } else {
                    val errMsg = result.exceptionOrNull()?.message ?: context.getString(R.string.op_err_direct_mount_failed)
                    _moveMessage.value = errMsg
                    val failedProg = OperationProgress(
                        type = OperationType.MOUNT,
                        title = context.getString(R.string.op_err_direct_mount_failed),
                        subtitle = packageName,
                        isFinished = true,
                        isSuccess = false,
                        errorMessage = errMsg
                    )
                    _operationProgress.value = failedProg
                    mountNotificationManager.postOperationProgressNotification(failedProg)
                    refreshAppStateAfterOp(packageName, targetBase)
                }
            } finally {
                _isMovingData.value = false
                _pendingOperations.update { it - packageName }
                RootShell.exec("rm -f /dev/.mountx_migrating 2>/dev/null")
            }
        }
    }

    fun refreshSdApkStatuses() {
        viewModelScope.launch {
            try {
                val sdBase = appPreferences.sdBasePath.first()
                val installedPkgs = _installedApps.value.map { it.packageName }.toSet()
                val uninstalledRegistered = games.value.filter { g ->
                    installedPkgs.isNotEmpty() && !installedPkgs.contains(g.packageName)
                }
                val orphans = _discoveredGames.value.filter { !it.isInstalledOnDevice }
                val candidates = mutableMapOf<String, List<app.mountx.data.model.MountPointConfig>>()
                uninstalledRegistered.forEach { candidates[it.packageName] = it.mountPoints }
                orphans.forEach { if (!candidates.containsKey(it.packageName)) candidates[it.packageName] = it.mountPoints }

                if (candidates.isEmpty()) {
                    if (_sdApkStatuses.value.isNotEmpty()) _sdApkStatuses.value = emptyMap()
                    return@launch
                }

                val map = mutableMapOf<String, app.mountx.root.SdApkInstallStatus>()
                for ((pkg, pts) in candidates) {
                    map[pkg] = gameRepository.inspectSdApkBundle(pkg, sdBase, pts)
                }
                _sdApkStatuses.value = map
                refreshSuspendedPackages()
            } catch (e: Exception) {
                app.mountx.util.AppLogger.warn("GamesVM", "refreshSdApkStatuses error: ${e.message}")
            }
        }
    }

    fun refreshSuspendedPackages() {
        viewModelScope.launch {
            try {
                val pkgs = apps.value.map { it.packageName }
                if (pkgs.isEmpty()) {
                    if (_suspendedPackages.value.isNotEmpty()) _suspendedPackages.value = emptySet()
                    return@launch
                }
                val fast = pkgs.filter { app.mountx.root.AppPackageInspector.isPackageSuspendedFast(context, it) }.toSet()
                val root = app.mountx.root.AppPackageInspector.querySuspendedPackagesRoot(pkgs)
                _suspendedPackages.value = fast + root
            } catch (e: Exception) {
                app.mountx.util.AppLogger.warn("GamesVM", "refreshSuspendedPackages error: ${e.message}")
            }
        }
    }

    fun unsuspendApp(packageName: String, onComplete: (Boolean, String?) -> Unit) {
        if (_unsuspendingPackage.value == packageName) return
        viewModelScope.launch {
            _unsuspendingPackage.value = packageName
            try {
                val res = app.mountx.root.AppPackageInspector.unsuspendPackage(packageName)
                if (res.isSuccess) {
                    _suspendedPackages.update { it - packageName }
                    onComplete(true, null)
                } else {
                    onComplete(false, res.exceptionOrNull()?.message)
                }
            } catch (e: Exception) {
                onComplete(false, e.message)
            } finally {
                if (_unsuspendingPackage.value == packageName) {
                    _unsuspendingPackage.value = null
                }
            }
        }
    }

    fun installAppFromSd(
        packageName: String,
        discoveredGame: DiscoveredGame? = null,
        onFinished: ((Boolean, String?) -> Unit)? = null
    ) {
        if (_pendingOperations.value.contains(packageName)) return
        _pendingOperations.update { it + packageName }
        viewModelScope.launch {
            try {
                _isMovingData.value = true
                val sdBase = appPreferences.sdBasePath.first()
                val result = gameRepository.installAppFromSd(
                    packageName = packageName,
                    sdBase = sdBase,
                    discoveredGame = discoveredGame
                ) { prog ->
                    _operationProgress.value = prog
                    mountNotificationManager.postOperationProgressNotification(prog)
                }
                _isMovingData.value = false
                if (result.isSuccess) {
                    val installedEntry = result.getOrThrow()
                    loadInstalledApps(force = true)
                    scanDiscoveredGames()
                    refreshActiveAppUiState(packageName, sdBase)
                    refreshSdApkStatuses()
                    val okMsg = context.getString(R.string.op_install_sd_apk_success, installedEntry.displayName)
                    _moveMessage.value = "SUCCESS"
                    onFinished?.invoke(true, okMsg)
                } else {
                    val errMsg = result.exceptionOrNull()?.message ?: context.getString(R.string.apk_install_err_pm_failed, "Unknown error")
                    _moveMessage.value = errMsg
                    val failedProg = OperationProgress(
                        type = OperationType.MOUNT,
                        title = context.getString(R.string.op_title_install_sd_apk),
                        subtitle = packageName,
                        isFinished = true,
                        isSuccess = false,
                        errorMessage = errMsg
                    )
                    _operationProgress.value = failedProg
                    mountNotificationManager.postOperationProgressNotification(failedProg)
                    onFinished?.invoke(false, errMsg)
                }
            } finally {
                _isMovingData.value = false
                _pendingOperations.update { it - packageName }
            }
        }
    }

    fun registerDiscoveredPendingGame(game: DiscoveredGame, onFinished: ((Boolean) -> Unit)? = null) {
        viewModelScope.launch {
            try {
                val sdBase = appPreferences.sdBasePath.first()
                val ok = gameRepository.registerDiscoveredPendingGame(game, sdBase).isSuccess
                if (ok) {
                    scanDiscoveredGames()
                    refreshSdApkStatuses()
                }
                onFinished?.invoke(ok)
            } catch (_: Exception) {
                onFinished?.invoke(false)
            }
        }
    }

    fun unmountMountPoints(
        packageName: String,
        points: List<app.mountx.data.model.MountPointConfig>
    ) {
        if (_pendingOperations.value.contains(packageName)) return
        _pendingOperations.update { it + packageName }
        viewModelScope.launch {
            try {
                val game = games.value.firstOrNull { it.packageName == packageName } ?: return@launch
                val initialProgress = OperationProgress(
                    type = OperationType.UNMOUNT,
                    title = context.getString(R.string.op_unmount_categories_title),
                    subtitle = context.getString(R.string.op_game_categories_subtitle, game.displayName, points.size),
                    progressPercent = 0.2f
                )
                _operationProgress.value = initialProgress
                mountNotificationManager.postOperationProgressNotification(initialProgress)

                val result = gameRepository.unmountMountPoints(game, points) { prog ->
                    _operationProgress.value = prog
                    mountNotificationManager.postOperationProgressNotification(prog)
                }

                val defaultSdBase = appPreferences.sdBasePath.first()
                refreshActiveAppUiState(packageName, defaultSdBase)
            } finally {
                _pendingOperations.update { it - packageName }
            }
        }
    }

    fun updateMountPoints(packageName: String, mountPoints: List<app.mountx.data.model.MountPointConfig>) {
        viewModelScope.launch {
            val game = games.value.firstOrNull { it.packageName == packageName } ?: return@launch
            val updated = game.copy(mountPoints = mountPoints)
            gameRepository.updateGame(updated)
        }
    }

    fun moveData(
        packageName: String,
        direction: MoveDirection,
        target: MigrationTarget = MigrationTarget.ALL,
        conflictStrategy: ConflictStrategy? = null
    ) {
        viewModelScope.launch {
            _isMovingData.value = true
            _moveMessage.value = null
            val sdBase = appPreferences.sdBasePath.first()
            val effectiveConflictStrategy = conflictStrategy ?: appPreferences.conflictStrategy.first()
            val game = games.value.firstOrNull { it.packageName == packageName }

            // Force stop active process before migration
            RootShell.exec("am force-stop \"$packageName\" 2>/dev/null")

            // Always unmount from runtime namespaces first before moving data in either direction
            if (game != null && game.mountStatus == MountStatus.MOUNTED) {
                gameRepository.unmountGame(game) { prog ->
                    _operationProgress.value = prog
                }
            }

            val result = storageRepository.moveGameData(
                packageName = packageName,
                direction = direction,
                target = target,
                sdBase = sdBase,
                conflictStrategy = effectiveConflictStrategy,
                onProgress = { prog ->
                    _operationProgress.value = prog
                    mountNotificationManager.postOperationProgressNotification(prog)
                }
            )
            _isMovingData.value = false
            if (result.isSuccess) {
                if (game != null) {
                    if (direction == MoveDirection.TO_INTERNAL) {
                        val disabledPoints = game.mountPoints.map { it.copy(enabled = false) }
                        val updated = game.copy(
                            mountPoints = disabledPoints,
                            mountStatus = MountStatus.UNMOUNTED,
                            isEnabled = false
                        )
                        gameRepository.updateGame(updated)
                        gameRepository.syncModuleConfig()
                        MountManager.sweepUnmountPackage(packageName)
                    } else {
                        val updated = game.copy(mountStatus = MountStatus.MOUNTED, isEnabled = true)
                        gameRepository.updateGame(updated)
                        gameRepository.mountGame(updated, sdBase) { prog ->
                            _operationProgress.value = prog
                        }
                    }
                }

                refreshActiveAppUiState(packageName, sdBase)
                _moveMessage.value = "SUCCESS"
                gameRepository.syncDiskCatalog(sdBase)
            } else {
                _moveMessage.value = result.exceptionOrNull()?.message ?: context.getString(R.string.op_err_move_failed)
            }
        }
    }

    fun clearMoveMessage() {
        _moveMessage.value = null
    }

    fun ensureDiscoveredGamesLoaded() {
        if (_discoveredGames.value.isEmpty() && !_isScanningDiscovered.value) {
            scanDiscoveredGames()
        }
    }

    fun scanDiscoveredGames() {
        viewModelScope.launch {
            _isScanningDiscovered.value = true
            try {
                val sdBase = appPreferences.sdBasePath.first()
                if (app.mountx.root.RootDetector.getRootAndModuleInfo().rootSolution != app.mountx.data.model.RootSolution.NONE &&
                    !RootShell.isMountpoint(sdBase)
                ) {
                    val configuredBlock = appPreferences.sdBlockDevice.first().trim()
                    val mountedDev = storageRepository.autoDiscoverAndMountSdBase(sdBase, configuredBlock)
                    if (!mountedDev.isNullOrBlank() && mountedDev != configuredBlock) {
                        appPreferences.setSdBlockDevice(mountedDev)
                        storageRepository.refreshStorage()
                    }
                }
                if (_installedApps.value.isEmpty()) {
                    val apps = gameRepository.getInstalledApps(context)
                    _installedApps.value = apps
                }
                val installedMap = _installedApps.value.associate { it.packageName to it.displayName }
                val discovered = gameRepository.scanMicroSdGames(sdBase, installedMap)
                _discoveredGames.value = discovered.filter { !it.isAlreadyRegistered && (it.hasDataOnSd || it.hasObbOnSd) }
            } finally {
                _isScanningDiscovered.value = false
            }
        }
    }

    fun importDiscoveredGame(game: DiscoveredGame, onFinished: ((Boolean) -> Unit)? = null) {
        if (_isImportingDiscovered.value) return
        viewModelScope.launch {
            _isImportingDiscovered.value = true
            _importDiscoveredProgress.value = Pair(1, 1)
            var success = false
            try {
                val sdBase = appPreferences.sdBasePath.first()
                val result = gameRepository.importDiscoveredGame(game, sdBase)
                success = result.isSuccess
                scanDiscoveredGames()
                refresh()
            } catch (e: Exception) {
                app.mountx.util.AppLogger.error("GamesVM", "importDiscoveredGame failed: ${e.message}")
            } finally {
                _isImportingDiscovered.value = false
                _importDiscoveredProgress.value = Pair(0, 0)
                onFinished?.invoke(success)
            }
        }
    }

    fun importAllDiscoveredGames(onFinished: ((count: Int) -> Unit)? = null) {
        if (_isImportingDiscovered.value) return
        viewModelScope.launch {
            val gamesToImport = _discoveredGames.value.toList()
            if (gamesToImport.isEmpty()) {
                onFinished?.invoke(0)
                return@launch
            }
            _isImportingDiscovered.value = true
            _importDiscoveredProgress.value = Pair(0, gamesToImport.size)
            var importedCount = 0
            try {
                val sdBase = appPreferences.sdBasePath.first()
                for ((index, g) in gamesToImport.withIndex()) {
                    _importDiscoveredProgress.value = Pair(index + 1, gamesToImport.size)
                    val result = gameRepository.importDiscoveredGame(g, sdBase)
                    if (result.isSuccess) {
                        importedCount++
                    }
                }
                scanDiscoveredGames()
                refresh()
            } catch (e: Exception) {
                app.mountx.util.AppLogger.error("GamesVM", "importAllDiscoveredGames failed: ${e.message}")
            } finally {
                _isImportingDiscovered.value = false
                _importDiscoveredProgress.value = Pair(0, 0)
                onFinished?.invoke(importedCount)
            }
        }
    }

    fun dismissDiscovered() {
        if (_isImportingDiscovered.value) return
        _discoveredGames.value = emptyList()
    }

    fun deleteDiscoveredGame(game: DiscoveredGame) {
        if (_isImportingDiscovered.value) return
        viewModelScope.launch {
            val sdBase = appPreferences.sdBasePath.first()
            gameRepository.deleteDiscoveredGame(game, sdBase)
            scanDiscoveredGames()
        }
    }

    fun deleteAllOrphanGames(orphans: List<DiscoveredGame>, onFinished: () -> Unit = {}) {
        if (_isImportingDiscovered.value) return
        viewModelScope.launch {
            val sdBase = appPreferences.sdBasePath.first()
            for (g in orphans) {
                gameRepository.deleteDiscoveredGame(g, sdBase)
            }
            scanDiscoveredGames()
            onFinished()
        }
    }

    fun restructureAllGames(games: List<DiscoveredGame>, onFinished: () -> Unit = {}) {
        viewModelScope.launch {
            _isRestructuring.value = true
            val sdBase = appPreferences.sdBasePath.first()
            for ((index, g) in games.withIndex()) {
                val prefix = "[${index + 1}/${games.size}] "
                gameRepository.restructureGame(g, sdBase) { _, msg ->
                    _restructureProgressMessage.value = "$prefix$msg"
                }
            }
            _restructureProgressMessage.value = null
            _isRestructuring.value = false
            scanDiscoveredGames()
            onFinished()
        }
    }

    fun scanCandidates(packageName: String, displayName: String) {
        viewModelScope.launch {
            _isScanningCandidates.value = true
            val sdBase = appPreferences.sdBasePath.first()
            _candidateDirectories.value = gameRepository.scanCandidateDirectories(packageName, displayName, sdBase)
            _isScanningCandidates.value = false
        }
    }

    fun addGameWithMountPoints(
        packageName: String,
        displayName: String,
        mountPoints: List<app.mountx.data.model.MountPointConfig>,
        initialSizeBytes: Long
    ) {
        viewModelScope.launch {
            gameRepository.addGame(
                packageName = packageName,
                displayName = displayName,
                mode = MountMode.PKG,
                mountPoints = mountPoints,
                initialSizeBytes = initialSizeBytes
            )
            refresh()
        }
    }

    fun deleteCategoryData(
        packageName: String,
        categoryId: String,
        location: app.mountx.data.model.CategoryDeleteLocation,
        onResult: (Boolean, String?) -> Unit
    ) {
        viewModelScope.launch {
            val sdBase = appPreferences.sdBasePath.first()
            val res = gameRepository.deleteCategoryData(context, packageName, categoryId, location, sdBase)
            if (res.isSuccess) {
                refreshActiveAppUiState(packageName, sdBase)
                refresh()
                onResult(true, null)
            } else {
                onResult(false, res.exceptionOrNull()?.message)
            }
        }
    }

    private val _isReconciling = MutableStateFlow(false)
    val isReconciling: StateFlow<Boolean> = _isReconciling.asStateFlow()

    private val _isCleaningCache = MutableStateFlow(false)
    val isCleaningCache: StateFlow<Boolean> = _isCleaningCache.asStateFlow()

    fun reconcileApp(game: GameEntry, onComplete: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            _isReconciling.value = true
            try {
                val sdBase = appPreferences.sdBasePath.first()
                val result = gameRepository.reconcileApp(game, sdBase)
                if (result.isSuccess) {
                    refreshActiveAppUiState(game.packageName, sdBase)
                    onComplete(true, null)
                } else {
                    onComplete(false, result.exceptionOrNull()?.message)
                }
            } catch (e: Exception) {
                onComplete(false, e.message)
            } finally {
                _isReconciling.value = false
            }
        }
    }

    fun cleanAllCaches(onComplete: (cleanedApps: Int, freedBytes: Long) -> Unit) {
        viewModelScope.launch {
            _isCleaningCache.value = true
            var cleanedCount = 0
            var totalFreed = 0L
            try {
                val sdBase = appPreferences.sdBasePath.first()
                val gamesList = apps.value
                withContext(Dispatchers.IO) {
                    for (game in gamesList) {
                        var appFreed = 0L
                        val pkg = game.packageName
                        val cachePaths = listOf(
                            "$sdBase/MountX/Android/data/$pkg/cache",
                            "$sdBase/Android/data/$pkg/cache",
                            "/data/media/0/Android/data/$pkg/cache",
                            "/data/user/0/$pkg/cache",
                            "/data/data/$pkg/cache"
                        )
                        for (cp in cachePaths) {
                            if (RootShell.exists(cp)) {
                                val duOut = RootShell.exec("du -sk \"$cp\" 2>/dev/null").output.trim()
                                val kb = duOut.split(Regex("\\s+")).firstOrNull()?.toLongOrNull() ?: 0L
                                val sizeBefore = kb * 1024L
                                if (sizeBefore > 0L) {
                                    RootShell.exec("find \"$cp\" -mindepth 1 -delete 2>/dev/null || rm -rf \"$cp\"/* 2>/dev/null")
                                    appFreed += sizeBefore
                                }
                            }
                        }
                        if (appFreed > 0L) {
                            cleanedCount++
                            totalFreed += appFreed
                        }
                    }
                }
                refreshSizes()
            } catch (_: Exception) {
            } finally {
                _isCleaningCache.value = false
                onComplete(cleanedCount, totalFreed)
            }
        }
    }
}

typealias GamesViewModel = AppsViewModel
typealias AppFilterStatus = GameFilterStatus
typealias AppSortOption = GameSortOption

