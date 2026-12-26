package app.mountx.ui.apps

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import android.content.Intent
import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.mountx.R
import app.mountx.data.catalog.DiscoveredGame
import app.mountx.data.model.AppEntry
import app.mountx.data.model.GameEntry
import app.mountx.data.model.InstalledAppInfo
import app.mountx.data.model.MountMode
import app.mountx.data.model.MountStatus
import app.mountx.ui.components.AppIconImage
import app.mountx.ui.components.CompactScreenHeader
import app.mountx.ui.components.ConfirmDialog
import app.mountx.ui.components.NeedMigrationDialog
import app.mountx.ui.theme.AuroraGradientBrush
import app.mountx.ui.theme.CyberEmerald
import app.mountx.ui.theme.ElectricIndigoLight
import app.mountx.ui.theme.ForestGreenLight
import app.mountx.ui.theme.NeonCrimson
import app.mountx.ui.theme.TerracottaRedLight
import app.mountx.ui.theme.WarmAmberLight
import app.mountx.ui.theme.adaptiveCrimson
import app.mountx.util.FormatUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GamesScreen(
    viewModel: AppsViewModel,
    modifier: Modifier = Modifier,
    isBottomBarVisible: Boolean = true,
    onPagerScrollEnabled: (Boolean) -> Unit = {},
    onBottomBarVisibilityChanged: (Boolean) -> Unit = {}
) = AppsScreen(
    viewModel = viewModel,
    modifier = modifier,
    isBottomBarVisible = isBottomBarVisible,
    onPagerScrollEnabled = onPagerScrollEnabled,
    onBottomBarVisibilityChanged = onBottomBarVisibilityChanged
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppsScreen(
    viewModel: AppsViewModel,
    modifier: Modifier = Modifier,
    isBottomBarVisible: Boolean = true,
    onPagerScrollEnabled: (Boolean) -> Unit = {},
    onBottomBarVisibilityChanged: (Boolean) -> Unit = {}
) {
    val games by viewModel.games.collectAsState()
    val isRefreshing by viewModel.isRefreshing.collectAsState()
    val discoveredGames by viewModel.discoveredGames.collectAsState()
    val isImportingDiscovered by viewModel.isImportingDiscovered.collectAsState()
    val importDiscoveredProgress by viewModel.importDiscoveredProgress.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val filterStatus by viewModel.filterStatus.collectAsState()
    val sortOption by viewModel.sortOption.collectAsState()
    val installedApps by viewModel.installedApps.collectAsState()
    val detailedStorage by viewModel.detailedStorage.collectAsState()
    val isMovingData by viewModel.isMovingData.collectAsState()
    val moveMessage by viewModel.moveMessage.collectAsState()
    val availableDisks by viewModel.availableDisks.collectAsState()
    val sdBasePath by viewModel.sdBasePath.collectAsState()
    val isScanningDisks by viewModel.isScanningDisks.collectAsState()
    val internalStorageInfo by viewModel.internalStorageInfo.collectAsState()
    val operationProgress by viewModel.operationProgress.collectAsState()
    val isRestructuring by viewModel.isRestructuring.collectAsState()
    val restructureProgressMessage by viewModel.restructureProgressMessage.collectAsState()
    val isRefreshingDetail by viewModel.isRefreshingDetail.collectAsState()
    val pendingOperations by viewModel.pendingOperations.collectAsState()
    val appHealth by viewModel.appHealth.collectAsState()
    var showRestructureDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.loadInstalledApps()
        viewModel.ensureDiscoveredGamesLoaded()
    }

    val context = androidx.compose.ui.platform.LocalContext.current
    val isCleaningCache by viewModel.isCleaningCache.collectAsState()
    val isRefreshingInstalledApps by viewModel.isRefreshingInstalledApps.collectAsState()
    var showCleanAllCacheDialog by remember { mutableStateOf(false) }
    val sdApkStatuses by viewModel.sdApkStatuses.collectAsState()
    val suspendedPackages by viewModel.suspendedPackages.collectAsState()
    val unsuspendingPackage by viewModel.unsuspendingPackage.collectAsState()
    val installedPackageSet = remember(installedApps) { installedApps.map { it.packageName }.toSet() }
    var selectedDiscoveredOrphan by remember { mutableStateOf<DiscoveredGame?>(null) }

    LaunchedEffect(games, installedPackageSet, discoveredGames) {
        viewModel.refreshSdApkStatuses()
    }

    val vmSelectedGame by viewModel.selectedGameForDetail.collectAsState()
    var showAddSheet by remember { mutableStateOf(false) }
    var selectedGameForDetail by remember { mutableStateOf<GameEntry?>(null) }
    var gameToDelete by remember { mutableStateOf<GameEntry?>(null) }
    var configuringApp by remember { mutableStateOf<InstalledAppInfo?>(null) }
    var showCleanOrphansDialog by remember { mutableStateOf(false) }

    LaunchedEffect(vmSelectedGame) {
        if (vmSelectedGame != null) {
            selectedGameForDetail = vmSelectedGame
        }
    }

    LaunchedEffect(showAddSheet, selectedGameForDetail, configuringApp) {
        val isPickerOrDetail = showAddSheet || selectedGameForDetail != null || configuringApp != null
        onPagerScrollEnabled(!isPickerOrDetail)
        onBottomBarVisibilityChanged(!isPickerOrDetail)
    }

    if (configuringApp != null) {
        val app = configuringApp!!
        val candidateDirectories by viewModel.candidateDirectories.collectAsState()
        val isScanningCandidates by viewModel.isScanningCandidates.collectAsState()

        LaunchedEffect(app.packageName) {
            viewModel.scanCandidates(app.packageName, app.displayName)
            viewModel.loadStorageBreakdown(app.packageName)
        }

        val draftGame = remember(app.packageName) {
            GameEntry(
                packageName = app.packageName,
                displayName = app.displayName,
                mountStatus = MountStatus.UNMOUNTED
            )
        }

        LaunchedEffect(configuringApp?.packageName) {
            val pkg = configuringApp?.packageName
            if (pkg != null) {
                viewModel.loadStorageBreakdown(pkg)
            }
        }

        GameDetailView(
            game = draftGame,
            breakdown = detailedStorage,
            isMoving = isMovingData,
            moveMessage = moveMessage,
            onClearMoveMessage = { viewModel.clearMoveMessage() },
            isDraftMode = true,
            candidateDirectories = candidateDirectories,
            isLoadingCandidates = isScanningCandidates,
            availableDisks = availableDisks,
            internalFreeBytes = internalStorageInfo?.freeBytes ?: 0L,
            isScanningDisks = isScanningDisks,
            onQuickMountDisk = { disk -> viewModel.quickMountDisk(disk) },
            onQuickMountPartition = { part -> viewModel.quickMountPartition(part) },
            onRefreshDisks = { viewModel.refreshDisks() },
            isRefreshing = isRefreshingDetail,
            onRefresh = { viewModel.refreshAppDetail(draftGame.packageName, draftGame.displayName) },
            onDismiss = {
                viewModel.clearMoveMessage()
                viewModel.clearDetailedStorage()
                configuringApp = null
            },
            onSaveGame = { newGame ->
                viewModel.addGameWithMountPoints(
                    packageName = newGame.packageName,
                    displayName = newGame.displayName,
                    mountPoints = newGame.mountPoints,
                    initialSizeBytes = newGame.dataSizeBytes
                )
                configuringApp = null
                selectedGameForDetail = newGame
                viewModel.selectGameForDetail(newGame)
            },
            onMoveMountPoints = { dir, pts, targetDisk, targetPartition, conflictStrategy ->
                val basePath = targetPartition?.mountPoint ?: targetDisk?.mountPath
                val currentPoints = draftGame.mountPoints
                val mergedPoints = currentPoints.map { pt ->
                    val matching = pts.firstOrNull { it.isSameTargetAs(pt) }
                    if (matching != null) matching.copy(enabled = true) else pt
                }.toMutableList()
                for (newPt in pts) {
                    if (mergedPoints.none { it.isSameTargetAs(newPt) }) {
                        mergedPoints.add(newPt.copy(enabled = true))
                    }
                }
                val newEntry = draftGame.copy(mountPoints = mergedPoints)
                configuringApp = null
                selectedGameForDetail = newEntry
                viewModel.selectGameForDetail(newEntry)
                viewModel.moveMountPoints(
                    packageName = draftGame.packageName,
                    mountPoints = pts,
                    direction = dir,
                    targetDiskBase = basePath,
                    conflictStrategy = conflictStrategy,
                    initialEntry = newEntry
                )
            },
            onDirectMountMountPoints = { pts, basePath ->
                val currentPoints = draftGame.mountPoints
                val mergedPoints = currentPoints.map { pt ->
                    val matching = pts.firstOrNull { it.isSameTargetAs(pt) }
                    if (matching != null) matching.copy(enabled = true) else pt
                }.toMutableList()
                for (newPt in pts) {
                    if (mergedPoints.none { it.isSameTargetAs(newPt) }) {
                        mergedPoints.add(newPt.copy(enabled = true))
                    }
                }
                val newEntry = draftGame.copy(mountPoints = mergedPoints)
                configuringApp = null
                selectedGameForDetail = newEntry
                viewModel.selectGameForDetail(newEntry)
                viewModel.directMount(
                    packageName = draftGame.packageName,
                    points = mergedPoints,
                    targetBase = basePath,
                    initialEntry = newEntry
                )
            },
            onUnmountMountPoints = { pts ->
                viewModel.unmountMountPoints(draftGame.packageName, pts)
            },
            onMount = {
                val game = games.firstOrNull { it.packageName == draftGame.packageName } ?: draftGame
                viewModel.mountGame(game)
            },
            onUnmount = {
                val game = games.firstOrNull { it.packageName == draftGame.packageName } ?: draftGame
                viewModel.unmountGame(game)
            },
            onToggleMount = {
                val game = games.firstOrNull { it.packageName == draftGame.packageName } ?: draftGame
                viewModel.toggleMount(game)
            },
            onDelete = {
                configuringApp = null
            },
            onDeleteCategoryData = { catId, loc, callback ->
                viewModel.deleteCategoryData(draftGame.packageName, catId, loc, callback)
            },
            modifier = modifier
        )
    } else if (showAddSheet) {
        AddAppPicker(
            installedApps = installedApps,
            addedPackageNames = games.map { it.packageName }.toSet(),
            onDismiss = { showAddSheet = false },
            onAdd = { pkg, name, mode ->
                viewModel.addGame(pkg, name, mode)
                showAddSheet = false
            },
            onConfigureApp = { appInfo ->
                showAddSheet = false
                configuringApp = appInfo
            },
            isRefreshing = isRefreshingInstalledApps,
            onRefresh = { viewModel.refreshInstalledApps() },
            modifier = modifier
        )
    } else if (selectedGameForDetail != null) {
        val game = selectedGameForDetail!!
        val updatedGame = games.firstOrNull { it.packageName == game.packageName } ?: game

        LaunchedEffect(updatedGame.packageName) {
            viewModel.loadStorageBreakdown(updatedGame.packageName)
        }

        GameDetailView(
            game = updatedGame,
            healthTelemetry = appHealth,
            breakdown = detailedStorage,
            isMoving = isMovingData,
            moveMessage = moveMessage,
            onClearMoveMessage = { viewModel.clearMoveMessage() },
            isDraftMode = false,
            availableDisks = availableDisks,
            internalFreeBytes = internalStorageInfo?.freeBytes ?: 0L,
            isScanningDisks = isScanningDisks,
            onQuickMountDisk = { disk -> viewModel.quickMountDisk(disk) },
            onQuickMountPartition = { part -> viewModel.quickMountPartition(part) },
            onRefreshDisks = { viewModel.refreshDisks() },
            isRefreshing = isRefreshingDetail,
            onRefresh = { viewModel.refreshAppDetail(updatedGame.packageName, updatedGame.displayName) },
            onDismiss = {
                viewModel.clearMoveMessage()
                viewModel.clearDetailedStorage()
                selectedGameForDetail = null
                viewModel.selectGameForDetail(null)
            },
            onMount = { viewModel.mountGame(updatedGame) },
            onUnmount = { viewModel.unmountGame(updatedGame) },
            onToggleMount = { viewModel.toggleMount(updatedGame) },
            onMoveMountPoints = { dir, pts, targetDisk, targetPartition, conflictStrategy ->
                val basePath = targetPartition?.mountPoint ?: targetDisk?.mountPath
                viewModel.moveMountPoints(updatedGame.packageName, pts, dir, basePath, conflictStrategy)
            },
            onDirectMountMountPoints = { pts, basePath ->
                viewModel.directMount(updatedGame.packageName, pts, basePath)
            },
            onUnmountMountPoints = { pts ->
                viewModel.unmountMountPoints(updatedGame.packageName, pts)
            },
            onUpdateMountPoints = { pts ->
                viewModel.updateMountPoints(updatedGame.packageName, pts)
            },
            onInstallFromSd = {
                viewModel.installAppFromSd(updatedGame.packageName)
            },
            isSuspended = suspendedPackages.contains(updatedGame.packageName),
            isUnsuspending = unsuspendingPackage == updatedGame.packageName,
            onUnsuspend = {
                val ctx = context
                val label = updatedGame.displayName.ifBlank { updatedGame.packageName }
                viewModel.unsuspendApp(updatedGame.packageName) { success, err ->
                    if (success) {
                        android.widget.Toast.makeText(
                            ctx,
                            ctx.getString(R.string.toast_unsuspend_success, label),
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        android.widget.Toast.makeText(
                            ctx,
                            ctx.getString(R.string.toast_unsuspend_failed, label, err ?: ""),
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                }
            },
            onDelete = {
                gameToDelete = updatedGame
                selectedGameForDetail = null
                viewModel.selectGameForDetail(null)
            },
            onDeleteCategoryData = { catId, loc, callback ->
                viewModel.deleteCategoryData(updatedGame.packageName, catId, loc, callback)
            },
            onReconcilePermissions = {
                val ctx = context
                viewModel.reconcileApp(updatedGame) { success, errorMsg ->
                    if (success) {
                        val uid = try {
                            ctx.packageManager.getPackageInfo(updatedGame.packageName, 0).applicationInfo?.uid?.toString() ?: "-"
                        } catch (_: Exception) { "-" }
                        android.widget.Toast.makeText(
                            ctx,
                            ctx.getString(R.string.toast_reconcile_success, uid),
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        android.widget.Toast.makeText(
                            ctx,
                            ctx.getString(R.string.toast_reconcile_failed, errorMsg ?: ""),
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                }
            },
            modifier = modifier
        )
    } else {
        GamesContent(
            games = games,
            isRefreshing = isRefreshing,
            isBottomBarVisible = isBottomBarVisible,
            onRefresh = { viewModel.refresh() },
            discoveredGames = discoveredGames,
            isImportingDiscovered = isImportingDiscovered,
            importDiscoveredProgress = importDiscoveredProgress,
            onImportAllDiscovered = {
                val ctx = context
                viewModel.importAllDiscoveredGames { count ->
                    if (count > 0) {
                        android.widget.Toast.makeText(
                            ctx,
                            ctx.getString(R.string.portability_restore_success, count),
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        android.widget.Toast.makeText(
                            ctx,
                            ctx.getString(R.string.portability_restore_none),
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            },
            onDismissDiscovered = { viewModel.dismissDiscovered() },
            onRestructureDiscovered = { showRestructureDialog = true },
            onCleanOrphanDiscovered = { showCleanOrphansDialog = true },
            onOrphanClick = { selectedDiscoveredOrphan = it },
            searchQuery = searchQuery,
            filterStatus = filterStatus,
            sortOption = sortOption,
            pendingOperations = pendingOperations,
            onSearchQueryChange = { viewModel.setSearchQuery(it) },
            onFilterStatusChange = { viewModel.setFilterStatus(it) },
            onSortOptionChange = { viewModel.setSortOption(it) },
            onAddClick = {
                viewModel.loadInstalledApps()
                showAddSheet = true
            },
            onToggleMount = { viewModel.toggleMount(it) },
            onMigrateGame = { viewModel.moveMountPoints(it.packageName, it.mountPoints, app.mountx.data.model.MoveDirection.TO_SD) },
            onMigrateGameWithOptions = { game, points, targetBase ->
                viewModel.moveMountPoints(
                    packageName = game.packageName,
                    mountPoints = points,
                    direction = app.mountx.data.model.MoveDirection.TO_SD,
                    targetDiskBase = targetBase
                )
            },
            onDirectMountWithOptions = { game, points, targetBase ->
                viewModel.directMount(game.packageName, points, targetBase)
            },
            availableDisks = availableDisks,
            sdBase = sdBasePath,
            onMountAll = { viewModel.mountAllGames() },
            onUnmountAll = { viewModel.unmountAllGames() },
            onSelectGameForDetail = { game ->
                selectedGameForDetail = game
            },
            onSelectGameForDelete = { game ->
                gameToDelete = game
            },
            onCheckIsGameRunning = { pkg -> viewModel.isGameRunning(pkg) },
            installedPackageSet = installedPackageSet,
            sdApkStatuses = sdApkStatuses,
            suspendedPackages = suspendedPackages,
            onCleanAllCacheClick = { showCleanAllCacheDialog = true },
            modifier = modifier
        )
    }

    // Delete Confirmation Dialog
    val isRestoring by viewModel.isRestoring.collectAsState()
    val isUnmounting by viewModel.isUnmounting.collectAsState()
    val isPurging by viewModel.isPurging.collectAsState()
    val restoreProgress by viewModel.restoreProgress.collectAsState()
    val restoreMessage by viewModel.restoreMessage.collectAsState()

    gameToDelete?.let { game ->
        DeleteAppConfirmDialog(
            appName = game.displayName.ifBlank { game.packageName },
            packageName = game.packageName,
            requiredRestoreBytes = game.dataSizeBytes,
            internalFreeBytes = android.os.Environment.getDataDirectory().freeSpace,
            isRestoring = isRestoring,
            isUnmounting = isUnmounting,
            isPurging = isPurging,
            restoreProgress = restoreProgress,
            restoreMessage = restoreMessage,
            onConfirmRestoreAndDelete = {
                val appLabel = game.displayName.ifBlank { game.packageName }
                viewModel.removeGameWithOption(context, game.packageName, restoreToInternal = true) { success, errorMsg ->
                    gameToDelete = null
                    if (success) {
                        android.widget.Toast.makeText(
                            context,
                            context.getString(R.string.dialog_delete_success_removed, appLabel),
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        android.widget.Toast.makeText(
                            context,
                            context.getString(R.string.dialog_delete_failed_removed, appLabel, errorMsg ?: ""),
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                }
            },
            onConfirmUnmountAndDelete = {
                val appLabel = game.displayName.ifBlank { game.packageName }
                viewModel.removeGameWithOption(context, game.packageName, restoreToInternal = false) { success, errorMsg ->
                    gameToDelete = null
                    if (success) {
                        android.widget.Toast.makeText(
                            context,
                            context.getString(R.string.dialog_delete_success_removed, appLabel),
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        android.widget.Toast.makeText(
                            context,
                            context.getString(R.string.dialog_delete_failed_removed, appLabel, errorMsg ?: ""),
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                }
            },
            onConfirmPermanentDelete = {
                val appLabel = game.displayName.ifBlank { game.packageName }
                viewModel.purgeGamePermanently(context, game.packageName) { success, errorMsg ->
                    gameToDelete = null
                    if (success) {
                        android.widget.Toast.makeText(
                            context,
                            context.getString(R.string.dialog_delete_success_purged, appLabel),
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        android.widget.Toast.makeText(
                            context,
                            context.getString(R.string.dialog_delete_failed_removed, appLabel, errorMsg ?: ""),
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                }
            },
            onDismiss = { if (!isRestoring && !isUnmounting && !isPurging) gameToDelete = null }
        )
    }

    if (showCleanAllCacheDialog) {
        AlertDialog(
            onDismissRequest = { if (!isCleaningCache) showCleanAllCacheDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(20.dp),
            icon = {
                Icon(
                    imageVector = Icons.Default.DeleteSweep,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(32.dp)
                )
            },
            title = {
                Text(
                    text = stringResource(R.string.dialog_clean_all_cache_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.dialog_clean_all_cache_msg),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.cleanAllCaches { count, freed ->
                            showCleanAllCacheDialog = false
                            if (freed > 0L) {
                                android.widget.Toast.makeText(
                                    context,
                                    context.getString(R.string.toast_clean_all_cache_success, count, FormatUtils.formatBytes(freed)),
                                    android.widget.Toast.LENGTH_LONG
                                ).show()
                            } else {
                                android.widget.Toast.makeText(
                                    context,
                                    context.getString(R.string.toast_clean_all_cache_none),
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    shape = RoundedCornerShape(10.dp),
                    enabled = !isCleaningCache
                ) {
                    if (isCleaningCache) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Text(stringResource(R.string.btn_clean_all_cache))
                    }
                }
            },
            dismissButton = {
                if (!isCleaningCache) {
                    TextButton(onClick = { showCleanAllCacheDialog = false }) {
                        Text(stringResource(R.string.common_cancel))
                    }
                }
            }
        )
    }

    selectedDiscoveredOrphan?.let { dg ->
        DiscoveredOrphanActionDialog(
            game = dg,
            apkStatus = sdApkStatuses[dg.packageName],
            onDismiss = { selectedDiscoveredOrphan = null },
            onInstallFromSd = {
                viewModel.installAppFromSd(dg.packageName, discoveredGame = dg)
            },
            onRegisterPending = {
                viewModel.registerDiscoveredPendingGame(dg) { ok ->
                    if (ok) {
                        android.widget.Toast.makeText(
                            context,
                            context.getString(R.string.toast_import_registered_pending, dg.displayName),
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            },
            onDeleteOrphan = {
                viewModel.deleteDiscoveredGame(dg)
            }
        )
    }

    if (showCleanOrphansDialog) {
        val orphans = discoveredGames.filter { !it.isInstalledOnDevice }
        val totalOrphanBytes = orphans.sumOf { it.sizeBytes }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showCleanOrphansDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Default.DeleteSweep,
                    contentDescription = null,
                    tint = adaptiveCrimson()
                )
            },
            title = {
                Text(
                    text = stringResource(R.string.portability_dialog_clean_orphans_title, orphans.size),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(
                            R.string.portability_dialog_clean_orphans_desc,
                            FormatUtils.formatBytes(totalOrphanBytes)
                        ),
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp)
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth().heightIn(max = 140.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(8.dp).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            orphans.forEach { og ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = og.displayName,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = FormatUtils.formatBytes(og.sizeBytes),
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                                        color = adaptiveCrimson()
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCleanOrphansDialog = false
                        viewModel.deleteAllOrphanGames(orphans) {
                            android.widget.Toast.makeText(
                                context,
                                context.getString(R.string.portability_clean_orphans_success),
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = adaptiveCrimson())
                ) {
                    Text(
                        text = stringResource(R.string.portability_btn_delete_single),
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showCleanOrphansDialog = false }) {
                    Text(text = stringResource(R.string.custom_path_cancel))
                }
            }
        )
    }

    // Real-time Operation Progress Dialog (Mount, Unmount, Move to SD, Restore to Internal)
    operationProgress?.let { prog ->
        OperationProgressDialog(
            progress = prog,
            onDismiss = {
                viewModel.clearOperationProgress()
                if (prog.isSuccess && (prog.type == app.mountx.data.model.OperationType.MOVE_TO_SD || prog.type == app.mountx.data.model.OperationType.RESTORE_TO_INTERNAL)) {
                    viewModel.clearMoveMessage()
                }
            },
            onCancel = {
                viewModel.cancelOperation()
            }
        )
    }

    if (showRestructureDialog) {
        val needsRestructureList = discoveredGames.filter { it.needsRestructure }
        SmartRestructureDialog(
            gamesToRestructure = needsRestructureList,
            isRestructuring = isRestructuring,
            progressMessage = restructureProgressMessage,
            onConfirm = {
                viewModel.restructureAllGames(needsRestructureList) {
                    showRestructureDialog = false
                }
            },
            onDismiss = { showRestructureDialog = false }
        )
    }
}

@Composable
private fun DiscoveredOrphanActionDialog(
    game: DiscoveredGame,
    apkStatus: app.mountx.root.SdApkInstallStatus?,
    onDismiss: () -> Unit,
    onInstallFromSd: () -> Unit,
    onRegisterPending: () -> Unit,
    onDeleteOrphan: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val accentReady = if (isDark) Color(0xFF10B981) else Color(0xFF059669)
    val accentWarn = if (isDark) Color(0xFFF59E0B) else WarmAmberLight
    val isReady = apkStatus?.isComplete == true

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = if (isReady) Icons.Default.Android else Icons.Default.SportsEsports,
                contentDescription = null,
                tint = if (isReady) accentReady else accentWarn
            )
        },
        title = {
            Text(
                text = if (isReady) {
                    stringResource(R.string.dialog_install_discovered_title, game.displayName)
                } else {
                    stringResource(R.string.dialog_manual_install_title)
                },
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (isReady) {
                        val st = apkStatus
                        stringResource(
                            R.string.dialog_install_discovered_desc,
                            st.versionName?.let { "v$it" } ?: "APK",
                            FormatUtils.formatBytes(st.totalApkBytes),
                            FormatUtils.formatBytes(game.sizeBytes)
                        )
                    } else {
                        val reason = apkStatus?.missingReason
                            ?: stringResource(R.string.apk_incomplete_reason_no_base)
                        stringResource(
                            R.string.dialog_manual_install_desc,
                            FormatUtils.formatBytes(game.sizeBytes),
                            game.displayName,
                            reason
                        )
                    },
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 17.sp)
                )
                Text(
                    text = game.packageName,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        confirmButton = {
            if (isReady) {
                Button(
                    onClick = {
                        onDismiss()
                        onInstallFromSd()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = accentReady, contentColor = Color.White)
                ) {
                    Icon(imageVector = Icons.Default.ArrowDownward, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.btn_install_app_from_mountx), fontWeight = FontWeight.Bold)
                }
            } else {
                Button(
                    onClick = {
                        val pkg = game.packageName
                        try {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg"))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        } catch (_: Exception) {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pkg"))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }.onFailure { e ->
                                app.mountx.util.AppLogger.warn("AppsScreen", "Failed to open store fallback for $pkg: ${e.message}")
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = accentWarn, contentColor = Color.White)
                ) {
                    Text(text = stringResource(R.string.btn_install_manually_store), fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(
                    onClick = {
                        onDismiss()
                        onDeleteOrphan()
                    }
                ) {
                    Text(text = stringResource(R.string.portability_btn_delete_single), color = adaptiveCrimson())
                }
                if (!isReady) {
                    TextButton(
                        onClick = {
                            onDismiss()
                            onRegisterPending()
                        }
                    ) {
                        Text(text = stringResource(R.string.btn_import_register_only))
                    }
                }
                OutlinedButton(onClick = onDismiss) {
                    Text(text = stringResource(R.string.custom_path_cancel))
                }
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GamesContent(
    games: List<GameEntry>,
    searchQuery: String,
    filterStatus: GameFilterStatus,
    sortOption: GameSortOption,
    pendingOperations: Set<String> = emptySet(),
    isRefreshing: Boolean = false,
    isBottomBarVisible: Boolean = true,
    onRefresh: () -> Unit = {},
    onSearchQueryChange: (String) -> Unit,
    onFilterStatusChange: (GameFilterStatus) -> Unit,
    onSortOptionChange: (GameSortOption) -> Unit,
    onAddClick: () -> Unit,
    onToggleMount: (GameEntry) -> Unit,
    onMigrateGame: (GameEntry) -> Unit = {},
    onMigrateGameWithOptions: (GameEntry, List<app.mountx.data.model.MountPointConfig>, String) -> Unit = { _, _, _ -> },
    onDirectMountWithOptions: (GameEntry, List<app.mountx.data.model.MountPointConfig>, String) -> Unit = { _, _, _ -> },
    availableDisks: List<app.mountx.data.model.SdCardDiskInfo> = emptyList(),
    sdBase: String = "/data/sdext2",
    onMountAll: () -> Unit,
    onUnmountAll: () -> Unit,
    onSelectGameForDetail: (GameEntry) -> Unit,
    onSelectGameForDelete: (GameEntry) -> Unit = {},
    onCheckIsGameRunning: suspend (String) -> Boolean = { false },
    modifier: Modifier = Modifier,
    discoveredGames: List<DiscoveredGame> = emptyList(),
    isImportingDiscovered: Boolean = false,
    importDiscoveredProgress: Pair<Int, Int> = Pair(0, 0),
    installedPackageSet: Set<String> = emptySet(),
    sdApkStatuses: Map<String, app.mountx.root.SdApkInstallStatus> = emptyMap(),
    suspendedPackages: Set<String> = emptySet(),
    onCleanAllCacheClick: () -> Unit = {},
    onImportAllDiscovered: () -> Unit = {},
    onDismissDiscovered: () -> Unit = {},
    onRestructureDiscovered: () -> Unit = {},
    onCleanOrphanDiscovered: () -> Unit = {},
    onOrphanClick: (DiscoveredGame) -> Unit = {}
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var showSortMenu by remember { mutableStateOf(false) }
    var showUnmountAllConfirm by remember { mutableStateOf(false) }
    var gameToUnmount by remember { mutableStateOf<GameEntry?>(null) }
    var gameForNeedMigration by remember { mutableStateOf<GameEntry?>(null) }
    var isTargetGameRunning by remember(gameToUnmount) { mutableStateOf(false) }

    LaunchedEffect(gameToUnmount) {
        val target = gameToUnmount
        if (target != null) {
            isTargetGameRunning = onCheckIsGameRunning(target.packageName)
        } else {
            isTargetGameRunning = false
        }
    }

    val mountedCount = games.count { it.mountStatus == MountStatus.MOUNTED }
    val unmountedCount = games.count { it.mountStatus != MountStatus.MOUNTED }

    // Filtering & Sorting pipeline
    val processedGames = remember(games, searchQuery, filterStatus, sortOption) {
        games
            .filter { game ->
                val matchesFilter = when (filterStatus) {
                    GameFilterStatus.ALL -> true
                    GameFilterStatus.MOUNTED -> game.mountStatus == MountStatus.MOUNTED
                    GameFilterStatus.UNMOUNTED -> game.mountStatus != MountStatus.MOUNTED
                }
                val matchesSearch = game.packageName.contains(searchQuery, ignoreCase = true) ||
                    game.displayName.contains(searchQuery, ignoreCase = true)
                matchesFilter && matchesSearch
            }
            .let { list ->
                when (sortOption) {
                    GameSortOption.SIZE_DESC -> list.sortedByDescending { it.dataSizeBytes }
                    GameSortOption.NAME_ASC -> list.sortedBy { it.displayName.lowercase() }
                }
            }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            CompactScreenHeader(
                title = stringResource(R.string.games_title),
                subtitle = "$mountedCount/${games.size} " + stringResource(R.string.dashboard_mounted_games),
                actions = {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (games.isNotEmpty()) {
                            val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
                            val activeEmerald = if (isDark) CyberEmerald else ForestGreenLight
                            val errCrimson = if (isDark) NeonCrimson else TerracottaRedLight

                            // Mount All Action
                            IconButton(
                                onClick = onMountAll,
                                enabled = unmountedCount > 0,
                                modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .background(
                                            color = if (unmountedCount > 0) activeEmerald.copy(alpha = 0.12f)
                                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                            shape = RoundedCornerShape(6.dp)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = stringResource(R.string.games_batch_mount_all),
                                        tint = if (unmountedCount > 0) activeEmerald
                                               else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }

                            // Unmount All Action
                            IconButton(
                                onClick = { showUnmountAllConfirm = true },
                                enabled = mountedCount > 0,
                                modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .background(
                                            color = if (mountedCount > 0) errCrimson.copy(alpha = 0.12f)
                                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                            shape = RoundedCornerShape(6.dp)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Stop,
                                        contentDescription = stringResource(R.string.games_batch_unmount_all),
                                        tint = if (mountedCount > 0) errCrimson
                                               else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }

                            // Clean All Caches Action
                            IconButton(
                                onClick = onCleanAllCacheClick,
                                enabled = games.isNotEmpty(),
                                modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .background(
                                            color = MaterialTheme.colorScheme.surfaceVariant,
                                            shape = RoundedCornerShape(6.dp)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteSweep,
                                        contentDescription = stringResource(R.string.btn_clean_all_cache),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }

                            // Sort Menu Action
                            Box {
                                IconButton(
                                    onClick = { showSortMenu = true },
                                    modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .background(
                                                color = MaterialTheme.colorScheme.surfaceVariant,
                                                shape = RoundedCornerShape(6.dp)
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.Sort,
                                            contentDescription = stringResource(R.string.games_sort_title),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }

                                DropdownMenu(
                                    expanded = showSortMenu,
                                    onDismissRequest = { showSortMenu = false }
                                ) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                stringResource(R.string.games_sort_size_desc),
                                                fontSize = 12.sp,
                                                fontWeight = if (sortOption == GameSortOption.SIZE_DESC) FontWeight.Bold else FontWeight.Normal
                                            )
                                        },
                                        onClick = {
                                            onSortOptionChange(GameSortOption.SIZE_DESC)
                                            showSortMenu = false
                                        },
                                        modifier = Modifier.heightIn(min = 32.dp, max = 34.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                stringResource(R.string.games_sort_name_asc),
                                                fontSize = 12.sp,
                                                fontWeight = if (sortOption == GameSortOption.NAME_ASC) FontWeight.Bold else FontWeight.Normal
                                            )
                                        },
                                        onClick = {
                                            onSortOptionChange(GameSortOption.NAME_ASC)
                                            showSortMenu = false
                                        },
                                        modifier = Modifier.heightIn(min = 32.dp, max = 34.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            val density = LocalDensity.current
            val navBarsBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            val navBarsBottomPx = with(density) { navBarsBottom.toPx() }

            // When bottom bar is visible: NavGraph's HorizontalPager is already padded by
            // animatedBottomPadding (equal to ModernNavigationBar + navBars insets).
            // So GamesScreen's inner Scaffold bottom is already placed directly on top of ModernNavigationBar.
            // Therefore, targetOffsetY is 0f (FAB rests cleanly with standard padding right above the bottom bar).
            // When bottom bar is hidden: NavGraph's animatedBottomPadding animates to 0dp, extending
            // GamesScreen to the screen bottom. We then apply -navBarsBottomPx so the FAB glides down
            // with the bar, resting cleanly above the Android system gesture navigation bar.
            val targetOffsetY = if (isBottomBarVisible) {
                0f
            } else {
                -navBarsBottomPx
            }
            val animatedOffsetY by animateFloatAsState(
                targetValue = targetOffsetY,
                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                label = "fab_bottom_bar_offset"
            )

            FloatingActionButton(
                onClick = onAddClick,
                modifier = Modifier
                    .offset { IntOffset(x = 0, y = animatedOffsetY.roundToInt()) }
                    .padding(end = 16.dp, bottom = 12.dp)
                    .size(52.dp),
                shape = CircleShape,
                containerColor = Color(0xFF4F46E5),
                contentColor = Color.White,
                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 3.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = stringResource(R.string.games_add),
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
        modifier = modifier
    ) { paddingValues ->
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 14.dp, end = 14.dp, top = 10.dp)
            ) {
            if (discoveredGames.isNotEmpty()) {
                DiscoveredGamesBanner(
                    discoveredGames = discoveredGames,
                    sdApkStatuses = sdApkStatuses,
                    isImporting = isImportingDiscovered,
                    importProgress = importDiscoveredProgress,
                    onImportAll = onImportAllDiscovered,
                    onDismiss = onDismissDiscovered,
                    onRestructure = onRestructureDiscovered,
                    onCleanOrphans = onCleanOrphanDiscovered,
                    onOrphanClick = onOrphanClick
                )
            }

            if (games.isEmpty()) {
                // ── CLEAN EMPTY STATE WITH GUIDANCE TEXT ──
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.SportsEsports,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(32.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Text(
                            text = stringResource(R.string.games_empty_title),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = stringResource(R.string.games_empty_desc),
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                        )
                    }
                }
            } else {
                // ── COMPACT NATURAL SEARCH BAR ──
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                            modifier = Modifier.size(16.dp)
                        )

                        Spacer(modifier = Modifier.width(8.dp))

                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.games_search),
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                                    ),
                                    maxLines = 1
                                )
                            }

                            BasicTextField(
                                value = searchQuery,
                                onValueChange = onSearchQueryChange,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (searchQuery.isNotEmpty()) {
                            Spacer(modifier = Modifier.width(4.dp))
                            IconButton(
                                onClick = { onSearchQueryChange("") },
                                modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = stringResource(R.string.common_clear),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // ── FILTER CHIPS ROW ──
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        Triple(GameFilterStatus.ALL, stringResource(R.string.games_filter_all) + " (${games.size})", filterStatus == GameFilterStatus.ALL),
                        Triple(GameFilterStatus.MOUNTED, stringResource(R.string.games_filter_mounted) + " ($mountedCount)", filterStatus == GameFilterStatus.MOUNTED),
                        Triple(GameFilterStatus.UNMOUNTED, stringResource(R.string.games_filter_unmounted) + " ($unmountedCount)", filterStatus == GameFilterStatus.UNMOUNTED)
                    ).forEach { (status, label, selected) ->
                        Surface(
                            onClick = { onFilterStatusChange(status) },
                            shape = RoundedCornerShape(8.dp),
                            color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            border = BorderStroke(
                                1.dp,
                                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            )
                        ) {
                            Text(
                                text = label,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                maxLines = 1
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(7.dp))

                // ── GAMES LIST ──
                if (processedGames.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.add_game_no_apps_found),
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(processedGames, key = { it.packageName }) { game ->
                            val isInstalled = installedPackageSet.isEmpty() || installedPackageSet.contains(game.packageName)
                            ModernGameCard(
                                game = game,
                                isPending = pendingOperations.contains(game.packageName),
                                isInstalledOnDevice = isInstalled,
                                sdApkStatus = sdApkStatuses[game.packageName],
                                isSuspended = suspendedPackages.contains(game.packageName),
                                onToggleMount = {
                                    if (!isInstalled) {
                                        android.widget.Toast.makeText(
                                            context,
                                            context.getString(R.string.app_uninstalled_mount_blocked_toast, game.displayName.ifBlank { game.packageName }),
                                            android.widget.Toast.LENGTH_SHORT
                                        ).show()
                                    } else if (game.mountStatus == MountStatus.DISK_DETACHED) {
                                        // Ignore toggle when disk is detached
                                    } else if (game.mountStatus == MountStatus.MOUNTED) {
                                        gameToUnmount = game
                                    } else if (game.mountStatus == MountStatus.NEED_MIGRATION) {
                                        gameForNeedMigration = game
                                    } else {
                                        onToggleMount(game)
                                    }
                                },
                                onCardClick = { onSelectGameForDetail(game) },
                                onCardLongClick = { onSelectGameForDelete(game) }
                            )
                        }
                        item {
                            Spacer(modifier = Modifier.height(76.dp))
                        }
                    }
                }
            }
        }
    }

    if (showUnmountAllConfirm) {
        ConfirmDialog(
            title = stringResource(R.string.unmount_all_confirm_title),
            message = stringResource(R.string.unmount_all_confirm_message),
            confirmText = stringResource(R.string.games_batch_unmount_all),
            onConfirm = {
                showUnmountAllConfirm = false
                onUnmountAll()
            },
            onDismiss = { showUnmountAllConfirm = false }
        )
    }

    if (gameToUnmount != null) {
        val target = gameToUnmount!!
        val baseMessage = stringResource(R.string.unmount_confirm_message)
        val fullMessage = if (isTargetGameRunning) {
            baseMessage + "\n\n" + stringResource(R.string.unmount_confirm_game_running_warning)
        } else {
            baseMessage
        }
        ConfirmDialog(
            title = stringResource(R.string.unmount_confirm_title),
            message = fullMessage,
            confirmText = stringResource(R.string.manage_btn_unmount_game),
            onConfirm = {
                gameToUnmount = null
                onToggleMount(target)
            },
            onDismiss = { gameToUnmount = null }
        )
    }

    if (gameForNeedMigration != null) {
        val target = gameForNeedMigration!!
        NeedMigrationDialog(
            game = target,
            availableDisks = availableDisks,
            defaultSdBase = sdBase,
            onConfirmMigration = { points, targetBase ->
                gameForNeedMigration = null
                onMigrateGameWithOptions(target, points, targetBase)
            },
            onDirectMount = { points, targetBase ->
                gameForNeedMigration = null
                onDirectMountWithOptions(target, points, targetBase)
            },
            onOpenDetail = {
                gameForNeedMigration = null
                onSelectGameForDetail(target)
            },
            onDismiss = { gameForNeedMigration = null }
        )
    }
}
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ModernAppCard(
    game: GameEntry,
    isPending: Boolean = false,
    onToggleMount: () -> Unit,
    onCardClick: () -> Unit,
    onCardLongClick: (() -> Unit)? = null
) = ModernGameCard(
    game = game,
    isPending = isPending,
    onToggleMount = onToggleMount,
    onCardClick = onCardClick,
    onCardLongClick = onCardLongClick
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ModernGameCard(
    game: GameEntry,
    isPending: Boolean = false,
    isInstalledOnDevice: Boolean = true,
    sdApkStatus: app.mountx.root.SdApkInstallStatus? = null,
    isSuspended: Boolean = false,
    onToggleMount: () -> Unit,
    onCardClick: () -> Unit,
    onCardLongClick: (() -> Unit)? = null
) {
    val isMounted = game.mountStatus == MountStatus.MOUNTED
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val activeEmerald = if (isDark) CyberEmerald else ForestGreenLight
    val warnAmber = if (isDark) Color(0xFFFF9800) else WarmAmberLight
    val errCrimson = if (isDark) NeonCrimson else TerracottaRedLight

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            1.dp,
            if (isMounted) activeEmerald.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = { if (!isPending) onCardClick() },
                onLongClick = if (onCardLongClick != null && !isPending) { { onCardLongClick() } } else null
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // App Icon
            AppIconImage(
                packageName = game.packageName,
                size = 36.dp
            )

            // Titles & Metadata inline
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = game.displayName.ifBlank { game.packageName },
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(2.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = game.packageName,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )



                    if (game.dataSizeBytes > 0) {
                        Text(
                            text = "•",
                            fontSize = 9.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        )
                        Text(
                            text = FormatUtils.formatBytes(game.dataSizeBytes),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                        )
                    }

                    if (!isInstalledOnDevice) {
                        val isApkReady = sdApkStatus?.isComplete == true
                        val badgeColor = if (isApkReady) activeEmerald else warnAmber
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = badgeColor.copy(alpha = 0.16f),
                            border = BorderStroke(0.8.dp, badgeColor.copy(alpha = 0.5f))
                        ) {
                            Text(
                                text = stringResource(
                                    if (isApkReady) R.string.badge_apk_ready_install
                                    else R.string.status_apk_not_installed
                                ),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                                fontWeight = FontWeight.Bold,
                                color = badgeColor,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }

                    if (isInstalledOnDevice && isSuspended) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = warnAmber.copy(alpha = 0.16f),
                            border = BorderStroke(0.8.dp, warnAmber.copy(alpha = 0.55f))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = null,
                                    tint = warnAmber,
                                    modifier = Modifier.size(8.5.dp)
                                )
                                Text(
                                    text = stringResource(R.string.badge_app_suspended),
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                                    fontWeight = FontWeight.Bold,
                                    color = warnAmber
                                )
                            }
                        }
                    }

                    // Need Migration badge inline
                    if (game.mountStatus == MountStatus.NEED_MIGRATION) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = warnAmber.copy(alpha = 0.16f),
                            border = BorderStroke(0.8.dp, warnAmber.copy(alpha = 0.5f))
                        ) {
                            Text(
                                text = stringResource(R.string.status_need_migration),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                                fontWeight = FontWeight.Bold,
                                color = warnAmber,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    } else if (game.mountStatus == MountStatus.DISK_DETACHED) {
                        val slateColor = Color(0xFF90A4AE)
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = slateColor.copy(alpha = 0.16f),
                            border = BorderStroke(0.8.dp, slateColor.copy(alpha = 0.5f))
                        ) {
                            Text(
                                text = stringResource(R.string.status_disk_detached),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                                fontWeight = FontWeight.Bold,
                                color = slateColor,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    } else if (game.mountStatus == MountStatus.ERROR) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = errCrimson.copy(alpha = 0.14f),
                            border = BorderStroke(0.8.dp, errCrimson.copy(alpha = 0.4f))
                        ) {
                            Text(
                                text = stringResource(R.string.status_error),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                                fontWeight = FontWeight.Bold,
                                color = errCrimson,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
            }

            if (isPending) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .padding(4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = activeEmerald
                    )
                }
            } else {
                // Compact Switch (Toggle Tactile)
                Switch(
                    checked = isMounted,
                    enabled = game.mountStatus != MountStatus.DISK_DETACHED && isInstalledOnDevice,
                    onCheckedChange = { onToggleMount() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = activeEmerald,
                        checkedBorderColor = activeEmerald,
                        uncheckedThumbColor = MaterialTheme.colorScheme.outline,
                        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                        uncheckedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        disabledCheckedThumbColor = Color.White.copy(alpha = 0.5f),
                        disabledCheckedTrackColor = activeEmerald.copy(alpha = 0.3f),
                        disabledUncheckedThumbColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                        disabledUncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                    ),
                    modifier = Modifier.scale(0.8f)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DiscoveredGamesBanner(
    discoveredGames: List<DiscoveredGame>,
    sdApkStatuses: Map<String, app.mountx.root.SdApkInstallStatus> = emptyMap(),
    isImporting: Boolean = false,
    importProgress: Pair<Int, Int> = Pair(0, 0),
    onImportAll: () -> Unit,
    onDismiss: () -> Unit,
    onRestructure: () -> Unit = {},
    onCleanOrphans: () -> Unit = {},
    onOrphanClick: (DiscoveredGame) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val activeEmerald = if (isDark) CyberEmerald else ForestGreenLight

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, activeEmerald.copy(alpha = 0.5f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .background(activeEmerald.copy(alpha = 0.15f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.SportsEsports,
                        contentDescription = null,
                        tint = activeEmerald,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.portability_banner_title, discoveredGames.size),
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.portability_banner_desc),
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Mini chips of discovered packages (tap uninstalled entries to install from MountX or see instructions)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                discoveredGames.forEach { dg ->
                    val isOrphan = !dg.isInstalledOnDevice
                    val isApkReady = isOrphan && sdApkStatuses[dg.packageName]?.isComplete == true
                    val chipBg = when {
                        isApkReady -> activeEmerald.copy(alpha = 0.14f)
                        isOrphan -> adaptiveCrimson().copy(alpha = 0.12f)
                        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    }
                    val chipBorder = when {
                        isApkReady -> activeEmerald.copy(alpha = 0.45f)
                        isOrphan -> adaptiveCrimson().copy(alpha = 0.35f)
                        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = chipBg,
                        border = BorderStroke(1.dp, chipBorder),
                        modifier = if (isOrphan) {
                            Modifier.clickable { onOrphanClick(dg) }
                        } else {
                            Modifier
                        }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (isApkReady) {
                                Icon(
                                    imageVector = Icons.Default.ArrowDownward,
                                    contentDescription = null,
                                    tint = activeEmerald,
                                    modifier = Modifier.size(11.dp)
                                )
                            }
                            Text(
                                text = dg.displayName,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (isOrphan) {
                                Text(
                                    text = "(${stringResource(if (isApkReady) R.string.badge_apk_ready_install else R.string.badge_apk_incomplete_manual)})",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                    color = if (isApkReady) activeEmerald else adaptiveCrimson()
                                )
                            }
                        }
                    }
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TextButton(
                    onClick = onDismiss,
                    enabled = !isImporting,
                    modifier = Modifier.heightIn(min = 44.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.portability_btn_dismiss),
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                        color = if (!isImporting) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                    )
                }

                val orphanGames = discoveredGames.filter { !it.isInstalledOnDevice }
                val readyInstallOrphan = orphanGames.firstOrNull { sdApkStatuses[it.packageName]?.isComplete == true }
                if (readyInstallOrphan != null) {
                    Button(
                        onClick = { onOrphanClick(readyInstallOrphan) },
                        enabled = !isImporting,
                        modifier = Modifier.heightIn(min = 44.dp),
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = activeEmerald,
                            contentColor = if (isDark) Color.Black else Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ArrowDownward,
                            contentDescription = null,
                            tint = if (isDark) Color.Black else Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.btn_install_app_from_mountx),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) Color.Black else Color.White
                            )
                        )
                    }
                }
                if (orphanGames.isNotEmpty()) {
                    Button(
                        onClick = onCleanOrphans,
                        enabled = !isImporting,
                        modifier = Modifier.heightIn(min = 44.dp),
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = adaptiveCrimson(),
                            contentColor = Color.White,
                            disabledContainerColor = adaptiveCrimson().copy(alpha = 0.4f),
                            disabledContentColor = Color.White.copy(alpha = 0.6f)
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteSweep,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(
                                R.string.portability_btn_clean_orphans,
                                FormatUtils.formatBytes(orphanGames.sumOf { it.sizeBytes })
                            ),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        )
                    }
                }

                val hasRestructure = discoveredGames.any { it.needsRestructure }
                if (hasRestructure) {
                    Button(
                        onClick = onRestructure,
                        enabled = !isImporting,
                        modifier = Modifier.heightIn(min = 44.dp),
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ElectricIndigoLight,
                            contentColor = Color.White,
                            disabledContainerColor = ElectricIndigoLight.copy(alpha = 0.4f),
                            disabledContentColor = Color.White.copy(alpha = 0.6f)
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoFixHigh,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.portability_btn_restructure),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        )
                    }
                }

                Button(
                    onClick = {
                        if (!isImporting) {
                            onImportAll()
                        }
                    },
                    enabled = !isImporting,
                    modifier = Modifier.heightIn(min = 44.dp),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = activeEmerald,
                        contentColor = if (isDark) Color.Black else Color.White,
                        disabledContainerColor = activeEmerald.copy(alpha = 0.5f),
                        disabledContentColor = (if (isDark) Color.Black else Color.White).copy(alpha = 0.7f)
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    if (isImporting) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(12.dp),
                            color = if (isDark) Color.Black else Color.White
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        val progressLabel = if (importProgress.second > 1) {
                            stringResource(
                                R.string.portability_btn_restoring_count,
                                importProgress.first,
                                importProgress.second
                            )
                        } else {
                            stringResource(R.string.portability_btn_restoring)
                        }
                        Text(
                            text = progressLabel,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) Color.Black else Color.White
                            )
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Sync,
                            contentDescription = null,
                            tint = if (isDark) Color.Black else Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.portability_btn_restore),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) Color.Black else Color.White
                            )
                        )
                    }
                }
            }
        }
    }
}

