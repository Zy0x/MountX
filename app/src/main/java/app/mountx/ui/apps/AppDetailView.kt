package app.mountx.ui.apps

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.ui.window.Dialog
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.SdCard
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Cached
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PermMedia
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Tune
import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import app.mountx.data.repository.CandidateDirectory
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.pm.PackageInfoCompat
import android.content.Context
import app.mountx.R
import app.mountx.data.model.AppStorageBreakdown
import app.mountx.data.model.CategoryDeleteLocation
import app.mountx.data.model.ConflictStrategy
import app.mountx.data.model.GameEntry
import app.mountx.data.model.MigrationTarget
import app.mountx.data.model.DiskType
import app.mountx.data.model.MountMode
import app.mountx.data.model.MountPointCategory
import app.mountx.data.model.MountPointConfig
import app.mountx.data.model.InternalMigrationMethod
import app.mountx.data.model.MountStatus
import app.mountx.data.model.MoveDirection
import app.mountx.data.model.PartitionInfo
import app.mountx.data.model.SdCardDiskInfo
import androidx.compose.ui.graphics.luminance
import kotlinx.coroutines.withContext
import app.mountx.ui.components.AppIconImage
import app.mountx.ui.components.CompactScreenHeader
import app.mountx.ui.components.NeedMigrationDialog
import app.mountx.ui.theme.BadgeMigrationBgDark
import app.mountx.ui.theme.BadgeMigrationBgLight
import app.mountx.ui.theme.BadgeMigrationTextDark
import app.mountx.ui.theme.BadgeMigrationTextLight
import app.mountx.ui.theme.CyberEmerald
import app.mountx.ui.theme.ForestGreenLight
import app.mountx.ui.theme.NeonCrimson
import app.mountx.ui.theme.SunsetAmber
import app.mountx.ui.theme.WarmAmberLight
import app.mountx.ui.theme.WarmCrimsonBgDark
import app.mountx.ui.theme.WarmCrimsonBgLight
import app.mountx.ui.theme.WarmCrimsonBorderDark
import app.mountx.ui.theme.WarmCrimsonBorderLight
import app.mountx.ui.theme.WarmCrimsonDark
import app.mountx.ui.theme.WarmCrimsonLight
import app.mountx.ui.theme.adaptiveEmerald
import app.mountx.ui.theme.adaptiveEmeraldContainer
import app.mountx.ui.theme.adaptiveCrimson
import app.mountx.ui.theme.adaptiveCrimsonContainer
import app.mountx.ui.theme.adaptiveAmber
import app.mountx.ui.theme.adaptiveAmberContainer
import app.mountx.data.diagnostics.AppHealthTelemetry
import app.mountx.util.FormatUtils
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import app.mountx.root.RootShell
import app.mountx.root.MountManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

enum class TargetModalMode {
    DIRECT_MOUNT,
    TRANSFER
}

data class OcclusionWarningData(
    val internalBytes: Long,
    val targetBase: String,
    val points: List<MountPointConfig>
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GameDetailView(
    game: GameEntry,
    breakdown: AppStorageBreakdown? = null,
    healthTelemetry: AppHealthTelemetry? = null,
    isMoving: Boolean = false,
    moveMessage: String? = null,
    onClearMoveMessage: () -> Unit = {},
    isDraftMode: Boolean = false,
    candidateDirectories: List<CandidateDirectory> = emptyList(),
    isLoadingCandidates: Boolean = false,
    availableDisks: List<SdCardDiskInfo> = emptyList(),
    internalFreeBytes: Long = 0L,
    isScanningDisks: Boolean = false,
    onQuickMountDisk: (SdCardDiskInfo) -> Unit = {},
    onQuickMountPartition: (PartitionInfo) -> Unit = {},
    onRefreshDisks: () -> Unit = {},
    sdBase: String = "/data/sdext2",
    onDismiss: () -> Unit,
    onMoveMountPoints: (MoveDirection, List<MountPointConfig>, SdCardDiskInfo?, PartitionInfo?, ConflictStrategy) -> Unit = { _, _, _, _, _ -> },
    onDirectMountMountPoints: (List<MountPointConfig>, String) -> Unit = { _, _ -> },
    onUnmountMountPoints: (List<MountPointConfig>) -> Unit = {},
    onSaveGame: ((GameEntry) -> Unit)? = null,
    onUpdateMountPoints: ((List<MountPointConfig>) -> Unit)? = null,
    onDelete: () -> Unit = {},
    onMount: (() -> Unit)? = null,
    onUnmount: (() -> Unit)? = null,
    onToggleMount: (() -> Unit)? = null,
    onDeleteCategoryData: (String, CategoryDeleteLocation, (Boolean, String?) -> Unit) -> Unit = { _, _, _ -> },
    onReconcilePermissions: (() -> Unit)? = null,
    onInstallFromSd: ((app.mountx.root.SdApkInstallStatus) -> Unit)? = null,
    isSuspended: Boolean = false,
    isUnsuspending: Boolean = false,
    onUnsuspend: (() -> Unit)? = null,
    isRefreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) = AppDetailView(
    game = game,
    breakdown = breakdown,
    healthTelemetry = healthTelemetry,
    isMoving = isMoving,
    moveMessage = moveMessage,
    onClearMoveMessage = onClearMoveMessage,
    isDraftMode = isDraftMode,
    candidateDirectories = candidateDirectories,
    isLoadingCandidates = isLoadingCandidates,
    availableDisks = availableDisks,
    internalFreeBytes = internalFreeBytes,
    isScanningDisks = isScanningDisks,
    onQuickMountDisk = onQuickMountDisk,
    onQuickMountPartition = onQuickMountPartition,
    onRefreshDisks = onRefreshDisks,
    sdBase = sdBase,
    onDismiss = onDismiss,
    onMoveMountPoints = onMoveMountPoints,
    onDirectMountMountPoints = onDirectMountMountPoints,
    onUnmountMountPoints = onUnmountMountPoints,
    onSaveGame = onSaveGame,
    onUpdateMountPoints = onUpdateMountPoints,
    onDelete = onDelete,
    onMount = onMount,
    onUnmount = onUnmount,
    onToggleMount = onToggleMount,
    onDeleteCategoryData = onDeleteCategoryData,
    onReconcilePermissions = onReconcilePermissions,
    onInstallFromSd = onInstallFromSd,
    isSuspended = isSuspended,
    isUnsuspending = isUnsuspending,
    onUnsuspend = onUnsuspend,
    isRefreshing = isRefreshing,
    onRefresh = onRefresh,
    modifier = modifier
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDetailView(
    game: GameEntry,
    breakdown: AppStorageBreakdown? = null,
    healthTelemetry: AppHealthTelemetry? = null,
    isMoving: Boolean = false,
    moveMessage: String? = null,
    onClearMoveMessage: () -> Unit = {},
    isDraftMode: Boolean = false,
    candidateDirectories: List<CandidateDirectory> = emptyList(),
    isLoadingCandidates: Boolean = false,
    availableDisks: List<SdCardDiskInfo> = emptyList(),
    internalFreeBytes: Long = 0L,
    isScanningDisks: Boolean = false,
    onQuickMountDisk: (SdCardDiskInfo) -> Unit = {},
    onQuickMountPartition: (PartitionInfo) -> Unit = {},
    onRefreshDisks: () -> Unit = {},
    sdBase: String = "/data/sdext2",
    onDismiss: () -> Unit,
    onMoveMountPoints: (MoveDirection, List<MountPointConfig>, SdCardDiskInfo?, PartitionInfo?, ConflictStrategy) -> Unit = { _, _, _, _, _ -> },
    onDirectMountMountPoints: (List<MountPointConfig>, String) -> Unit = { _, _ -> },
    onUnmountMountPoints: (List<MountPointConfig>) -> Unit = {},
    onSaveGame: ((GameEntry) -> Unit)? = null,
    onUpdateMountPoints: ((List<MountPointConfig>) -> Unit)? = null,
    onDelete: () -> Unit = {},
    onMount: (() -> Unit)? = null,
    onUnmount: (() -> Unit)? = null,
    onToggleMount: (() -> Unit)? = null,
    onDeleteCategoryData: (String, CategoryDeleteLocation, (Boolean, String?) -> Unit) -> Unit = { _, _, _ -> },
    onReconcilePermissions: (() -> Unit)? = null,
    onInstallFromSd: ((app.mountx.root.SdApkInstallStatus) -> Unit)? = null,
    isSuspended: Boolean = false,
    isUnsuspending: Boolean = false,
    onUnsuspend: (() -> Unit)? = null,
    isRefreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val pagerState = rememberPagerState(pageCount = { 2 })
    val coroutineScope = rememberCoroutineScope()

    // Hierarchical Root BackHandlers: Step back from page 1 to 0 before closing
    BackHandler(enabled = pagerState.currentPage != 0) {
        coroutineScope.launch {
            pagerState.animateScrollToPage(0)
        }
    }
    BackHandler(enabled = pagerState.currentPage == 0, onBack = onDismiss)

    val context = LocalContext.current

    var currentMountPoints by remember(game.packageName, game.mountPoints, candidateDirectories) {
        val initial = if (game.mountPoints.isNotEmpty()) {
            game.mountPoints
        } else if (candidateDirectories.isNotEmpty()) {
            candidateDirectories.map { cd ->
                val isContainer = cd.isVirtualContainer ||
                    cd.sdPath.endsWith(".img", ignoreCase = true)
                MountPointConfig(
                    id = cd.id,
                    category = cd.category,
                    sourcePath = cd.sdPath,
                    targetPath = cd.internalPath,
                    enabled = cd.defaultEnabled,
                    isVirtualContainer = isContainer,
                    containerImgPath = if (isContainer) cd.sdPath else null,
                    sizeBytes = cd.sizeBytes
                )
            }
        } else {
            emptyList()
        }
        mutableStateOf(initial)
    }

    // Resolve app package metadata from PackageManager
    val rawPackageInfo = remember(game.packageName, isMoving, moveMessage) {
        app.mountx.root.AppPackageInspector.resolveHealthyPackageInfo(context, game.packageName)
    }
    var rootLiveApkOk by remember(game.packageName) { mutableStateOf(rawPackageInfo != null) }
    var sdApkStatus by remember(game.packageName) { mutableStateOf<app.mountx.root.SdApkInstallStatus?>(null) }
    var isInspectingSdApk by remember(game.packageName) { mutableStateOf(false) }
    var localSuspended by remember(game.packageName, isSuspended) {
        mutableStateOf(isSuspended || app.mountx.root.AppPackageInspector.isPackageSuspendedFast(context, game.packageName))
    }
    var localUnsuspending by remember(game.packageName) { mutableStateOf(false) }
    val effectiveSuspended = isSuspended || localSuspended
    val effectiveUnsuspending = isUnsuspending || localUnsuspending
    val packageInfo = if (rootLiveApkOk) rawPackageInfo else null

    LaunchedEffect(game.packageName, sdBase, breakdown, isMoving, rawPackageInfo, isSuspended, isRefreshing) {
        val pmPath = app.mountx.root.AppPackageInspector.queryLivePmApkPath(game.packageName)
        val liveOk = rawPackageInfo != null && pmPath != null &&
            (app.mountx.root.RootShell.exec("[ -f \"$pmPath\" ] && echo 1 || echo 0").output.trim() == "1" ||
                currentMountPoints.any { it.enabled && it.resolveCategory() == MountPointCategory.APP_PACKAGE })
        rootLiveApkOk = liveOk
        localSuspended = if (liveOk) {
            app.mountx.root.AppPackageInspector.isPackageSuspendedFast(context, game.packageName) ||
                app.mountx.root.AppPackageInspector.isPackageSuspendedRoot(game.packageName)
        } else {
            false
        }
        if (!liveOk) {
            isInspectingSdApk = true
            val diskBases = availableDisks.flatMap { it.partitions.mapNotNull { p -> p.mountPoint } } + sdBase
            sdApkStatus = app.mountx.root.AppPackageInspector.inspectSdApkBundle(
                context = context,
                packageName = game.packageName,
                sdBases = diskBases.distinct(),
                mountPoints = currentMountPoints
            )
            isInspectingSdApk = false
        } else {
            sdApkStatus = null
            isInspectingSdApk = false
        }
    }

    val versionName = packageInfo?.versionName ?: "—"
    val versionCode = packageInfo?.let { PackageInfoCompat.getLongVersionCode(it) } ?: 0L
    val installTimeStr = remember(packageInfo?.firstInstallTime) {
        val time = packageInfo?.firstInstallTime ?: 0L
        if (time > 0L) {
            val sdf = SimpleDateFormat("dd-MMM-yyyy hh:mm a", Locale.getDefault())
            sdf.format(Date(time))
        } else {
            "—"
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
            CompactScreenHeader(
                title = stringResource(R.string.game_detail_app_title),
                navigationIcon = {
                    IconButton(
                        onClick = onDismiss,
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
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.common_back),
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                },
                actions = {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // System App Details Button
                        IconButton(
                            onClick = {
                                try {
                                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                        data = Uri.fromParts("package", game.packageName, null)
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    context.startActivity(intent)
                                } catch (_: Exception) {
                                }
                            },
                            modifier = Modifier.size(28.dp)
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
                                    imageVector = Icons.Default.Info,
                                    contentDescription = stringResource(R.string.game_detail_system_info),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }

                        if (isDraftMode) {
                            if (onSaveGame != null) {
                                val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
                                val activeEmerald = if (isDark) CyberEmerald else ForestGreenLight
                                IconButton(
                                    onClick = { onSaveGame(game.copy(mountPoints = currentMountPoints)) },
                                    modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .background(
                                                color = activeEmerald.copy(alpha = 0.15f),
                                                shape = RoundedCornerShape(6.dp)
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = stringResource(R.string.common_save),
                                            tint = activeEmerald,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                            }
                        } else {
                            // Delete App Button
                            IconButton(
                                onClick = onDelete,
                                modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .background(
                                            color = NeonCrimson.copy(alpha = 0.15f),
                                            shape = RoundedCornerShape(6.dp)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = stringResource(R.string.dialog_delete_app_title),
                                        tint = NeonCrimson,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            )

            // ── PINNED APP HERO METADATA & CAPSULE TAB BAR ──
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // App Hero Metadata Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AppIconImage(
                        packageName = game.packageName,
                        size = 48.dp
                    )

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        Text(
                            text = game.displayName.ifBlank { game.packageName },
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                lineHeight = 18.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Text(
                            text = game.packageName,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 11.5.sp,
                                lineHeight = 14.sp
                            ),
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
                        val warnAmber = if (isDark) SunsetAmber else WarmAmberLight

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = if (packageInfo != null) "v$versionName ($versionCode)" else stringResource(R.string.status_apk_not_installed),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 10.5.sp,
                                    lineHeight = 13.sp,
                                    fontWeight = if (packageInfo == null) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = if (packageInfo != null) MaterialTheme.colorScheme.onSurfaceVariant else warnAmber,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (installTimeStr.isNotBlank()) {
                                Text(
                                    text = "•",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 9.sp),
                                    color = MaterialTheme.colorScheme.outlineVariant
                                )
                                Text(
                                    text = installTimeStr,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 10.sp,
                                        lineHeight = 13.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (packageInfo != null && effectiveSuspended) {
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = warnAmber.copy(alpha = 0.16f),
                                    border = BorderStroke(0.8.dp, warnAmber.copy(alpha = 0.55f))
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Lock,
                                            contentDescription = null,
                                            tint = warnAmber,
                                            modifier = Modifier.size(9.dp)
                                        )
                                        Text(
                                            text = stringResource(R.string.badge_app_suspended),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 8.5.sp,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = warnAmber,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                    modifier = Modifier.padding(vertical = 1.dp)
                )

                if (packageInfo != null && effectiveSuspended) {
                    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
                    val warnAmber = if (isDark) SunsetAmber else WarmAmberLight
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = warnAmber.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, warnAmber.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = null,
                                    tint = warnAmber,
                                    modifier = Modifier.size(22.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.app_detail_suspended_title),
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = warnAmber
                                    )
                                    Text(
                                        text = stringResource(R.string.app_detail_suspended_desc),
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontSize = 10.5.sp,
                                            lineHeight = 13.5.sp
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Button(
                                onClick = {
                                    if (onUnsuspend != null) {
                                        onUnsuspend()
                                        localSuspended = false
                                    } else {
                                        coroutineScope.launch {
                                            localUnsuspending = true
                                            val res = app.mountx.root.AppPackageInspector.unsuspendPackage(game.packageName)
                                            localUnsuspending = false
                                            if (res.isSuccess) {
                                                localSuspended = false
                                                Toast.makeText(
                                                    context,
                                                    context.getString(R.string.toast_unsuspend_success, game.displayName.ifBlank { game.packageName }),
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            } else {
                                                Toast.makeText(
                                                    context,
                                                    context.getString(R.string.toast_unsuspend_failed, game.displayName.ifBlank { game.packageName }, res.exceptionOrNull()?.message ?: ""),
                                                    Toast.LENGTH_LONG
                                                ).show()
                                            }
                                        }
                                    }
                                },
                                enabled = !effectiveUnsuspending && !isMoving,
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = warnAmber,
                                    contentColor = Color.Black
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                            ) {
                                if (effectiveUnsuspending) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = Color.Black
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(
                                        if (effectiveUnsuspending) R.string.btn_unsuspending_app
                                        else R.string.btn_unsuspend_app
                                    ),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                        }
                    }
                }

                if (packageInfo == null) {
                    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
                    val warnAmber = if (isDark) SunsetAmber else WarmAmberLight
                    val readyEmerald = if (isDark) Color(0xFF10B981) else Color(0xFF059669)
                    val isApkCompleteReady = sdApkStatus?.isComplete == true
                    val bannerAccent = if (isApkCompleteReady) readyEmerald else warnAmber
                    val preservedBytes = maxOf(game.dataSizeBytes, breakdown?.ext2Bytes ?: 0L)

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = bannerAccent.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, bannerAccent.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = if (isApkCompleteReady) Icons.Default.Android else Icons.Default.Info,
                                    contentDescription = null,
                                    tint = bannerAccent,
                                    modifier = Modifier.size(22.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(
                                            if (isApkCompleteReady) R.string.app_detail_apk_ready_title
                                            else R.string.app_detail_uninstalled_banner_title
                                        ),
                                        style = MaterialTheme.typography.titleSmall.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                                        color = bannerAccent
                                    )
                                    val statusDesc = when {
                                        isApkCompleteReady -> {
                                            val st = sdApkStatus!!
                                            stringResource(
                                                R.string.app_detail_apk_ready_desc,
                                                st.versionName?.let { "v$it" } ?: "APK",
                                                FormatUtils.formatBytes(st.totalApkBytes),
                                                FormatUtils.formatBytes(preservedBytes)
                                            )
                                        }
                                        isInspectingSdApk -> stringResource(R.string.install_step_preparing, game.displayName)
                                        sdApkStatus != null && !sdApkStatus!!.missingReason.isNullOrBlank() -> {
                                            stringResource(
                                                R.string.app_detail_apk_missing_desc,
                                                FormatUtils.formatBytes(preservedBytes),
                                                sdApkStatus!!.missingReason!!
                                            )
                                        }
                                        else -> stringResource(
                                            R.string.app_detail_uninstalled_banner_desc,
                                            FormatUtils.formatBytes(preservedBytes)
                                        )
                                    }
                                    Text(
                                        text = statusDesc,
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.5.sp, lineHeight = 13.5.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (isApkCompleteReady && onInstallFromSd != null) {
                                Button(
                                    onClick = { sdApkStatus?.let { onInstallFromSd(it) } },
                                    enabled = !isMoving,
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = readyEmerald,
                                        contentColor = Color.White
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 44.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ArrowDownward,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.btn_install_app_from_mountx),
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                                    )
                                }
                            } else if (!isInspectingSdApk && !isApkCompleteReady) {
                                OutlinedButton(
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
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, warnAmber.copy(alpha = 0.6f)),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 44.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.btn_install_manually_store),
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = warnAmber
                                    )
                                }
                            }
                        }
                    }
                }

                // Capsule Tab Row (Storage vs Manage)
                DetailCapsuleTabRow(
                    selectedTabIndex = pagerState.targetPage,
                    onTabSelected = { index ->
                        coroutineScope.launch {
                            pagerState.animateScrollToPage(index)
                        }
                    }
                )
            }

            // ── SWIPEABLE HORIZONTAL PAGER CONTENT WITH PULL TO REFRESH ──
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = { onRefresh?.invoke() },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    when (page) {
                        0 -> StorageTabContent(
                            game = game,
                            mountPoints = currentMountPoints,
                            breakdown = breakdown,
                            availableDisks = availableDisks,
                            internalFreeBytes = internalFreeBytes,
                            isMoving = isMoving,
                            moveMessage = moveMessage,
                            healthTelemetry = healthTelemetry,
                            sdBase = sdBase,
                            onMove = { dir, pts, disk, partition, strategy ->
                                val updatedPoints = currentMountPoints.map { pt ->
                                    if (dir == MoveDirection.TO_SD) {
                                        val oldBase = sdBase
                                        val newBase = partition?.mountPoint ?: disk?.mountPath ?: sdBase
                                        val newSourcePath = if (pt.sourcePath.startsWith(oldBase)) {
                                            pt.sourcePath.replaceFirst(oldBase, newBase)
                                        } else if (!pt.sourcePath.startsWith(newBase)) {
                                            "$newBase/${pt.sourcePath.trimStart('/')}"
                                        } else {
                                            pt.sourcePath
                                        }
                                        pt.copy(diskUuid = partition?.uuid ?: disk?.uuid, sourcePath = newSourcePath)
                                    } else {
                                        pt
                                    }
                                }
                                currentMountPoints = updatedPoints
                                onUpdateMountPoints?.invoke(updatedPoints)
                                onMoveMountPoints(dir, pts, disk, partition, strategy)
                            },
                            onMount = {
                                onMount?.invoke() ?: onToggleMount?.invoke()
                            },
                            onUnmount = {
                                onUnmount?.invoke() ?: onToggleMount?.invoke()
                            },
                            onMountPointsChanged = { updated ->
                                currentMountPoints = updated
                                onUpdateMountPoints?.invoke(updated)
                            },
                            onDirectMountMountPoints = { pts, base ->
                                val updatedPoints = currentMountPoints.map { pt ->
                                    val matching = pts.firstOrNull { it.id == pt.id || it.resolveCategory() == pt.resolveCategory() }
                                    matching?.copy(enabled = true) ?: pt
                                }.toMutableList()
                                for (newPt in pts) {
                                    if (updatedPoints.none { it.id == newPt.id || it.resolveCategory() == newPt.resolveCategory() }) {
                                        updatedPoints.add(newPt.copy(enabled = true))
                                    }
                                }
                                currentMountPoints = updatedPoints
                                onUpdateMountPoints?.invoke(updatedPoints)
                                onDirectMountMountPoints(pts, base)
                            },
                            onUnmountMountPoints = { pts ->
                                val updatedPoints = currentMountPoints.map { pt ->
                                    if (pts.any { it.id == pt.id || it.resolveCategory() == pt.resolveCategory() }) {
                                        pt.copy(enabled = false)
                                    } else pt
                                }
                                currentMountPoints = updatedPoints
                                onUpdateMountPoints?.invoke(updatedPoints)
                                onUnmountMountPoints(pts)
                            },
                            packageInfo = packageInfo,
                            onDeleteCategoryData = onDeleteCategoryData
                        )
                        1 -> AppInfoTabContent(
                            game = game,
                            packageInfo = packageInfo,
                            onMount = onMount,
                            onToggleMount = onToggleMount,
                            onReconcilePermissions = onReconcilePermissions
                        )
                    }
                }
            }
        }

        // Overlay error dialog fallback (progress and success are handled by unified OperationProgressDialog)
        if (!isMoving && !moveMessage.isNullOrBlank() && moveMessage != "SUCCESS") {
            AlertDialog(
                onDismissRequest = onClearMoveMessage,
                title = { Text(stringResource(R.string.common_error)) },
                text = { Text(moveMessage) },
                confirmButton = {
                    TextButton(onClick = onClearMoveMessage) {
                        Text(stringResource(R.string.common_ok))
                    }
                }
            )
        }
    }
}

/**
 * Modern Capsule / Pill Tab Bar for switching between Storage & Manage views.
 */
@Composable
private fun DetailCapsuleTabRow(
    selectedTabIndex: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val tabs = listOf(
        stringResource(R.string.game_detail_tab_storage),
        stringResource(R.string.game_detail_tab_info)
    )

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            tabs.forEachIndexed { index, title ->
                val isSelected = selectedTabIndex == index
                Surface(
                    onClick = { onTabSelected(index) },
                    shape = RoundedCornerShape(8.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.primary
                            else Color.Transparent,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/**
 * Data representation for the 6 unified game data categories.
 */
private data class UnifiedCategoryItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val bytes: Long,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val iconTint: Color,
    val isMicroSd: Boolean,
    val isRisk: Boolean = false,
    val mountCategory: MountPointCategory,
    val internalPath: String = "",
    val internalBytes: Long = 0L,
    val sdPath: String = "",
    val sdBytes: Long = 0L,
    val isCategoryMounted: Boolean = false,
    val preserveMedia: Boolean = false,
    val userId: Int = 0,
    val isUsbOtg: Boolean = false,
    val storageTitle: String? = null,
    val isVirtualContainer: Boolean = false,
    val migrationMethod: InternalMigrationMethod = InternalMigrationMethod.AUTO
)

private fun resolveUserIdFromPath(path: String): Int {
    return when {
        path.contains("/emulated/999/") || path.contains("/user/999/") || path.contains("/media/999/") || path.contains("/users/999/") -> 999
        path.contains("/emulated/10/") || path.contains("/user/10/") || path.contains("/media/10/") || path.contains("/users/10/") -> 10
        else -> 0
    }
}

private fun resolveSdPath(sdBase: String, relativeMountXPath: String): String {
    val legacyRelative = relativeMountXPath.removePrefix("MountX/")
    val legacyFile = java.io.File("$sdBase/$legacyRelative")
    return if (legacyFile.exists()) {
        "$sdBase/$legacyRelative"
    } else {
        "$sdBase/$relativeMountXPath"
    }
}

/**
 * Resolves the external disk and partition holding [samplePaths] via longest mount-point prefix
 * matching so multi-partition TO_INTERNAL transfers always identify their true source partition.
 */
private fun resolveSourceDiskAndPartition(
    samplePaths: List<String>,
    disks: List<SdCardDiskInfo>,
    fallbackBase: String
): Pair<SdCardDiskInfo?, PartitionInfo?> {
    fun matchPath(rawPath: String): Pair<SdCardDiskInfo?, PartitionInfo?>? {
        val clean = rawPath.trimEnd('/')
        if (clean.isBlank()) return null
        val partMatch = disks.flatMap { disk ->
            disk.partitions.mapNotNull { part ->
                val mp = part.mountPoint?.trimEnd('/')?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                if (clean == mp || clean.startsWith("$mp/")) Triple(disk, part, mp.length) else null
            }
        }.maxByOrNull { it.third }
        if (partMatch != null) return Pair(partMatch.first, partMatch.second)
        val diskMatch = disks.firstOrNull { disk ->
            val mp = disk.mountPath.trimEnd('/')
            mp.isNotBlank() && (clean == mp || clean.startsWith("$mp/"))
        }
        return diskMatch?.let { d ->
            val p = d.partitions.firstOrNull { it.mountPoint?.trimEnd('/') == d.mountPath.trimEnd('/') } ?: d.primaryPartition
            Pair(d, p)
        }
    }

    for (path in samplePaths) {
        matchPath(path)?.let { return it }
    }
    matchPath(fallbackBase)?.let { return it }
    val fallbackDisk = disks.firstOrNull()
    return Pair(fallbackDisk, fallbackDisk?.primaryPartition)
}

private fun isPosixStorageTarget(
    sdBase: String,
    availableDisks: List<SdCardDiskInfo> = emptyList(),
    targetPartition: PartitionInfo? = null
): Boolean {
    val fsType = (targetPartition?.fsType
        ?: availableDisks.flatMap { it.partitions }.firstOrNull { part ->
            part.mountPoint != null && sdBase.startsWith(part.mountPoint)
        }?.fsType
        ?: if (sdBase.startsWith("/data/sdext")) "f2fs" else "").lowercase()
    return fsType in listOf("ext4", "f2fs", "ext2", "ext3", "btrfs", "xfs")
}

private fun buildTargetMountPoints(
    selectedCategoryIds: Set<String>,
    currentMountPoints: List<MountPointConfig>,
    game: GameEntry,
    sdBase: String,
    packageInfo: android.content.pm.PackageInfo? = null,
    availableDisks: List<SdCardDiskInfo> = emptyList(),
    targetPartition: PartitionInfo? = null,
    direction: MoveDirection = MoveDirection.TO_SD,
    migrationMethods: Map<String, InternalMigrationMethod> = emptyMap()
): List<MountPointConfig> {
    val result = mutableListOf<MountPointConfig>()
    val pkg = game.packageName
    val apkSrc = packageInfo?.applicationInfo?.sourceDir
    val apkDir = if (!apkSrc.isNullOrBlank()) {
        if (apkSrc.endsWith(".apk")) java.io.File(apkSrc).parent ?: apkSrc else apkSrc
    } else "/data/app/$pkg"
    val libDir = packageInfo?.applicationInfo?.nativeLibraryDir ?: "$apkDir/lib"
    val isPosixTarget = isPosixStorageTarget(sdBase, availableDisks, targetPartition)

    for (catId in selectedCategoryIds) {
        val existing = currentMountPoints
            .sortedWith(
                compareByDescending<MountPointConfig> { it.enabled }
                    .thenByDescending { !it.id.startsWith("legacy_") || it.diskUuid != null }
                    .thenByDescending { it.category == MountPointCategory.CUSTOM }
                    .thenByDescending { it.sizeBytes }
            )
            .firstOrNull { pt ->
                when (catId) {
                    "data" -> pt.resolveCategory() == MountPointCategory.EXTERNAL_DATA
                    "obb" -> pt.resolveCategory() == MountPointCategory.OBB_STORAGE
                    "media" -> pt.resolveCategory() == MountPointCategory.MEDIA_DOWNLOADS
                    "apk" -> pt.resolveCategory() == MountPointCategory.APP_PACKAGE && !pt.isLibTarget() && pt.id != "lib"
                    "lib" -> pt.isLibTarget()
                    "private", "private_internal" -> (pt.resolveCategory() == MountPointCategory.PRIVATE_INTERNAL || pt.id in listOf("private", "private_internal")) && !pt.targetPath.contains("/cache", ignoreCase = true)
                    "cache" -> pt.resolveCategory() == MountPointCategory.CACHE_SHADERS || pt.targetPath.contains("/cache", ignoreCase = true) || pt.id == "cache"
                    else -> pt.id == catId
                }
            }

        val isPrivateCat = catId in listOf("private", "private_internal") || existing?.resolveCategory() == MountPointCategory.PRIVATE_INTERNAL
        val isCacheCat = catId == "cache" || existing?.resolveCategory() == MountPointCategory.CACHE_SHADERS
        val isApkCat = (catId == "apk" || existing?.resolveCategory() == MountPointCategory.APP_PACKAGE) && !(existing?.isLibTarget() ?: (catId == "lib"))
        val isLibCat = catId == "lib" || existing?.isLibTarget() == true
        val isInternalCat = isPrivateCat || isCacheCat || isApkCat || isLibCat || existing?.isInternalSandboxOrPackageCategory() == true

        val method = if (isInternalCat) {
            migrationMethods[catId] ?: migrationMethods["default"] ?: existing?.migrationMethod ?: InternalMigrationMethod.AUTO
        } else {
            InternalMigrationMethod.NATIVE_FOLDER
        }

        val isContainer = when {
            !isInternalCat -> false
            direction == MoveDirection.TO_INTERNAL -> existing?.isEffectivelyVirtualContainer() ?: false
            else -> when (method) {
                InternalMigrationMethod.AUTO -> !isPosixTarget
                InternalMigrationMethod.CONTAINER_IMG -> true
                InternalMigrationMethod.NATIVE_FOLDER -> false
            }
        }

        val containerPath = if (isContainer) {
            when {
                isLibCat -> "$sdBase/.mountx/containers/${pkg}_lib.img"
                isApkCat -> "$sdBase/.mountx/containers/${pkg}_apk.img"
                isCacheCat -> "$sdBase/.mountx/containers/${pkg}_cache.img"
                else -> "$sdBase/.mountx/containers/${pkg}_data.img"
            }
        } else null

        if (existing != null) {
            val updatedSource = when {
                direction == MoveDirection.TO_INTERNAL && existing.sourcePath.isNotBlank() -> existing.sourcePath
                isContainer -> containerPath!!
                isLibCat -> "$sdBase/MountX/lib/$pkg"
                isApkCat -> "$sdBase/MountX/app/$pkg"
                isCacheCat -> "$sdBase/MountX/cache/$pkg"
                isPrivateCat -> "$sdBase/MountX/data/$pkg"
                existing.resolveCategory() == MountPointCategory.EXTERNAL_DATA -> {
                    val subFolder = if (existing.targetPath.endsWith("/files")) "MountX/Android/data/$pkg/files" else "MountX/Android/data/$pkg"
                    if (existing.sourcePath.isNotBlank() && (existing.diskUuid != null || existing.id.startsWith("custom_")) && existing.sourcePath.startsWith(sdBase)) {
                        existing.sourcePath
                    } else {
                        resolveSdPath(sdBase, subFolder)
                    }
                }
                existing.resolveCategory() == MountPointCategory.OBB_STORAGE -> {
                    if (existing.sourcePath.isNotBlank() && (existing.diskUuid != null || existing.id.startsWith("custom_")) && existing.sourcePath.startsWith(sdBase)) {
                        existing.sourcePath
                    } else {
                        resolveSdPath(sdBase, "MountX/Android/obb/$pkg")
                    }
                }
                existing.resolveCategory() == MountPointCategory.MEDIA_DOWNLOADS -> {
                    if (existing.sourcePath.isNotBlank() && (existing.diskUuid != null || existing.id.startsWith("custom_")) && existing.sourcePath.startsWith(sdBase)) {
                        existing.sourcePath
                    } else {
                        resolveSdPath(sdBase, "MountX/Android/media/$pkg")
                    }
                }
                existing.resolveCategory() == MountPointCategory.GAME_ASSETS -> resolveSdPath(sdBase, "MountX/Android/data/$pkg/files")
                else -> existing.sourcePath
            }
            val updatedTarget = when {
                isContainer || isPrivateCat -> if (existing.targetPath.isNotBlank() && existing.targetPath.startsWith("/data")) existing.targetPath else "/data/user/0/$pkg"
                isCacheCat -> if (existing.targetPath.isNotBlank() && existing.targetPath.startsWith("/data")) existing.targetPath else "/data/user/0/$pkg/cache"
                isLibCat -> libDir
                isApkCat -> apkDir
                existing.resolveCategory() == MountPointCategory.EXTERNAL_DATA -> if (existing.targetPath.startsWith("/sdcard")) "/data/media/0/Android/data/$pkg" else existing.targetPath
                existing.resolveCategory() == MountPointCategory.OBB_STORAGE -> if (existing.targetPath.startsWith("/sdcard")) "/data/media/0/Android/obb/$pkg" else existing.targetPath
                existing.resolveCategory() == MountPointCategory.MEDIA_DOWNLOADS -> if (existing.targetPath.startsWith("/sdcard")) "/data/media/0/Android/media/$pkg" else existing.targetPath
                else -> existing.targetPath
            }
            result.add(
                existing.copy(
                    sourcePath = updatedSource,
                    targetPath = updatedTarget,
                    enabled = true,
                    isVirtualContainer = isContainer,
                    containerImgPath = if (direction == MoveDirection.TO_INTERNAL && !existing.containerImgPath.isNullOrBlank()) {
                        existing.containerImgPath
                    } else {
                        containerPath
                    },
                    migrationMethod = method
                )
            )
        } else {
            val synthesized = when (catId) {
                "data" -> MountPointConfig(
                    id = "ext_data_$pkg",
                    category = MountPointCategory.EXTERNAL_DATA,
                    sourcePath = resolveSdPath(sdBase, "MountX/Android/data/$pkg"),
                    targetPath = "/data/media/0/Android/data/$pkg",
                    enabled = true,
                    migrationMethod = InternalMigrationMethod.NATIVE_FOLDER
                )
                "obb" -> MountPointConfig(
                    id = "ext_obb_$pkg",
                    category = MountPointCategory.OBB_STORAGE,
                    sourcePath = resolveSdPath(sdBase, "MountX/Android/obb/$pkg"),
                    targetPath = "/data/media/0/Android/obb/$pkg",
                    enabled = true,
                    migrationMethod = InternalMigrationMethod.NATIVE_FOLDER
                )
                "media" -> MountPointConfig(
                    id = "ext_media_$pkg",
                    category = MountPointCategory.MEDIA_DOWNLOADS,
                    sourcePath = resolveSdPath(sdBase, "MountX/Android/media/$pkg"),
                    targetPath = "/data/media/0/Android/media/$pkg",
                    enabled = true,
                    migrationMethod = InternalMigrationMethod.NATIVE_FOLDER
                )
                "apk" -> MountPointConfig(
                    id = "apk_$pkg",
                    category = MountPointCategory.APP_PACKAGE,
                    sourcePath = if (isContainer) containerPath!! else "$sdBase/MountX/app/$pkg",
                    targetPath = apkDir,
                    enabled = true,
                    isVirtualContainer = isContainer,
                    containerImgPath = containerPath,
                    migrationMethod = method
                )
                "lib" -> MountPointConfig(
                    id = "lib_$pkg",
                    category = MountPointCategory.APP_PACKAGE,
                    sourcePath = if (isContainer) containerPath!! else "$sdBase/MountX/lib/$pkg",
                    targetPath = libDir,
                    enabled = true,
                    isVirtualContainer = isContainer,
                    containerImgPath = containerPath,
                    migrationMethod = method
                )
                "private", "private_internal" -> MountPointConfig(
                    id = "private_$pkg",
                    category = MountPointCategory.PRIVATE_INTERNAL,
                    sourcePath = if (isContainer) containerPath!! else "$sdBase/MountX/data/$pkg",
                    targetPath = "/data/user/0/$pkg",
                    enabled = true,
                    isVirtualContainer = isContainer,
                    containerImgPath = containerPath,
                    migrationMethod = method
                )
                "cache" -> MountPointConfig(
                    id = "cache_$pkg",
                    category = MountPointCategory.CACHE_SHADERS,
                    sourcePath = if (isContainer) containerPath!! else "$sdBase/MountX/cache/$pkg",
                    targetPath = "/data/user/0/$pkg/cache",
                    enabled = true,
                    isVirtualContainer = isContainer,
                    containerImgPath = containerPath,
                    migrationMethod = method
                )
                else -> null
            }
            if (synthesized != null) result.add(synthesized)
        }
    }
    return result
}

@Composable
private fun StepBadge(
    stepNumber: Int,
    label: String,
    isActive: Boolean,
    isDone: Boolean,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(20.dp)
                .background(
                    color = when {
                        isDone -> CyberEmerald
                        isActive -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    },
                    shape = CircleShape
                )
        ) {
            if (isDone) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(12.dp)
                )
            } else {
                Text(
                    text = stepNumber.toString(),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = if (isActive) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.5.sp,
                fontWeight = if (isActive || isDone) FontWeight.Bold else FontWeight.Medium
            ),
            color = if (isActive) MaterialTheme.colorScheme.primary
                    else if (isDone) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SummaryRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/**
 * Tab 0: Unified Storage Tab (Concentric Chart + Kategori Data Game + In-Place Selection + Sticky Actions)
 */
@Composable
private fun StorageTabContent(
    game: GameEntry,
    mountPoints: List<MountPointConfig>,
    breakdown: AppStorageBreakdown?,
    availableDisks: List<SdCardDiskInfo>,
    internalFreeBytes: Long,
    isMoving: Boolean,
    moveMessage: String?,
    healthTelemetry: AppHealthTelemetry? = null,
    sdBase: String = "/data/sdext2",
    packageInfo: android.content.pm.PackageInfo? = null,
    onMove: (MoveDirection, List<MountPointConfig>, SdCardDiskInfo?, PartitionInfo?, ConflictStrategy) -> Unit,
    onDirectMountMountPoints: (List<MountPointConfig>, String) -> Unit = { _, _ -> },
    onUnmountMountPoints: (List<MountPointConfig>) -> Unit = {},
    onMount: () -> Unit,
    onUnmount: () -> Unit,
    onMountPointsChanged: (List<MountPointConfig>) -> Unit,
    onDeleteCategoryData: (String, CategoryDeleteLocation, (Boolean, String?) -> Unit) -> Unit = { _, _, _ -> },
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val safeBreakdown = breakdown ?: AppStorageBreakdown()
    var isSelectionMode by remember { mutableStateOf(false) }
    var selectedCategoryIds by remember { mutableStateOf(setOf("data", "obb")) }
    var targetModalMode by remember { mutableStateOf(TargetModalMode.TRANSFER) }
    var showTargetModal by remember { mutableStateOf(false) }
    var showBatchUnmountConfirmDialog by remember { mutableStateOf(false) }
    var occlusionWarningData by remember { mutableStateOf<OcclusionWarningData?>(null) }
    var inspectingCategory by remember { mutableStateOf<UnifiedCategoryItem?>(null) }
    var categoryToDelete by remember { mutableStateOf<UnifiedCategoryItem?>(null) }
    var isDeletingCategory by remember { mutableStateOf(false) }
    var migrationConfirmData by remember { mutableStateOf<MigrationConfirmData?>(null) }
    var showUnmountConfirmDialog by remember { mutableStateOf(false) }
    var showNeedMigrationDialog by remember { mutableStateOf(false) }
    var showAddCustomDialog by remember { mutableStateOf(false) }

    // Hierarchical Step-by-Step Back Navigation inside Storage Tab
    BackHandler(enabled = occlusionWarningData != null) {
        occlusionWarningData = null
    }
    BackHandler(enabled = occlusionWarningData == null && showBatchUnmountConfirmDialog) {
        showBatchUnmountConfirmDialog = false
    }
    BackHandler(enabled = occlusionWarningData == null && !showBatchUnmountConfirmDialog && showNeedMigrationDialog) {
        showNeedMigrationDialog = false
    }
    BackHandler(enabled = !showNeedMigrationDialog && showAddCustomDialog) {
        showAddCustomDialog = false
    }
    BackHandler(enabled = !showNeedMigrationDialog && !showAddCustomDialog && showUnmountConfirmDialog) {
        showUnmountConfirmDialog = false
    }
    BackHandler(enabled = !showNeedMigrationDialog && !showAddCustomDialog && !showUnmountConfirmDialog && migrationConfirmData != null) {
        migrationConfirmData = null
    }
    BackHandler(enabled = !showNeedMigrationDialog && !showAddCustomDialog && !showUnmountConfirmDialog && migrationConfirmData == null && categoryToDelete != null) {
        if (!isDeletingCategory) {
            categoryToDelete = null
        }
    }
    BackHandler(enabled = !showNeedMigrationDialog && !showAddCustomDialog && !showUnmountConfirmDialog && migrationConfirmData == null && categoryToDelete == null && inspectingCategory != null) {
        inspectingCategory = null
    }
    BackHandler(enabled = !showNeedMigrationDialog && !showAddCustomDialog && !showUnmountConfirmDialog && migrationConfirmData == null && categoryToDelete == null && inspectingCategory == null && showTargetModal) {
        showTargetModal = false
    }
    BackHandler(enabled = !showNeedMigrationDialog && !showAddCustomDialog && !showUnmountConfirmDialog && migrationConfirmData == null && categoryToDelete == null && inspectingCategory == null && !showTargetModal && isSelectionMode) {
        isSelectionMode = false
    }

    val isRealDataOnSd = safeBreakdown.ext2Bytes > 0L
    val isMounted = safeBreakdown.isExt1Mounted || game.mountStatus == MountStatus.MOUNTED

    val defaultMicroSdTitle = remember(availableDisks) {
        availableDisks.firstOrNull { it.diskType != DiskType.USB_OTG }?.hardwareTitle ?: "MicroSD"
    }

    val categories = remember(safeBreakdown, isMounted, mountPoints, packageInfo, sdBase, availableDisks, defaultMicroSdTitle) {
        val prioritizedPoints = mountPoints.sortedWith(
            compareByDescending<MountPointConfig> { it.enabled }
                .thenByDescending { !it.id.startsWith("legacy_") || it.diskUuid != null }
                .thenByDescending { it.category == MountPointCategory.CUSTOM }
                .thenByDescending { it.sizeBytes }
        )

        val pkg = game.packageName
        val apkSrc = packageInfo?.applicationInfo?.sourceDir ?: "/data/app"
        val apkInternalDir = if (apkSrc.endsWith(".apk")) java.io.File(apkSrc).parent ?: apkSrc else apkSrc
        val libSrc = packageInfo?.applicationInfo?.nativeLibraryDir ?: "/data/app/$pkg/lib"

        val defaultUsbOtgTitle = context.getString(R.string.manage_location_badge_usb_otg)

        fun getDiskDetails(path: String, diskUuid: String?): Pair<Boolean, String?> {
            val resolvedUuid = diskUuid
                ?: prioritizedPoints.firstOrNull { !it.diskUuid.isNullOrBlank() }?.diskUuid
            val disk = availableDisks.firstOrNull { d ->
                (resolvedUuid != null && (d.partitions.any { it.uuid.equals(resolvedUuid, ignoreCase = true) } || d.devicePath.contains(resolvedUuid))) ||
                (path.isNotBlank() && d.partitions.any { it.mountPoint != null && path.startsWith(it.mountPoint) })
            } ?: availableDisks.firstOrNull { it.diskType != DiskType.USB_OTG }
            val isUsb = disk?.diskType == DiskType.USB_OTG || path.startsWith("/mnt/media_rw/")
            val label = disk?.hardwareTitle ?: if (isUsb) defaultUsbOtgTitle else defaultMicroSdTitle
            return Pair(isUsb, label)
        }

        fun resolveCategoryStorageState(
            internalBytes: Long,
            externalBytes: Long,
            isKernelMounted: Boolean,
            isPointEnabled: Boolean,
            defaultDesc: String,
            targetStorageName: String
        ): Triple<Long, String, Boolean> {
            val isActuallyMounted = isKernelMounted && isPointEnabled

            return when {
                isActuallyMounted -> {
                    // Actively mounted to external storage
                    val size = if (externalBytes > 0L) externalBytes else internalBytes
                    Triple(size, defaultDesc, true)
                }
                isPointEnabled -> {
                    // Configured for external storage (migrated), but currently unmounted
                    val size = if (externalBytes > 0L) externalBytes else internalBytes
                    Triple(size, defaultDesc, true)
                }
                else -> {
                    // Unmounted and not configured for external: strictly on Internal Storage.
                    // Require > 64KB before annotating external residue so empty filesystem metadata/skeleton dirs are ignored.
                    val desc = if (externalBytes > 65536L) {
                        context.getString(R.string.category_item_on_storage, defaultDesc, FormatUtils.formatExactBytes(externalBytes), targetStorageName)
                    } else {
                        defaultDesc
                    }
                    val size = if (internalBytes > 0L) internalBytes else 0L
                    Triple(size, desc, false)
                }
            }
        }

        val existingApkPoint = prioritizedPoints.firstOrNull { it.id == "apk" || (it.resolveCategory() == MountPointCategory.APP_PACKAGE && !it.targetPath.contains("/lib")) }
        val apkSdPath = existingApkPoint?.sourcePath ?: "$sdBase/MountX/app/$pkg"
        val (isApkUsb, apkDiskLabel) = getDiskDetails(apkSdPath, existingApkPoint?.diskUuid)
        val internalApkTotalBytes = safeBreakdown.apkBytes + safeBreakdown.dexBytes
        val apkStorageName = if (isApkUsb) (apkDiskLabel ?: defaultUsbOtgTitle) else (apkDiskLabel ?: defaultMicroSdTitle)
        val apkDefaultDesc = context.getString(R.string.category_item_apk_desc)
        val (apkBytes, apkSubtitle, isApkSd) = resolveCategoryStorageState(
            internalBytes = internalApkTotalBytes,
            externalBytes = safeBreakdown.ext2ApkBytes,
            isKernelMounted = safeBreakdown.isApkMounted,
            isPointEnabled = isMounted && existingApkPoint?.enabled == true,
            defaultDesc = apkDefaultDesc,
            targetStorageName = apkStorageName
        )
        val isApkCatMounted = isApkSd && isMounted && existingApkPoint?.enabled == true && safeBreakdown.isApkMounted

        val existingLibPoint = prioritizedPoints.firstOrNull { it.id == "lib" || (it.resolveCategory() == MountPointCategory.APP_PACKAGE && it.targetPath.contains("/lib")) }
        val libSdPath = existingLibPoint?.sourcePath ?: "$sdBase/MountX/lib/$pkg"
        val (isLibUsb, libDiskLabel) = getDiskDetails(libSdPath, existingLibPoint?.diskUuid)
        val libStorageName = if (isLibUsb) (libDiskLabel ?: defaultUsbOtgTitle) else (libDiskLabel ?: defaultMicroSdTitle)
        val libDefaultDesc = context.getString(R.string.category_item_lib_desc)
        val (libBytes, libSubtitle, isLibSd) = resolveCategoryStorageState(
            internalBytes = safeBreakdown.libBytes,
            externalBytes = safeBreakdown.ext2LibBytes,
            isKernelMounted = safeBreakdown.isLibMounted,
            isPointEnabled = isMounted && existingLibPoint?.enabled == true,
            defaultDesc = libDefaultDesc,
            targetStorageName = libStorageName
        )
        val isLibCatMounted = isLibSd && isMounted && existingLibPoint?.enabled == true && safeBreakdown.isLibMounted

        val existingPrivatePoint = prioritizedPoints.firstOrNull { it.id == "private" || it.resolveCategory() == MountPointCategory.PRIVATE_INTERNAL }
        val isDefaultPosix = isPosixStorageTarget(sdBase, availableDisks)
        val privateSdPath = existingPrivatePoint?.sourcePath
            ?: if (isDefaultPosix) "$sdBase/MountX/data/$pkg" else "$sdBase/.mountx/containers/${pkg}_data.img"
        val (isPrivateUsb, privateDiskLabel) = getDiskDetails(privateSdPath, existingPrivatePoint?.diskUuid)
        val privateStorageName = if (isPrivateUsb) (privateDiskLabel ?: defaultUsbOtgTitle) else (privateDiskLabel ?: defaultMicroSdTitle)
        val privateDefaultDesc = context.getString(R.string.category_item_private_desc)
        val (privateBytes, privateSubtitle, isPrivateSd) = resolveCategoryStorageState(
            internalBytes = safeBreakdown.dataBytes,
            externalBytes = safeBreakdown.ext2PrivateBytes,
            isKernelMounted = safeBreakdown.isPrivateMounted,
            isPointEnabled = isMounted && existingPrivatePoint?.enabled == true,
            defaultDesc = privateDefaultDesc,
            targetStorageName = privateStorageName
        )
        val isPrivateCatMounted = isPrivateSd && isMounted && existingPrivatePoint?.enabled == true && safeBreakdown.isPrivateMounted

        val existingCachePoint = prioritizedPoints.firstOrNull { it.id == "cache" || it.resolveCategory() == MountPointCategory.CACHE_SHADERS }
        val cacheSdPath = existingCachePoint?.sourcePath ?: "$sdBase/MountX/cache/$pkg"
        val (isCacheUsb, cacheDiskLabel) = getDiskDetails(cacheSdPath, existingCachePoint?.diskUuid)
        val cacheStorageName = if (isCacheUsb) (cacheDiskLabel ?: defaultUsbOtgTitle) else (cacheDiskLabel ?: defaultMicroSdTitle)
        val cacheDefaultDesc = context.getString(R.string.category_item_cache_desc)
        val (cacheBytes, cacheSubtitle, isCacheSd) = resolveCategoryStorageState(
            internalBytes = safeBreakdown.cacheBytes,
            externalBytes = safeBreakdown.ext2CacheBytes,
            isKernelMounted = safeBreakdown.isCacheMounted,
            isPointEnabled = isMounted && existingCachePoint?.enabled == true,
            defaultDesc = cacheDefaultDesc,
            targetStorageName = cacheStorageName
        )
        val isCacheCatMounted = isCacheSd && isMounted && existingCachePoint?.enabled == true && safeBreakdown.isCacheMounted

        val existingDataPoint = prioritizedPoints.firstOrNull { it.resolveCategory() == MountPointCategory.EXTERNAL_DATA }
        val dataSdPath = existingDataPoint?.sourcePath ?: resolveSdPath(sdBase, "MountX/Android/data/$pkg")
        val (isDataUsb, dataDiskLabel) = getDiskDetails(dataSdPath, existingDataPoint?.diskUuid)
        val dataStorageName = if (isDataUsb) (dataDiskLabel ?: defaultUsbOtgTitle) else (dataDiskLabel ?: defaultMicroSdTitle)
        val dataDefaultDesc = context.getString(R.string.category_item_data_desc)
        val (dataBytes, dataSubtitle, isDataSd) = resolveCategoryStorageState(
            internalBytes = safeBreakdown.ext1DataBytes,
            externalBytes = safeBreakdown.ext2DataBytes,
            isKernelMounted = safeBreakdown.isDataMounted,
            isPointEnabled = isMounted && existingDataPoint?.enabled == true,
            defaultDesc = dataDefaultDesc,
            targetStorageName = dataStorageName
        )
        val isDataCatMounted = isDataSd && isMounted && existingDataPoint?.enabled == true && safeBreakdown.isDataMounted

        val existingObbPoint = prioritizedPoints.firstOrNull { it.resolveCategory() == MountPointCategory.OBB_STORAGE }
        val obbSdPath = existingObbPoint?.sourcePath ?: resolveSdPath(sdBase, "MountX/Android/obb/$pkg")
        val (isObbUsb, obbDiskLabel) = getDiskDetails(obbSdPath, existingObbPoint?.diskUuid)
        val obbStorageName = if (isObbUsb) (obbDiskLabel ?: defaultUsbOtgTitle) else (obbDiskLabel ?: defaultMicroSdTitle)
        val obbDefaultDesc = context.getString(R.string.category_item_obb_desc)
        val (obbBytes, obbSubtitle, isObbSd) = resolveCategoryStorageState(
            internalBytes = safeBreakdown.ext1ObbBytes,
            externalBytes = safeBreakdown.ext2ObbBytes,
            isKernelMounted = safeBreakdown.isObbMounted,
            isPointEnabled = isMounted && existingObbPoint?.enabled == true,
            defaultDesc = obbDefaultDesc,
            targetStorageName = obbStorageName
        )
        val isObbCatMounted = isObbSd && isMounted && existingObbPoint?.enabled == true && safeBreakdown.isObbMounted

        val existingMediaPoint = prioritizedPoints.firstOrNull { it.resolveCategory() == MountPointCategory.MEDIA_DOWNLOADS }
        val mediaSdPath = existingMediaPoint?.sourcePath ?: resolveSdPath(sdBase, "MountX/Android/media/$pkg")
        val (isMediaUsb, mediaDiskLabel) = getDiskDetails(mediaSdPath, existingMediaPoint?.diskUuid)
        val mediaStorageName = if (isMediaUsb) (mediaDiskLabel ?: defaultUsbOtgTitle) else (mediaDiskLabel ?: defaultMicroSdTitle)
        val hasMedia = safeBreakdown.ext1MediaBytes > 16 * 1024L || safeBreakdown.ext2MediaBytes > 16 * 1024L || existingMediaPoint != null
        val mediaDefaultDesc = context.getString(R.string.category_item_media_desc)
        val (mediaBytes, mediaSubtitle, isMediaSd) = resolveCategoryStorageState(
            internalBytes = safeBreakdown.ext1MediaBytes,
            externalBytes = safeBreakdown.ext2MediaBytes,
            isKernelMounted = safeBreakdown.isMediaMounted,
            isPointEnabled = isMounted && existingMediaPoint?.enabled == true,
            defaultDesc = mediaDefaultDesc,
            targetStorageName = mediaStorageName
        )
        val isMediaCatMounted = isMediaSd && isMounted && existingMediaPoint?.enabled == true && safeBreakdown.isMediaMounted

        val mediaItem = if (hasMedia) {
            val mediaInternal = existingMediaPoint?.targetPath ?: "/data/media/0/Android/media/$pkg"
            val mediaSd = existingMediaPoint?.sourcePath ?: resolveSdPath(sdBase, "MountX/Android/media/$pkg")
            UnifiedCategoryItem(
                id = "media",
                title = context.getString(R.string.category_item_media_title),
                subtitle = mediaSubtitle,
                bytes = mediaBytes,
                icon = Icons.Default.PermMedia,
                iconTint = Color(0xFF8E24AA),
                isMicroSd = isMediaSd,
                isRisk = false,
                mountCategory = MountPointCategory.MEDIA_DOWNLOADS,
                internalPath = mediaInternal,
                internalBytes = if (isMediaCatMounted) 0L else safeBreakdown.ext1MediaBytes,
                sdPath = mediaSd,
                sdBytes = if (isMediaCatMounted) {
                    if (safeBreakdown.ext2MediaBytes > 0L) safeBreakdown.ext2MediaBytes else safeBreakdown.ext1MediaBytes
                } else {
                    safeBreakdown.ext2MediaBytes
                },
                isCategoryMounted = isMediaCatMounted,
                preserveMedia = existingMediaPoint?.preserveMedia ?: true,
                userId = resolveUserIdFromPath(mediaInternal),
                isUsbOtg = isMediaUsb,
                storageTitle = mediaDiskLabel
            )
        } else null

        val customItems = mountPoints.filter { pt ->
            pt.id != existingDataPoint?.id &&
            pt.id != existingObbPoint?.id &&
            pt.id != existingMediaPoint?.id &&
            (pt.resolveCategory() == MountPointCategory.CUSTOM || pt.id.startsWith("custom_"))
        }.map { pt ->
            val isCustomMounted = isMounted && pt.enabled
            val resolvedCustomBytes = if (pt.sizeBytes > 0L) pt.sizeBytes else safeBreakdown.customBytes
            val (isCustomUsb, customDiskLabel) = getDiskDetails(pt.sourcePath, pt.diskUuid)
            UnifiedCategoryItem(
                id = pt.id,
                title = pt.label ?: context.getString(R.string.category_item_custom_title, pt.targetPath.substringAfterLast('/').ifEmpty { pt.targetPath }),
                subtitle = pt.targetPath,
                bytes = resolvedCustomBytes,
                icon = Icons.Default.Folder,
                iconTint = Color(0xFF00897B),
                isMicroSd = isCustomMounted,
                isRisk = false,
                mountCategory = MountPointCategory.CUSTOM,
                internalPath = pt.targetPath,
                internalBytes = if (isCustomMounted) 0L else resolvedCustomBytes,
                sdPath = pt.sourcePath,
                sdBytes = resolvedCustomBytes,
                isCategoryMounted = isCustomMounted,
                preserveMedia = pt.preserveMedia,
                userId = resolveUserIdFromPath(pt.targetPath),
                isUsbOtg = isCustomUsb,
                storageTitle = customDiskLabel
            )
        }

        val dataInternal = existingDataPoint?.targetPath ?: "/data/media/0/Android/data/$pkg"
        val obbInternal = existingObbPoint?.targetPath ?: "/data/media/0/Android/obb/$pkg"

        listOfNotNull(
            UnifiedCategoryItem(
                id = "apk",
                title = context.getString(R.string.category_item_apk_title),
                subtitle = apkSubtitle,
                bytes = apkBytes,
                icon = Icons.Default.Android,
                iconTint = Color(0xFF00897B),
                isMicroSd = isApkSd,
                isRisk = true,
                mountCategory = MountPointCategory.APP_PACKAGE,
                internalPath = apkInternalDir,
                internalBytes = if (isApkCatMounted) 0L else safeBreakdown.apkBytes,
                sdPath = apkSdPath,
                sdBytes = if (isApkCatMounted) {
                    if (safeBreakdown.ext2ApkBytes > 0L) safeBreakdown.ext2ApkBytes else safeBreakdown.apkBytes
                } else safeBreakdown.ext2ApkBytes,
                isCategoryMounted = isApkCatMounted,
                userId = resolveUserIdFromPath(apkInternalDir),
                isUsbOtg = isApkUsb,
                storageTitle = apkDiskLabel,
                isVirtualContainer = existingApkPoint?.isEffectivelyVirtualContainer() ?: false,
                migrationMethod = existingApkPoint?.migrationMethod ?: InternalMigrationMethod.AUTO
            ),
            UnifiedCategoryItem(
                id = "lib",
                title = context.getString(R.string.category_item_lib_title),
                subtitle = libSubtitle,
                bytes = libBytes,
                icon = Icons.Default.Build,
                iconTint = Color(0xFFFB8C00),
                isMicroSd = isLibSd,
                isRisk = true,
                mountCategory = MountPointCategory.APP_PACKAGE,
                internalPath = libSrc,
                internalBytes = if (isLibCatMounted) 0L else safeBreakdown.libBytes,
                sdPath = libSdPath,
                sdBytes = if (isLibCatMounted) {
                    if (safeBreakdown.ext2LibBytes > 0L) safeBreakdown.ext2LibBytes else safeBreakdown.libBytes
                } else safeBreakdown.ext2LibBytes,
                isCategoryMounted = isLibCatMounted,
                userId = resolveUserIdFromPath(libSrc),
                isUsbOtg = isLibUsb,
                storageTitle = libDiskLabel,
                isVirtualContainer = existingLibPoint?.isEffectivelyVirtualContainer() ?: false,
                migrationMethod = existingLibPoint?.migrationMethod ?: InternalMigrationMethod.AUTO
            ),
            UnifiedCategoryItem(
                id = "private",
                title = context.getString(R.string.category_item_private_title),
                subtitle = privateSubtitle,
                bytes = privateBytes,
                icon = Icons.Default.Lock,
                iconTint = Color(0xFF43A047),
                isMicroSd = isPrivateSd,
                isRisk = false,
                mountCategory = MountPointCategory.PRIVATE_INTERNAL,
                internalPath = "/data/user/0/$pkg",
                internalBytes = if (isPrivateCatMounted) 0L else safeBreakdown.dataBytes,
                sdPath = privateSdPath,
                sdBytes = if (isPrivateCatMounted) {
                    if (safeBreakdown.ext2PrivateBytes > 0L) safeBreakdown.ext2PrivateBytes else safeBreakdown.dataBytes
                } else safeBreakdown.ext2PrivateBytes,
                isCategoryMounted = isPrivateCatMounted,
                userId = 0,
                isUsbOtg = isPrivateUsb,
                storageTitle = privateDiskLabel,
                isVirtualContainer = existingPrivatePoint?.isEffectivelyVirtualContainer() ?: false,
                migrationMethod = existingPrivatePoint?.migrationMethod ?: InternalMigrationMethod.AUTO
            ),
            UnifiedCategoryItem(
                id = "cache",
                title = context.getString(R.string.category_item_cache_title),
                subtitle = cacheSubtitle,
                bytes = cacheBytes,
                icon = Icons.Default.Cached,
                iconTint = Color(0xFFFFA000),
                isMicroSd = isCacheSd,
                isRisk = false,
                mountCategory = MountPointCategory.CACHE_SHADERS,
                internalPath = "/data/user/0/$pkg/cache",
                internalBytes = if (isCacheCatMounted) 0L else safeBreakdown.cacheBytes,
                sdPath = cacheSdPath,
                sdBytes = if (isCacheCatMounted) {
                    if (safeBreakdown.ext2CacheBytes > 0L) safeBreakdown.ext2CacheBytes else safeBreakdown.cacheBytes
                } else safeBreakdown.ext2CacheBytes,
                isCategoryMounted = isCacheCatMounted,
                userId = 0,
                isUsbOtg = isCacheUsb,
                storageTitle = cacheDiskLabel,
                isVirtualContainer = existingCachePoint?.isEffectivelyVirtualContainer() ?: false,
                migrationMethod = existingCachePoint?.migrationMethod ?: InternalMigrationMethod.AUTO
            ),
            UnifiedCategoryItem(
                id = "data",
                title = context.getString(R.string.category_item_data_title),
                subtitle = dataSubtitle,
                bytes = dataBytes,
                icon = Icons.Default.Folder,
                iconTint = Color(0xFF00ACC1),
                isMicroSd = isDataSd,
                isRisk = false,
                mountCategory = MountPointCategory.EXTERNAL_DATA,
                internalPath = dataInternal,
                internalBytes = if (isDataCatMounted) 0L else safeBreakdown.ext1DataBytes,
                sdPath = dataSdPath,
                sdBytes = if (isDataCatMounted) {
                    if (safeBreakdown.ext2DataBytes > 0L) safeBreakdown.ext2DataBytes else safeBreakdown.ext1DataBytes
                } else {
                    safeBreakdown.ext2DataBytes
                },
                isCategoryMounted = isDataCatMounted,
                userId = resolveUserIdFromPath(dataInternal),
                isUsbOtg = isDataUsb,
                storageTitle = dataDiskLabel
            ),
            UnifiedCategoryItem(
                id = "obb",
                title = context.getString(R.string.category_item_obb_title),
                subtitle = obbSubtitle,
                bytes = obbBytes,
                icon = Icons.Default.SdStorage,
                iconTint = Color(0xFF1E88E5),
                isMicroSd = isObbSd,
                isRisk = false,
                mountCategory = MountPointCategory.OBB_STORAGE,
                internalPath = obbInternal,
                internalBytes = if (isObbCatMounted) 0L else safeBreakdown.ext1ObbBytes,
                sdPath = obbSdPath,
                sdBytes = if (isObbCatMounted) {
                    if (safeBreakdown.ext2ObbBytes > 0L) safeBreakdown.ext2ObbBytes else safeBreakdown.ext1ObbBytes
                } else {
                    safeBreakdown.ext2ObbBytes
                },
                isCategoryMounted = isObbCatMounted,
                userId = resolveUserIdFromPath(obbInternal),
                isUsbOtg = isObbUsb,
                storageTitle = obbDiskLabel
            ),
            mediaItem
        ) + customItems
    }

    val dynamicExternalBytes = categories.filter { it.isMicroSd }.sumOf { it.bytes }
    val dynamicInternalBytes = categories.filter { !it.isMicroSd }.sumOf { it.bytes }
    val chartBreakdown = remember(safeBreakdown, dynamicInternalBytes, dynamicExternalBytes) {
        if (categories.isNotEmpty() && (dynamicExternalBytes > 0L || dynamicInternalBytes > 0L)) {
            safeBreakdown.copy(
                customInternalBytes = dynamicInternalBytes,
                customMicroSdBytes = dynamicExternalBytes
            )
        } else {
            safeBreakdown
        }
    }
    val hasUsbCategory = categories.any { it.isMicroSd && it.isUsbOtg }
    val extIcon = if (hasUsbCategory) Icons.Default.Usb else Icons.Default.SdCard
    val extColor = if (hasUsbCategory) Color(0xFF00ACC1) else Color(0xFF3BA71A)

    // Complete external storage hardware title (e.g. "Samsung MicroSD YD4QD" or "SanDisk Ultra USB 3.0")
    val resolvedExtFullTitle = remember(categories, availableDisks, defaultMicroSdTitle, hasUsbCategory) {
        val mountedCategoryTitle = categories.firstOrNull { it.isMicroSd && !it.storageTitle.isNullOrBlank() }?.storageTitle
        if (!mountedCategoryTitle.isNullOrBlank()) {
            return@remember mountedCategoryTitle
        }
        val anyCategoryTitle = categories.firstOrNull { !it.storageTitle.isNullOrBlank() }?.storageTitle
        if (!anyCategoryTitle.isNullOrBlank()) {
            return@remember anyCategoryTitle
        }
        val primaryDisk = availableDisks.firstOrNull { it.diskType != DiskType.USB_OTG }
            ?: availableDisks.firstOrNull()
        if (primaryDisk != null && primaryDisk.hardwareTitle.isNotBlank()) {
            return@remember primaryDisk.hardwareTitle
        }
        if (defaultMicroSdTitle.isNotBlank()) defaultMicroSdTitle else if (hasUsbCategory) "USB OTG" else "MicroSD"
    }

    // Smart compact storage label for circular chart center (e.g. "Samsung SD", "SanDisk USB", "MicroSD")
    val resolvedExtShortTitle = remember(resolvedExtFullTitle, hasUsbCategory) {
        val clean = resolvedExtFullTitle.trim()
        when {
            clean.isBlank() -> if (hasUsbCategory) "USB" else "MicroSD"
            clean.length <= 10 -> clean
            clean.contains("MicroSD", ignoreCase = true) -> {
                val idx = clean.indexOf("MicroSD", ignoreCase = true)
                val brand = if (idx > 0) clean.substring(0, idx).trim() else ""
                if (brand.isNotBlank() && brand.length <= 8) "$brand SD" else "MicroSD"
            }
            clean.contains("SD", ignoreCase = true) -> {
                val idx = clean.indexOf("SD", ignoreCase = true)
                val brand = if (idx > 0) clean.substring(0, idx).trim() else ""
                if (brand.isNotBlank() && brand.length <= 8) "$brand SD" else "SD Card"
            }
            hasUsbCategory || clean.contains("USB", ignoreCase = true) -> {
                val brand = clean.split(" ").firstOrNull()?.trim() ?: "USB"
                if (brand.isNotBlank() && brand.length <= 8) "$brand USB" else "USB"
            }
            else -> clean.split(" ").firstOrNull()?.take(10) ?: clean.take(10)
        }
    }

    var selectedSubPage by remember { mutableIntStateOf(0) }

    // Slices for Media Mode (Internal Phone vs External MicroSD/USB)
    val mediaSlices = remember(chartBreakdown, resolvedExtFullTitle, extColor) {
        listOfNotNull(
            if (chartBreakdown.phoneInternalBytes > 0) {
                ChartSlice("Phone", context.getString(R.string.game_detail_legend_phone), chartBreakdown.phoneInternalBytes, Color(0xFFDF4006))
            } else null,
            if (chartBreakdown.microSdBytes > 0) {
                ChartSlice("External", resolvedExtFullTitle, chartBreakdown.microSdBytes, extColor)
            } else null
        )
    }

    // Slices for Component Breakdown Mode (Apk, Lib, Private, Cache, Data, Obb, Media, Custom)
    val componentSlices = remember(categories) {
        categories.mapNotNull { item ->
            val color = when (item.id) {
                "apk" -> Color(0xFFE91E63)
                "lib" -> Color(0xFFFB8C00)
                "private" -> Color(0xFF00ACC1)
                "cache" -> Color(0xFFE57373)
                "data" -> Color(0xFF3149FF)
                "obb" -> Color(0xFF5C6BC0)
                "media" -> Color(0xFF8E24AA)
                else -> Color(0xFF00BFA5)
            }
            if (item.bytes > 0L) {
                ChartSlice(item.id, item.title, item.bytes, color)
            } else null
        }
    }

    val activeChartSlices = if (selectedSubPage == 0) mediaSlices else componentSlices

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
        // ── MOUNT & SYSTEM HEALTH TELEMETRY BANNER ──
        val health = healthTelemetry
        val isAnomaly = health?.isHealthy == false
        val isMountedHealth = game.mountStatus == MountStatus.MOUNTED || safeBreakdown.isExt1Mounted

        if (isMountedHealth || isAnomaly) {
            val bannerContainerColor = when {
                isAnomaly -> adaptiveCrimsonContainer()
                else -> adaptiveEmeraldContainer()
            }
            val bannerBorderColor = when {
                isAnomaly -> adaptiveCrimson().copy(alpha = 0.5f)
                else -> adaptiveEmerald().copy(alpha = 0.45f)
            }
            val bannerIconTint = when {
                isAnomaly -> adaptiveCrimson()
                else -> adaptiveEmerald()
            }
            val bannerIcon = when {
                isAnomaly -> Icons.Default.Warning
                else -> Icons.Default.CheckCircle
            }

            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = bannerContainerColor),
                border = BorderStroke(1.dp, bannerBorderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .background(bannerIconTint.copy(alpha = 0.15f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = bannerIcon,
                            contentDescription = null,
                            tint = bannerIconTint,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.app_detail_health_title),
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = bannerIconTint.copy(alpha = 0.18f),
                                border = BorderStroke(0.5.dp, bannerIconTint.copy(alpha = 0.5f))
                            ) {
                                Text(
                                    text = if (isAnomaly) stringResource(R.string.status_anomaly).uppercase() else stringResource(R.string.disk_health_healthy).uppercase(),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 8.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.4.sp
                                    ),
                                    color = bannerIconTint,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }

                        Text(
                            text = when {
                                isAnomaly -> health?.statusSummary ?: stringResource(R.string.status_error)
                                else -> health?.statusSummary ?: stringResource(R.string.app_detail_health_healthy)
                            },
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 11.sp,
                                lineHeight = 14.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (health?.recentExitReport != null && health.recentExitReport.isAbnormal) {
                            val exit = health.recentExitReport
                            Text(
                                text = "${exit.reasonName} (${exit.subreasonName}) • ${exit.timestamp}",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.5.sp,
                                    fontFamily = FontFamily.Monospace
                                ),
                                color = adaptiveCrimson(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // ── CONCENTRIC DONUT CHART & 2-SUBPAGE LEGEND CARD ──
        Card(
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (breakdown == null) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                ConcentricStorageChart(
                    breakdown = chartBreakdown,
                    slices = activeChartSlices,
                    isUsb = hasUsbCategory,
                    externalTitle = resolvedExtShortTitle,
                    centerPrimaryText = if (selectedSubPage == 1 && chartBreakdown.totalBytes > 0) FormatUtils.formatLegendBytes(chartBreakdown.totalBytes) else null,
                    centerSubText = if (selectedSubPage == 1 && chartBreakdown.totalBytes > 0) {
                        stringResource(R.string.game_detail_legend_total)
                    } else if (chartBreakdown.externalPercent >= 100) {
                        resolvedExtShortTitle
                    } else null,
                    modifier = Modifier
                        .size(126.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            selectedSubPage = if (selectedSubPage == 0) 1 else 0
                        }
                )

                // Right Column: Segmented Switcher & Sub-Page Content
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .height(126.dp)
                        .pointerInput(Unit) {
                            detectHorizontalDragGestures { _, dragAmount ->
                                if (dragAmount < -25f && selectedSubPage == 0) {
                                    selectedSubPage = 1
                                } else if (dragAmount > 25f && selectedSubPage == 1) {
                                    selectedSubPage = 0
                                }
                            }
                        },
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    // 1. Elegant Segmented Capsule Switcher: [ Media | Details ]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(28.dp)
                            .background(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(8.dp)
                            )
                            .border(
                                width = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                                shape = RoundedCornerShape(8.dp)
                            )
                            .padding(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Tab 0: Media
                        val isMediaSelected = selectedSubPage == 0
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(
                                    color = if (isMediaSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    shape = RoundedCornerShape(6.dp)
                                )
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    selectedSubPage = 0
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.game_detail_subpage_media_title),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.5.sp,
                                    fontWeight = if (isMediaSelected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (isMediaSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }

                        // Tab 1: Details
                        val isDetailsSelected = selectedSubPage == 1
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(
                                    color = if (isDetailsSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    shape = RoundedCornerShape(6.dp)
                                )
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    selectedSubPage = 1
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.game_detail_subpage_components_title),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.5.sp,
                                    fontWeight = if (isDetailsSelected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (isDetailsSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }

                    // 2. Animated Content Area (bounded height: 92.dp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(92.dp)
                    ) {
                        AnimatedContent(
                            targetState = selectedSubPage,
                            transitionSpec = {
                                fadeIn(animationSpec = tween(200)) togetherWith fadeOut(animationSpec = tween(150))
                            },
                            label = "ChartLegendSubPageTransition"
                        ) { targetPage ->
                            when (targetPage) {
                                0 -> {
                                    // ── STORAGE MEDIA: Phone, MicroSD, Total ──
                                    Column(
                                        modifier = Modifier.fillMaxSize(),
                                        verticalArrangement = Arrangement.SpaceEvenly
                                    ) {
                                        // 1. Phone Memory
                                        val internalPct = if (chartBreakdown.totalBytes > 0) {
                                            ((chartBreakdown.phoneInternalBytes.toDouble() / chartBreakdown.totalBytes.toDouble()) * 100).roundToInt()
                                        } else 0
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                                modifier = Modifier.weight(1f, fill = false)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Smartphone,
                                                    contentDescription = null,
                                                    tint = Color(0xFFDF4006),
                                                    modifier = Modifier.size(13.dp)
                                                )
                                                Text(
                                                    text = stringResource(R.string.game_detail_legend_phone),
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Medium
                                                    ),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Text(
                                                text = if (chartBreakdown.totalBytes > 0) "${FormatUtils.formatLegendBytes(chartBreakdown.phoneInternalBytes)} ($internalPct%)" else FormatUtils.formatLegendBytes(0L),
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                color = Color(0xFFDF4006),
                                                maxLines = 1
                                            )
                                        }

                                        // 2. MicroSD Card / USB
                                        val extPct = if (chartBreakdown.totalBytes > 0) {
                                            ((chartBreakdown.microSdBytes.toDouble() / chartBreakdown.totalBytes.toDouble()) * 100).roundToInt()
                                        } else 0
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                                modifier = Modifier.weight(1f, fill = false)
                                            ) {
                                                Icon(
                                                    imageVector = extIcon,
                                                    contentDescription = null,
                                                    tint = extColor,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                                Text(
                                                    text = resolvedExtFullTitle,
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Medium
                                                    ),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Text(
                                                text = if (chartBreakdown.totalBytes > 0) "${FormatUtils.formatLegendBytes(chartBreakdown.microSdBytes)} ($extPct%)" else FormatUtils.formatLegendBytes(0L),
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                color = extColor,
                                                maxLines = 1
                                            )
                                        }

                                        HorizontalDivider(
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                                            thickness = 0.5.dp
                                        )

                                        // 3. Grand Total
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = stringResource(R.string.game_detail_legend_total),
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = FormatUtils.formatLegendBytes(chartBreakdown.totalBytes),
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                                1 -> {
                                    // ── DETAILS / COMPONENTS BREAKDOWN ──
                                    val activeCategories = remember(categories) {
                                        categories.filter { it.bytes > 0L }
                                    }
                                    val totalCompBytes = remember(categories, chartBreakdown) {
                                        val sum = categories.sumOf { it.bytes }
                                        if (sum > 0L) sum else chartBreakdown.totalBytes
                                    }

                                    if (activeCategories.isEmpty()) {
                                        Box(
                                            modifier = Modifier.fillMaxSize(),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = stringResource(R.string.game_detail_no_components),
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    fontSize = 10.5.sp
                                                ),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    } else {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .verticalScroll(rememberScrollState()),
                                            verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)
                                        ) {
                                            activeCategories.forEach { item ->
                                                val fraction = if (totalCompBytes > 0) {
                                                    item.bytes.toDouble() / totalCompBytes.toDouble()
                                                } else 0.0
                                                val pct = (fraction * 100).roundToInt()
                                                val pctStr = if (pct > 0) "$pct%" else "<1%"

                                                val color = when (item.id) {
                                                    "apk" -> Color(0xFFE91E63)
                                                    "lib" -> Color(0xFFFB8C00)
                                                    "private" -> Color(0xFF00ACC1)
                                                    "cache" -> Color(0xFFE57373)
                                                    "data" -> Color(0xFF3149FF)
                                                    "obb" -> Color(0xFF5C6BC0)
                                                    "media" -> Color(0xFF8E24AA)
                                                    else -> Color(0xFF00BFA5)
                                                }

                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                                        modifier = Modifier.weight(1f, fill = false)
                                                    ) {
                                                        Box(
                                                            modifier = Modifier
                                                                .size(6.dp)
                                                                .background(color, CircleShape)
                                                        )
                                                        Text(
                                                            text = item.title,
                                                            style = MaterialTheme.typography.labelSmall.copy(
                                                                fontSize = 10.sp,
                                                                fontWeight = FontWeight.Medium
                                                            ),
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                    Text(
                                                        text = "${FormatUtils.formatLegendBytes(item.bytes)} ($pctStr)",
                                                        style = MaterialTheme.typography.labelSmall.copy(
                                                            fontSize = 9.5.sp,
                                                            fontWeight = FontWeight.Bold
                                                        ),
                                                        color = color,
                                                        maxLines = 1,
                                                        modifier = Modifier.padding(start = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // ── SECTION HEADER: KATEGORI DATA GAME ──
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.game_detail_section_categories).uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.5.sp
                ),
                color = MaterialTheme.colorScheme.primary
            )

            if (isSelectionMode) {
                Text(
                    text = stringResource(R.string.manage_select_categories_selected, selectedCategoryIds.size),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        if (isSelectionMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // ⚡ Fast & Safe (Data + OBB + Cache)
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .weight(1f)
                        .clickable {
                            val availableOptimal = categories.map { it.id }.filter { it == "data" || it == "obb" || it == "cache" }.toSet()
                            selectedCategoryIds = if (availableOptimal.isNotEmpty()) availableOptimal else setOf("data", "obb")
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = stringResource(R.string.category_preset_optimal),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1
                        )
                    }
                }

                // 📦 Select All
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .weight(1f)
                        .clickable {
                            selectedCategoryIds = categories.map { it.id }.toSet()
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = stringResource(R.string.category_preset_all),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // ── UNIFIED CATEGORY CARDS LIST ──
        categories.forEach { item ->
            CategoryCardItem(
                item = item,
                isSelectionMode = isSelectionMode,
                isChecked = selectedCategoryIds.contains(item.id),
                onToggleCheck = {
                    selectedCategoryIds = if (selectedCategoryIds.contains(item.id)) {
                        selectedCategoryIds - item.id
                    } else {
                        selectedCategoryIds + item.id
                    }
                },
                onInspect = {
                    inspectingCategory = item
                }
            )
        }

        // [+ Tambah Direktori Kustom] Button
        OutlinedButton(
            onClick = { showAddCustomDialog = true },
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.btn_add_custom_directory),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = MaterialTheme.colorScheme.primary
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        // ── STICKY BOTTOM ACTIONS ──
        if (!isSelectionMode) {
            // Normal Mode: Primary Manage Button + 2 Outlined Action Buttons
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        isSelectionMode = true
                        selectedCategoryIds = setOf("data", "obb")
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                ) {
                    Text(
                        text = stringResource(R.string.manage_btn_manage_storage),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Left: Kembalikan ke Memori Internal (Dynamic real size)
                    val restoreBytes = remember(safeBreakdown, mountPoints) {
                        val bytes = mountPoints.filter { it.enabled }.sumOf { pt ->
                            val cat = pt.resolveCategory()
                            when (cat) {
                                MountPointCategory.OBB_STORAGE -> safeBreakdown.ext2ObbBytes
                                MountPointCategory.EXTERNAL_DATA -> safeBreakdown.ext2DataBytes
                                MountPointCategory.MEDIA_DOWNLOADS -> safeBreakdown.ext2MediaBytes
                                MountPointCategory.APP_PACKAGE -> if (pt.targetPath.contains("/lib") || pt.id.startsWith("lib")) safeBreakdown.ext2LibBytes else safeBreakdown.ext2ApkBytes
                                MountPointCategory.PRIVATE_INTERNAL -> safeBreakdown.ext2PrivateBytes
                                MountPointCategory.CACHE_SHADERS -> safeBreakdown.ext2CacheBytes
                                else -> pt.sizeBytes
                            }
                        }
                        maxOf(bytes, safeBreakdown.ext2Bytes)
                    }
                    val canRestore = isMounted && (restoreBytes > 0L)
                    OutlinedButton(
                        onClick = {
                            val internalExistingBytes = if (isMounted) 0L else (safeBreakdown.ext1DataBytes + safeBreakdown.ext1ObbBytes)
                            migrationConfirmData = MigrationConfirmData(
                                direction = MoveDirection.TO_INTERNAL,
                                totalBytes = restoreBytes,
                                sourceName = "MicroSD",
                                destName = context.getString(R.string.manage_internal_memory_label),
                                destFreeBytes = internalFreeBytes,
                                destExistingBytes = internalExistingBytes,
                                targetDisk = null,
                                targetPartition = null,
                                pointsToMigrate = mountPoints.filter { it.enabled }.ifEmpty { mountPoints }
                            )
                        },
                        enabled = canRestore,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            1.dp,
                            if (canRestore) Color(0xFFE53935).copy(alpha = 0.7f)
                            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ArrowUpward,
                            contentDescription = null,
                            tint = if (canRestore) Color(0xFFE53935) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (canRestore && restoreBytes > 0L) {
                                stringResource(R.string.manage_btn_restore_internal_with_size, FormatUtils.formatBytes(restoreBytes))
                            } else {
                                stringResource(R.string.manage_btn_restore_internal)
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = if (canRestore) Color(0xFFE53935) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Right: Alternating Mount / Unmount / Migrate button
                    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
                    val hasAnyActiveExternalPoint = mountPoints.any { it.enabled } || safeBreakdown.ext2Bytes > 65536L
                    val isNeedMigration = game.mountStatus == MountStatus.NEED_MIGRATION && hasAnyActiveExternalPoint

                    if (!isMounted && !isNeedMigration) {
                        Button(
                            onClick = onMount,
                            enabled = hasAnyActiveExternalPoint && packageInfo != null,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isDark) Color(0xFF6366F1) else Color(0xFF4F46E5),
                                contentColor = Color.White,
                                disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = if (hasAnyActiveExternalPoint) Color.White else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.manage_btn_mount_game),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = if (hasAnyActiveExternalPoint) Color.White else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        val actionBorderColor = if (isNeedMigration) {
                            (if (isDark) BadgeMigrationTextDark else BadgeMigrationTextLight).copy(alpha = 0.6f)
                        } else {
                            if (isDark) WarmCrimsonBorderDark else WarmCrimsonBorderLight
                        }
                        val actionBgColor = if (isNeedMigration) {
                            if (isDark) BadgeMigrationBgDark else BadgeMigrationBgLight
                        } else {
                            if (isDark) WarmCrimsonBgDark else WarmCrimsonBgLight
                        }
                        val actionContentColor = if (isNeedMigration) {
                            if (isDark) BadgeMigrationTextDark else BadgeMigrationTextLight
                        } else {
                            if (isDark) WarmCrimsonDark else WarmCrimsonLight
                        }

                        OutlinedButton(
                            onClick = {
                                if (isNeedMigration) {
                                    showNeedMigrationDialog = true
                                } else {
                                    showUnmountConfirmDialog = true
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, actionBorderColor),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = actionBgColor,
                                contentColor = actionContentColor
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = if (isNeedMigration) Icons.Default.Warning else Icons.Default.LinkOff,
                                contentDescription = null,
                                tint = actionContentColor,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isNeedMigration) stringResource(R.string.btn_migrate_to_sd) else stringResource(R.string.manage_btn_unmount_game),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = actionContentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        if (isSelectionMode) {
            Spacer(modifier = Modifier.height(180.dp).navigationBarsPadding())
        } else {
            Spacer(modifier = Modifier.height(24.dp).navigationBarsPadding())
        }
    }

    // Sticky Selection Mode Action Bar (Pinned to Bottom with Shadow & Navigation Padding)
    AnimatedVisibility(
        visible = isSelectionMode,
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
        modifier = Modifier.align(Alignment.BottomCenter)
    ) {
        val anySelectedMounted = remember(selectedCategoryIds, categories, mountPoints, isMounted) {
            selectedCategoryIds.any { id ->
                val catItem = categories.firstOrNull { it.id == id }
                val pt = mountPoints.firstOrNull { it.id == id || it.resolveCategory() == catItem?.mountCategory }
                pt?.enabled == true || catItem?.isCategoryMounted == true || (isMounted && catItem?.isMicroSd == true)
            }
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp,
            shadowElevation = 10.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Header Row: Selected Count + Cancel Action
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.manage_select_categories_selected, selectedCategoryIds.size),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    )
                    TextButton(
                        onClick = { isSelectionMode = false },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.common_cancel),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }
                }

                // Primary Actions: Direct Mount vs Transfer Data
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            targetModalMode = TargetModalMode.DIRECT_MOUNT
                            showTargetModal = true
                        },
                        enabled = selectedCategoryIds.isNotEmpty(),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Link,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.manage_btn_direct_mount_format, selectedCategoryIds.size),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Button(
                        onClick = {
                            targetModalMode = TargetModalMode.TRANSFER
                            showTargetModal = true
                        },
                        enabled = selectedCategoryIds.isNotEmpty(),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.DriveFileMove,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.manage_btn_transfer_data_format, selectedCategoryIds.size),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Optional Batch Unmount for selected categories if any is mounted
                if (anySelectedMounted) {
                    val unmountBorderColor = if (isDark) WarmCrimsonBorderDark else WarmCrimsonBorderLight
                    val unmountTextColor = if (isDark) WarmCrimsonDark else WarmCrimsonLight
                    OutlinedButton(
                        onClick = { showBatchUnmountConfirmDialog = true },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = unmountTextColor),
                        border = BorderStroke(1.dp, unmountBorderColor),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.LinkOff,
                            contentDescription = null,
                            tint = unmountTextColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.manage_btn_unmount_selected_format, selectedCategoryIds.size),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = unmountTextColor
                        )
                    }
                }
            }
        }
    }
}

    // ── SMART STORAGE & PARTITION MODAL BOTTOM SHEET ──
    if (showTargetModal) {
        SmartStoragePartitionBottomSheet(
            availableDisks = availableDisks,
            internalFreeBytes = internalFreeBytes,
            selectedCategoryIds = selectedCategoryIds,
            categories = categories,
            currentSdBase = mountPoints
                .sortedWith(
                    compareByDescending<MountPointConfig> { it.enabled }
                        .thenByDescending { !it.id.startsWith("legacy_") || it.diskUuid != null }
                        .thenByDescending { it.category == MountPointCategory.CUSTOM }
                        .thenByDescending { it.sizeBytes }
                )
                .firstOrNull { it.sourcePath.isNotBlank() }?.let { pt ->
                availableDisks.flatMap { it.partitions }.firstOrNull { part ->
                    part.mountPoint != null && pt.sourcePath.startsWith(part.mountPoint)
                }?.mountPoint
            } ?: sdBase,
            modalMode = targetModalMode,
            onDismiss = { showTargetModal = false },
            onConfirmMove = { dir, targetDisk, targetPartition, migrationMethods ->
                showTargetModal = false
                val effectiveSdBase = targetPartition?.mountPoint ?: targetDisk?.mountPath ?: sdBase
                val targetPoints = buildTargetMountPoints(selectedCategoryIds, mountPoints, game, effectiveSdBase, packageInfo, availableDisks, targetPartition, dir, migrationMethods)
                val isToInternal = dir == MoveDirection.TO_INTERNAL
                val totalBytes = targetPoints.sumOf { pt ->
                    val cat = pt.resolveCategory()
                    when (cat) {
                        MountPointCategory.EXTERNAL_DATA -> if (isToInternal) safeBreakdown.ext2DataBytes else safeBreakdown.ext1DataBytes
                        MountPointCategory.OBB_STORAGE -> if (isToInternal) safeBreakdown.ext2ObbBytes else safeBreakdown.ext1ObbBytes
                        MountPointCategory.MEDIA_DOWNLOADS -> if (isToInternal) safeBreakdown.ext2MediaBytes else safeBreakdown.ext1MediaBytes
                        MountPointCategory.APP_PACKAGE -> if (pt.targetPath.contains("/lib")) safeBreakdown.libBytes else safeBreakdown.apkBytes
                        MountPointCategory.PRIVATE_INTERNAL -> safeBreakdown.dataBytes
                        MountPointCategory.CACHE_SHADERS -> safeBreakdown.cacheBytes
                        else -> pt.sizeBytes
                    }
                }.let { if (it > 0L) it else if (isToInternal) safeBreakdown.ext2Bytes else safeBreakdown.ext1Bytes }

                val freeSpace = if (isToInternal) internalFreeBytes else (targetPartition?.freeBytes ?: targetDisk?.totalFreeBytes ?: 0L)
                val targetExistingBytes = targetPoints.sumOf { pt ->
                    val cat = pt.resolveCategory()
                    when (cat) {
                        MountPointCategory.EXTERNAL_DATA -> if (isToInternal) {
                            if (isMounted) 0L else safeBreakdown.ext1DataBytes
                        } else safeBreakdown.ext2DataBytes
                        MountPointCategory.OBB_STORAGE -> if (isToInternal) {
                            if (isMounted) 0L else safeBreakdown.ext1ObbBytes
                        } else safeBreakdown.ext2ObbBytes
                        MountPointCategory.MEDIA_DOWNLOADS -> if (isToInternal) {
                            if (isMounted) 0L else safeBreakdown.ext1MediaBytes
                        } else safeBreakdown.ext2MediaBytes
                        MountPointCategory.APP_PACKAGE -> if (isToInternal) {
                            if (isMounted) 0L else if (pt.targetPath.contains("/lib")) safeBreakdown.libBytes else safeBreakdown.apkBytes
                        } else if (pt.targetPath.contains("/lib")) safeBreakdown.ext2LibBytes else safeBreakdown.ext2ApkBytes
                        MountPointCategory.PRIVATE_INTERNAL -> if (isToInternal) {
                            if (isMounted) 0L else safeBreakdown.dataBytes
                        } else safeBreakdown.ext2PrivateBytes
                        MountPointCategory.CACHE_SHADERS -> if (isToInternal) {
                            if (isMounted) 0L else safeBreakdown.cacheBytes
                        } else safeBreakdown.ext2CacheBytes
                        else -> 0L
                    }
                }

                val extLocationName = targetPartition?.shortName ?: targetDisk?.displayName ?: "MicroSD"
                val sourceName = if (isToInternal) extLocationName else context.getString(R.string.manage_internal_memory_label)
                val destName = if (isToInternal) context.getString(R.string.manage_internal_memory_label) else extLocationName

                migrationConfirmData = MigrationConfirmData(
                    direction = dir,
                    totalBytes = totalBytes,
                    sourceName = sourceName,
                    destName = destName,
                    destFreeBytes = freeSpace,
                    destExistingBytes = targetExistingBytes,
                    targetDisk = targetDisk,
                    targetPartition = targetPartition,
                    pointsToMigrate = targetPoints
                )
            },
            onConfirmDirectMount = { targetDisk, targetPartition, migrationMethods ->
                showTargetModal = false
                isSelectionMode = false
                val effectiveSdBase = targetPartition?.mountPoint ?: targetDisk?.mountPath ?: sdBase
                val targetPoints = buildTargetMountPoints(selectedCategoryIds, mountPoints, game, effectiveSdBase, packageInfo, availableDisks, targetPartition, MoveDirection.TO_SD, migrationMethods)

                val internalBytes = targetPoints.sumOf { pt ->
                    when (pt.resolveCategory()) {
                        MountPointCategory.EXTERNAL_DATA -> safeBreakdown.ext1DataBytes
                        MountPointCategory.OBB_STORAGE -> safeBreakdown.ext1ObbBytes
                        MountPointCategory.MEDIA_DOWNLOADS -> safeBreakdown.ext1MediaBytes
                        else -> 0L
                    }
                }
                val externalBytes = targetPoints.sumOf { pt ->
                    when (pt.resolveCategory()) {
                        MountPointCategory.EXTERNAL_DATA -> safeBreakdown.ext2DataBytes
                        MountPointCategory.OBB_STORAGE -> safeBreakdown.ext2ObbBytes
                        MountPointCategory.MEDIA_DOWNLOADS -> safeBreakdown.ext2MediaBytes
                        else -> pt.sizeBytes
                    }
                }

                if (internalBytes > 512 * 1024L && externalBytes <= 128 * 1024L) {
                    occlusionWarningData = OcclusionWarningData(
                        internalBytes = internalBytes,
                        targetBase = effectiveSdBase,
                        points = targetPoints
                    )
                } else {
                    onDirectMountMountPoints(targetPoints, effectiveSdBase)
                }
            }
        )
    }

    // ── MIGRATION CONFIRMATION DIALOG ──
    if (migrationConfirmData != null) {
        val confData = migrationConfirmData!!
        MigrationConfirmDialog(
            data = confData,
            onDismiss = { migrationConfirmData = null },
            onConfirm = { strategy ->
                migrationConfirmData = null
                isSelectionMode = false
                onMove(confData.direction, confData.pointsToMigrate, confData.targetDisk, confData.targetPartition, strategy)
            }
        )
    }

    // ── CATEGORY INSPECTOR MODAL BOTTOM SHEET ──
    if (inspectingCategory != null) {
        val currentInspectItem = inspectingCategory!!
        CategoryInspectorBottomSheet(
            item = currentInspectItem,
            onDismiss = { inspectingCategory = null },
            onRequestDirectMount = {
                val catId = currentInspectItem.id
                inspectingCategory = null
                selectedCategoryIds = setOf(catId)
                targetModalMode = TargetModalMode.DIRECT_MOUNT
                showTargetModal = true
            },
            onRequestTransfer = {
                val catId = currentInspectItem.id
                inspectingCategory = null
                selectedCategoryIds = setOf(catId)
                targetModalMode = TargetModalMode.TRANSFER
                showTargetModal = true
            },
            onRequestUnmount = {
                val catId = currentInspectItem.id
                inspectingCategory = null
                val targetPoints = buildTargetMountPoints(setOf(catId), mountPoints, game, sdBase, packageInfo)
                onUnmountMountPoints(targetPoints)
            },
            onRequestDelete = {
                categoryToDelete = inspectingCategory
            },
            onTogglePreserveMedia = { checked ->
                val targetPath = currentInspectItem.sdPath.ifBlank { currentInspectItem.internalPath }
                val internalPath = currentInspectItem.internalPath
                val catId = currentInspectItem.id
                val catType = currentInspectItem.mountCategory
                coroutineScope.launch(Dispatchers.IO) {
                    if (targetPath.isNotBlank()) {
                        if (checked) {
                            RootShell.exec("rm -f '$targetPath/.nomedia' '$internalPath/.nomedia' 2>/dev/null")
                        } else {
                            RootShell.exec("touch '$targetPath/.nomedia' 2>/dev/null")
                        }
                        MountManager.triggerMediaScan(targetPath)
                        if (internalPath.isNotBlank()) {
                            MountManager.triggerMediaScan(internalPath)
                        }
                    }
                }
                val updatedPoints = mountPoints.map { mp ->
                    if (mp.id == catId || (mp.resolveCategory() == catType && catId == "media")) {
                        mp.copy(preserveMedia = checked)
                    } else mp
                }
                onMountPointsChanged(updatedPoints)
                inspectingCategory = currentInspectItem.copy(preserveMedia = checked)
            }
        )
    }

    // ── CATEGORY DELETE CONFIRMATION DIALOG ──
    if (categoryToDelete != null) {
        val catItem = categoryToDelete!!
        CategoryDeleteConfirmDialog(
            item = catItem,
            isDeleting = isDeletingCategory,
            onConfirm = { location ->
                isDeletingCategory = true
                onDeleteCategoryData(catItem.id, location) { success, errMsg ->
                    isDeletingCategory = false
                    if (success) {
                        Toast.makeText(context, context.getString(R.string.category_inspector_delete_success), Toast.LENGTH_SHORT).show()
                        categoryToDelete = null
                        inspectingCategory = null
                    } else {
                        val msg = context.getString(R.string.category_inspector_delete_failed, errMsg ?: context.getString(R.string.common_unknown_error))
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    }
                }
            },
            onDismiss = {
                if (!isDeletingCategory) {
                    categoryToDelete = null
                }
            }
        )
    }

    // ── OCCLUSION WARNING DIALOG ──
    if (occlusionWarningData != null) {
        val warnData = occlusionWarningData!!
        AlertDialog(
            onDismissRequest = { occlusionWarningData = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(20.dp),
            icon = {
                Icon(
                    Icons.Default.WarningAmber,
                    contentDescription = null,
                    tint = SunsetAmber,
                    modifier = Modifier.size(32.dp)
                )
            },
            title = {
                Text(
                    stringResource(R.string.occlusion_warning_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    stringResource(
                        R.string.occlusion_warning_desc,
                        FormatUtils.formatExactBytes(warnData.internalBytes)
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    lineHeight = 20.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val pts = warnData.points
                        val base = warnData.targetBase
                        occlusionWarningData = null
                        onDirectMountMountPoints(pts, base)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SunsetAmber)
                ) {
                    Text(
                        stringResource(R.string.occlusion_btn_proceed_mount),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        occlusionWarningData = null
                        targetModalMode = TargetModalMode.TRANSFER
                        showTargetModal = true
                    }
                ) {
                    Text(
                        stringResource(R.string.occlusion_btn_transfer_first),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
            }
        )
    }

    // ── BATCH UNMOUNT CONFIRMATION DIALOG ──
    if (showBatchUnmountConfirmDialog) {
        val pointsToUnmount = remember(selectedCategoryIds, mountPoints, game, sdBase) {
            buildTargetMountPoints(selectedCategoryIds, mountPoints, game, sdBase, packageInfo)
        }
        val unmountTextColor = if (isDark) WarmCrimsonDark else WarmCrimsonLight
        AlertDialog(
            onDismissRequest = { showBatchUnmountConfirmDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(20.dp),
            icon = {
                Icon(
                    Icons.Default.LinkOff,
                    contentDescription = null,
                    tint = unmountTextColor,
                    modifier = Modifier.size(32.dp)
                )
            },
            title = {
                Text(
                    stringResource(R.string.unmount_selected_confirm_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    stringResource(R.string.unmount_selected_confirm_desc, selectedCategoryIds.size),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showBatchUnmountConfirmDialog = false
                        isSelectionMode = false
                        onUnmountMountPoints(pointsToUnmount)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = unmountTextColor)
                ) {
                    Text(
                        stringResource(R.string.common_ok),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showBatchUnmountConfirmDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    // ── UNMOUNT CONFIRMATION DIALOG ──
    if (showUnmountConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showUnmountConfirmDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(20.dp),
            icon = {
                Icon(
                    Icons.Default.LinkOff,
                    contentDescription = null,
                    tint = SunsetAmber
                )
            },
            title = {
                Text(
                    stringResource(R.string.unmount_confirm_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    stringResource(R.string.unmount_confirm_message),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showUnmountConfirmDialog = false
                        onUnmount()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SunsetAmber)
                ) {
                    Text(stringResource(R.string.common_ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { showUnmountConfirmDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    // ── NEED MIGRATION FAST ACTION DIALOG ──
    if (showNeedMigrationDialog) {
        NeedMigrationDialog(
            game = game,
            availableDisks = availableDisks,
            defaultSdBase = sdBase,
            onConfirmMigration = { points, targetBase ->
                showNeedMigrationDialog = false
                val activePoints = points.map { it.copy(enabled = true) }
                onMove(MoveDirection.TO_SD, activePoints, null, null, ConflictStrategy.OVERWRITE)
            },
            onDirectMount = { points, targetBase ->
                showNeedMigrationDialog = false
                val activePoints = points.map { it.copy(enabled = true) }
                onDirectMountMountPoints(activePoints, targetBase)
            },
            onOpenDetail = null,
            onDismiss = { showNeedMigrationDialog = false }
        )
    }

    // ── ADD CUSTOM DIRECTORY DIALOG ──
    if (showAddCustomDialog) {
        AddCustomDirectoryDialog(
            sdBase = sdBase,
            packageName = game.packageName,
            onDismiss = { showAddCustomDialog = false },
            onAdd = { label, targetInternalPath, sourceSdPath, preserveMedia ->
                showAddCustomDialog = false
                coroutineScope.launch(Dispatchers.IO) {
                    val resolvedDev = RootShell.execForOutput("df \"$sourceSdPath\" 2>/dev/null").lines()
                        .getOrNull(1)?.trim()?.split(Regex("\\s+"))?.firstOrNull() ?: ""
                    val resolvedUuid = if (resolvedDev.isNotBlank()) MountManager.getBlockDeviceUuid(resolvedDev) else null

                    val cat = when {
                        targetInternalPath.endsWith("/Android/data/${game.packageName}") -> MountPointCategory.EXTERNAL_DATA
                        targetInternalPath.endsWith("/Android/obb/${game.packageName}") -> MountPointCategory.OBB_STORAGE
                        else -> MountPointCategory.CUSTOM
                    }

                    val newPoint = MountPointConfig(
                        id = "custom_${System.currentTimeMillis()}",
                        category = cat,
                        sourcePath = sourceSdPath,
                        targetPath = targetInternalPath,
                        label = label,
                        enabled = true,
                        diskUuid = resolvedUuid,
                        preserveMedia = preserveMedia
                    )

                    // Disable existing mount point with matching target path to prevent collisions
                    val normalizedTarget = targetInternalPath.trimEnd('/')
                    val updatedPoints = mountPoints.map { pt ->
                        if (pt.targetPath.trimEnd('/') == normalizedTarget) {
                            pt.copy(enabled = false)
                        } else pt
                    } + newPoint

                    withContext(Dispatchers.Main) {
                        onMountPointsChanged(updatedPoints)
                    }

                    if (preserveMedia) {
                        RootShell.exec("rm -f '$sourceSdPath/.nomedia' 2>/dev/null")
                        MountManager.triggerMediaScan(sourceSdPath)
                    }
                }
            }
        )
    }
}

@Composable
private fun AddCustomDirectoryDialog(
    sdBase: String,
    packageName: String,
    onDismiss: () -> Unit,
    onAdd: (label: String, targetInternalPath: String, sourceSdPath: String, preserveMedia: Boolean) -> Unit
) {
    var labelText by remember { mutableStateOf("") }
    var internalPathText by remember { mutableStateOf("") }
    var customSdPathText by remember { mutableStateOf("") }
    var isManualSdPath by remember { mutableStateOf(false) }
    var preserveMedia by remember { mutableStateOf(true) }
    var showRootPickerForInternal by remember { mutableStateOf(false) }
    var showRootPickerForSd by remember { mutableStateOf(false) }

    val suggestions = listOf(
        Triple("Telegram", "/data/media/0/Android/media/org.telegram.messenger", "$sdBase/MountX/Custom/Telegram"),
        Triple("WhatsApp", "/data/media/0/Android/media/com.whatsapp", "$sdBase/MountX/Custom/WhatsApp"),
        Triple("Download", "/data/media/0/Download", "$sdBase/MountX/Custom/Download"),
        Triple("DCIM", "/data/media/0/DCIM", "$sdBase/MountX/Custom/DCIM"),
        Triple("Pictures", "/data/media/0/Pictures", "$sdBase/MountX/Custom/Pictures")
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(20.dp),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.dialog_add_custom_directory_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = stringResource(R.string.dialog_add_custom_directory_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 18.sp
                )

                // Quick Suggestions section
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.dialog_add_custom_suggestions),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        suggestions.forEach { (name, internal, sd) ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier.clickable {
                                    labelText = name
                                    internalPathText = internal
                                    customSdPathText = sd
                                    isManualSdPath = true
                                }
                            ) {
                                Text(
                                    text = name,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium
                                    ),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                val customFieldColors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                    focusedLabelColor = MaterialTheme.colorScheme.primary,
                    unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                    cursorColor = MaterialTheme.colorScheme.primary
                )

                OutlinedTextField(
                    value = labelText,
                    onValueChange = { labelText = it },
                    label = { Text(stringResource(R.string.dialog_add_custom_name_label)) },
                    placeholder = { Text(stringResource(R.string.dialog_add_custom_name_hint)) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = customFieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = internalPathText,
                    onValueChange = { newPath ->
                        internalPathText = newPath
                        if (!isManualSdPath) {
                            val folderName = newPath.trimEnd('/').substringAfterLast('/').ifBlank { "custom" }
                            customSdPathText = "$sdBase/MountX/Custom/$folderName"
                        }
                    },
                    label = { Text(stringResource(R.string.dialog_add_custom_path_label)) },
                    placeholder = { Text(stringResource(R.string.dialog_add_custom_directory_hint)) },
                    trailingIcon = {
                        IconButton(onClick = { showRootPickerForInternal = true }) {
                            Icon(
                                imageVector = Icons.Default.Folder,
                                contentDescription = stringResource(R.string.file_picker_select_folder),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = customFieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = customSdPathText,
                    onValueChange = {
                        customSdPathText = it
                        isManualSdPath = true
                    },
                    label = { Text(stringResource(R.string.dialog_add_custom_sd_label)) },
                    placeholder = { Text("$sdBase/MountX/Custom/...") },
                    trailingIcon = {
                        IconButton(onClick = { showRootPickerForSd = true }) {
                            Icon(
                                imageVector = Icons.Default.Folder,
                                contentDescription = stringResource(R.string.file_picker_select_folder),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = customFieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = stringResource(R.string.category_preserve_media_title),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.category_preserve_media_desc),
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 9.5.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = preserveMedia,
                            onCheckedChange = { preserveMedia = it }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val rawInternal = internalPathText.trim()
                    val finalInternal = when {
                        rawInternal.startsWith("/sdcard/") -> "/data/media/0/" + rawInternal.removePrefix("/sdcard/")
                        rawInternal == "/sdcard" -> "/data/media/0"
                        else -> rawInternal
                    }
                    val finalLabel = labelText.trim().ifEmpty { finalInternal.trimEnd('/').substringAfterLast('/') }
                    val finalSd = customSdPathText.trim().ifEmpty { "$sdBase/MountX/Custom/${finalLabel.replace(" ", "_")}" }
                    onAdd(finalLabel, finalInternal, finalSd, preserveMedia)
                },
                enabled = internalPathText.isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.height(44.dp)
            ) {
                Text(
                    text = stringResource(R.string.dialog_add_custom_confirm),
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.height(44.dp)
            ) {
                Text(
                    text = stringResource(R.string.common_cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp
                )
            }
        }
    )

    if (showRootPickerForInternal) {
        app.mountx.ui.components.RootDirectoryPickerSheet(
            initialPath = internalPathText.ifBlank { "/data/media/0" },
            sdBasePath = sdBase,
            onDismiss = { showRootPickerForInternal = false },
            onPathSelected = { pickedPath ->
                internalPathText = pickedPath
                if (labelText.isBlank()) {
                    labelText = pickedPath.trimEnd('/').substringAfterLast('/').ifBlank { "custom" }
                }
                if (!isManualSdPath) {
                    val folderName = pickedPath.trimEnd('/').substringAfterLast('/').ifBlank { "custom" }
                    customSdPathText = "$sdBase/MountX/Custom/$folderName"
                }
            }
        )
    }

    if (showRootPickerForSd) {
        app.mountx.ui.components.RootDirectoryPickerSheet(
            initialPath = customSdPathText.ifBlank { "$sdBase/MountX/Custom" },
            sdBasePath = sdBase,
            onDismiss = { showRootPickerForSd = false },
            onPathSelected = { pickedPath ->
                customSdPathText = pickedPath
                isManualSdPath = true
            }
        )
    }
}

@Composable
private fun CategoryCardItem(
    item: UnifiedCategoryItem,
    isSelectionMode: Boolean,
    isChecked: Boolean,
    onToggleCheck: () -> Unit,
    onInspect: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            1.dp,
            if (isSelectionMode && isChecked) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
        ),
        modifier = modifier
            .fillMaxWidth()
            .clickable(
                onClick = {
                    if (isSelectionMode) onToggleCheck() else onInspect()
                }
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (isSelectionMode) {
                Checkbox(
                    checked = isChecked,
                    onCheckedChange = { onToggleCheck() },
                    modifier = Modifier
                        .size(24.dp)
                        .padding(top = 2.dp)
                )
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .background(
                        color = item.iconTint.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(8.dp)
                    )
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = null,
                    tint = item.iconTint,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                // Row 1: Title + Status Dot on Left, Size on Right
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (item.isMicroSd) {
                            val isCatActive = item.isCategoryMounted
                            val dotColor = if (isCatActive) adaptiveEmerald() else adaptiveCrimson()
                            Box(
                                modifier = Modifier
                                    .size(6.5.dp)
                                    .background(dotColor, CircleShape)
                            )
                        }
                    }

                    Text(
                        text = FormatUtils.formatExactBytes(item.bytes),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }

                // Row 2: Subtitle (Full width of column, never vertically crushed)
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                // Row 3: Badges (Full width of column, spacedBy(5.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (isSelectionMode && item.isRisk) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = Color(0x1AE53935),
                            border = BorderStroke(0.5.dp, Color(0xFFE53935).copy(alpha = 0.5f))
                        ) {
                            Text(
                                text = stringResource(R.string.manage_badge_performance_risk),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = Color(0xFFE53935),
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }
                    }

                    val isMicroSd = item.isMicroSd
                    val isUsb = item.isUsbOtg
                    val badgeBg = if (isMicroSd) {
                        if (isUsb) Color(0x1A00ACC1) else Color(0x1A3BA71A)
                    } else MaterialTheme.colorScheme.surfaceVariant
                    val badgeBorder = if (isMicroSd) {
                        if (isUsb) Color(0xFF00ACC1).copy(alpha = 0.5f) else Color(0xFF3BA71A).copy(alpha = 0.5f)
                    } else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    val badgeTint = if (isMicroSd) {
                        if (isUsb) Color(0xFF00ACC1) else Color(0xFF3BA71A)
                    } else MaterialTheme.colorScheme.onSurfaceVariant

                    val badgeLabel = when {
                        !item.isMicroSd -> stringResource(R.string.common_internal)
                        !item.storageTitle.isNullOrBlank() -> item.storageTitle
                        item.isUsbOtg -> stringResource(R.string.manage_location_badge_usb_otg)
                        else -> stringResource(R.string.common_external)
                    }

                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = badgeBg,
                        border = BorderStroke(0.5.dp, badgeBorder)
                    ) {
                        Text(
                            text = badgeLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = badgeTint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }

                    if (item.isMicroSd && (item.id in listOf("private", "cache", "apk", "lib") || item.mountCategory == MountPointCategory.PRIVATE_INTERNAL || item.mountCategory == MountPointCategory.CACHE_SHADERS || item.mountCategory == MountPointCategory.APP_PACKAGE)) {
                        val isImg = item.isVirtualContainer || item.migrationMethod == InternalMigrationMethod.CONTAINER_IMG
                        val methodBadge = if (isImg) stringResource(R.string.manage_method_badge_container_short) else stringResource(R.string.manage_method_badge_native_short)
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = if (isImg) Color(0x1A7E57C2) else Color(0x1A00ACC1),
                            border = BorderStroke(0.5.dp, if (isImg) Color(0xFF7E57C2).copy(alpha = 0.5f) else Color(0xFF00ACC1).copy(alpha = 0.5f))
                        ) {
                            Text(
                                text = methodBadge,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = if (isImg) Color(0xFF7E57C2) else Color(0xFF00ACC1),
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            if (!isSelectionMode) {
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier
                        .size(16.dp)
                        .align(Alignment.CenterVertically)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategoryInspectorBottomSheet(
    item: UnifiedCategoryItem,
    onDismiss: () -> Unit,
    onRequestDirectMount: () -> Unit = {},
    onRequestTransfer: () -> Unit = {},
    onRequestUnmount: () -> Unit = {},
    onRequestDelete: () -> Unit,
    onTogglePreserveMedia: ((Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        dragHandle = { BottomSheetDefaults.DragHandle() },
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // ── HEADER: Category Icon, Name, Subtitle, and Size ──
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(44.dp)
                        .background(
                            color = item.iconTint.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(10.dp)
                        )
                ) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = null,
                        tint = item.iconTint,
                        modifier = Modifier.size(24.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = item.subtitle,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = FormatUtils.formatExactBytes(item.bytes),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.primary
                    )
                    val isUsb = item.isUsbOtg || item.sdPath.startsWith("/mnt/media_rw/")
                    val badgeColor = when {
                        !item.isMicroSd -> MaterialTheme.colorScheme.onSurfaceVariant
                        isUsb -> Color(0xFF00ACC1)
                        else -> Color(0xFF3BA71A)
                    }
                    val badgeBg = when {
                        !item.isMicroSd -> MaterialTheme.colorScheme.surfaceVariant
                        isUsb -> Color(0x1A00ACC1)
                        else -> Color(0x1A3BA71A)
                    }
                    val badgeBorder = when {
                        !item.isMicroSd -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        isUsb -> Color(0xFF00ACC1).copy(alpha = 0.5f)
                        else -> Color(0xFF3BA71A).copy(alpha = 0.5f)
                    }
                    val badgeText = when {
                        !item.isMicroSd -> "[Internal]"
                        isUsb -> if (!item.storageTitle.isNullOrBlank()) "[${item.storageTitle}]" else "[USB OTG]"
                        !item.storageTitle.isNullOrBlank() -> "[${item.storageTitle}]"
                        else -> "[MicroSD]"
                    }
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = badgeBg,
                        border = BorderStroke(0.5.dp, badgeBorder)
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = badgeColor,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }

                    if (item.isMicroSd && (item.id in listOf("private", "cache", "apk", "lib") || item.mountCategory == MountPointCategory.PRIVATE_INTERNAL || item.mountCategory == MountPointCategory.CACHE_SHADERS || item.mountCategory == MountPointCategory.APP_PACKAGE)) {
                        val isImg = item.isVirtualContainer || item.migrationMethod == InternalMigrationMethod.CONTAINER_IMG
                        val methodBadge = if (isImg) stringResource(R.string.manage_method_badge_container_short) else stringResource(R.string.manage_method_badge_native_short)
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = if (isImg) Color(0x1A7E57C2) else Color(0x1A00ACC1),
                            border = BorderStroke(0.5.dp, if (isImg) Color(0xFF7E57C2).copy(alpha = 0.5f) else Color(0xFF00ACC1).copy(alpha = 0.5f))
                        ) {
                            Text(
                                text = methodBadge,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = if (isImg) Color(0xFF7E57C2) else Color(0xFF00ACC1),
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }

                    if (item.userId > 0) {
                        val userLabel = when (item.userId) {
                            999 -> stringResource(R.string.user_profile_dual_apps)
                            10 -> stringResource(R.string.user_profile_work, item.userId)
                            else -> stringResource(R.string.user_profile_custom, item.userId)
                        }
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = Color(0xFF6366F1).copy(alpha = 0.15f),
                            border = BorderStroke(0.5.dp, Color(0xFF6366F1).copy(alpha = 0.5f))
                        ) {
                            Text(
                                text = userLabel,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = Color(0xFF818CF8),
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
            )

            // ── CARD 1: LIVE MOUNT STATUS ──
            Card(
                shape = RoundedCornerShape(10.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (item.isCategoryMounted) Color(0x0D3BA71A)
                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                ),
                border = BorderStroke(
                    1.dp,
                    if (item.isCategoryMounted) Color(0xFF3BA71A).copy(alpha = 0.45f)
                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (item.isCategoryMounted) Icons.Default.CheckCircle else Icons.Default.Storage,
                        contentDescription = null,
                        tint = if (item.isCategoryMounted) Color(0xFF3BA71A) else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.category_inspector_mount_status),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = if (item.isCategoryMounted) stringResource(R.string.category_inspector_mount_active)
                                   else stringResource(R.string.category_inspector_mount_inactive),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = if (item.isCategoryMounted) Color(0xFF3BA71A) else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // ── CARD 1B: MEDIA VISIBILITY (NO .NOMEDIA FILTER) ──
            if (item.mountCategory == MountPointCategory.MEDIA_DOWNLOADS || item.mountCategory == MountPointCategory.CUSTOM) {
                var isMediaVisible by remember(item.id, item.preserveMedia) { mutableStateOf(item.preserveMedia) }

                Card(
                    shape = RoundedCornerShape(10.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier.weight(1f).padding(end = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PermMedia,
                                    contentDescription = null,
                                    tint = Color(0xFF818CF8),
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = stringResource(R.string.category_preserve_media_title),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Text(
                                text = stringResource(R.string.category_preserve_media_desc),
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.5.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = isMediaVisible,
                            onCheckedChange = { checked ->
                                isMediaVisible = checked
                                onTogglePreserveMedia?.invoke(checked)
                            }
                        )
                    }
                }
            }

            // ── CARD 2: INTERNAL STORAGE PATH ──
            Card(
                shape = RoundedCornerShape(10.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Smartphone,
                                contentDescription = null,
                                tint = Color(0xFFDF4006),
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.category_inspector_internal_title),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = Color(0xFFDF4006)
                            )
                        }

                        val isUsb = item.isUsbOtg || item.sdPath.startsWith("/mnt/media_rw/")
                        val internalMountedNote = if (isUsb) {
                            stringResource(R.string.category_inspector_internal_mounted_note_usb)
                        } else {
                            stringResource(R.string.category_inspector_internal_mounted_note)
                        }
                        val internalMountedNoteColor = if (isUsb) Color(0xFF00ACC1) else Color(0xFF3BA71A)

                        Text(
                            text = if (item.isCategoryMounted) internalMountedNote
                                   else FormatUtils.formatExactBytes(item.internalBytes),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = if (item.isCategoryMounted) internalMountedNoteColor else MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = item.internalPath.ifBlank { "—" },
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(8.dp)
                        )
                    }

                    if (item.internalPath.isNotBlank()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("MountX Path", item.internalPath))
                                    Toast.makeText(context, context.getString(R.string.category_inspector_path_copied), Toast.LENGTH_SHORT).show()
                                },
                                shape = RoundedCornerShape(6.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.heightIn(min = 44.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ContentCopy,
                                    contentDescription = null,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = stringResource(R.string.category_inspector_copy_path),
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp)
                                )
                            }
                        }
                    }
                }
            }

            // ── CARD 3: MICROSD / EXTERNAL STORAGE PATH ──
            Card(
                shape = RoundedCornerShape(10.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val isUsb = item.isUsbOtg || item.sdPath.startsWith("/mnt/media_rw/")
                    val storageCardColor = if (isUsb) Color(0xFF00ACC1) else Color(0xFF3BA71A)
                    val storageCardTitle = if (isUsb) {
                        item.storageTitle ?: stringResource(R.string.category_inspector_usb_title)
                    } else {
                        item.storageTitle ?: stringResource(R.string.category_inspector_microsd_title)
                    }
                    val storageNotMigrated = if (isUsb) {
                        stringResource(R.string.category_inspector_not_migrated_usb)
                    } else {
                        stringResource(R.string.category_inspector_not_migrated)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (isUsb) Icons.Default.Usb else Icons.Default.SdCard,
                                contentDescription = null,
                                tint = storageCardColor,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = storageCardTitle,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = storageCardColor
                            )
                        }

                        Text(
                            text = if (item.sdBytes > 0L) FormatUtils.formatExactBytes(item.sdBytes)
                                   else storageNotMigrated,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 11.5.sp,
                                fontWeight = if (item.sdBytes > 0L) FontWeight.Bold else FontWeight.Normal
                            ),
                            color = if (item.sdBytes > 0L) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = item.sdPath.ifBlank { "—" },
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(8.dp)
                        )
                    }

                    if (item.sdPath.isNotBlank()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("MountX Path", item.sdPath))
                                    Toast.makeText(context, context.getString(R.string.category_inspector_path_copied), Toast.LENGTH_SHORT).show()
                                },
                                shape = RoundedCornerShape(6.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.heightIn(min = 44.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ContentCopy,
                                    contentDescription = null,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = stringResource(R.string.category_inspector_copy_path),
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp)
                                )
                            }
                        }
                    }
                }
            }

            // ── CARD: CATEGORY STORAGE ACTIONS ──
            Card(
                shape = RoundedCornerShape(10.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.category_actions_title),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.primary
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onRequestDirectMount,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp)
                        ) {
                            Icon(
                                imageVector = if (item.isCategoryMounted) Icons.Default.SwapHoriz else Icons.Default.Link,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (item.isCategoryMounted) stringResource(R.string.category_inspector_action_change_target)
                                       else stringResource(R.string.category_inspector_action_direct_mount),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Button(
                            onClick = onRequestTransfer,
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.DriveFileMove,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.category_inspector_action_transfer),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (item.isCategoryMounted) {
                        val unmountBorderColor = if (isDark) WarmCrimsonBorderDark else WarmCrimsonBorderLight
                        val unmountTextColor = if (isDark) WarmCrimsonDark else WarmCrimsonLight
                        OutlinedButton(
                            onClick = onRequestUnmount,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, unmountBorderColor),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = unmountTextColor),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.LinkOff,
                                contentDescription = null,
                                tint = unmountTextColor,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.category_inspector_action_unmount),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = unmountTextColor
                            )
                        }
                    }
                }
            }

            // ── ACTION: DELETE CATEGORY DATA ──
            val hasDataToDelete = item.internalBytes > 0L || item.sdBytes > 0L || item.bytes > 0L
            if (hasDataToDelete) {
                OutlinedButton(
                    onClick = onRequestDelete,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (isDark) WarmCrimsonBorderDark else WarmCrimsonBorderLight),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (isDark) WarmCrimsonBgDark else WarmCrimsonBgLight,
                        contentColor = if (isDark) WarmCrimsonDark else WarmCrimsonLight
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = if (isDark) WarmCrimsonDark else WarmCrimsonLight
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.category_inspector_delete_btn),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = if (isDark) WarmCrimsonDark else WarmCrimsonLight
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@Composable
private fun CategoryDeleteConfirmDialog(
    item: UnifiedCategoryItem,
    isDeleting: Boolean,
    onConfirm: (CategoryDeleteLocation) -> Unit,
    onDismiss: () -> Unit
) {
    val hasBoth = item.internalBytes > 0L && item.sdBytes > 0L
    val initialLocation = when {
        hasBoth -> CategoryDeleteLocation.BOTH
        item.isCategoryMounted || item.sdBytes > 0L -> CategoryDeleteLocation.SD_ONLY
        else -> CategoryDeleteLocation.INTERNAL_ONLY
    }
    var selectedLocation by remember { mutableStateOf(initialLocation) }

    AlertDialog(
        onDismissRequest = { if (!isDeleting) onDismiss() },
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(20.dp),
        icon = {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = Color(0xFFE53935),
                modifier = Modifier.size(32.dp)
            )
        },
        title = {
            Text(
                text = stringResource(R.string.category_inspector_delete_dialog_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.category_inspector_delete_dialog_subtitle, item.title),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (item.id == "apk") {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color(0x1AE53935),
                        border = BorderStroke(0.5.dp, Color(0xFFE53935).copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.category_inspector_delete_warning_apk),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = Color(0xFFE53935),
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                } else if (item.id == "lib") {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color(0x1AE53935),
                        border = BorderStroke(0.5.dp, Color(0xFFE53935).copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.category_inspector_delete_warning_lib),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = Color(0xFFE53935),
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }

                if (!hasBoth) {
                    val locationText = if (item.isCategoryMounted || item.sdBytes > 0L) {
                        stringResource(R.string.category_inspector_delete_loc_sd_mounted_hint, FormatUtils.formatExactBytes(item.sdBytes))
                    } else {
                        stringResource(R.string.category_inspector_delete_loc_internal_hint, FormatUtils.formatExactBytes(item.internalBytes))
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (item.isCategoryMounted || item.sdBytes > 0L) Icons.Default.SdCard else Icons.Default.Smartphone,
                                contentDescription = null,
                                tint = if (item.isCategoryMounted || item.sdBytes > 0L) Color(0xFF3BA71A) else Color(0xFFDF4006),
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = locationText,
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                if (hasBoth) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        // Option 1: Internal only
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedLocation = CategoryDeleteLocation.INTERNAL_ONLY }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selectedLocation == CategoryDeleteLocation.INTERNAL_ONLY,
                                onClick = { selectedLocation = CategoryDeleteLocation.INTERNAL_ONLY }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(
                                    R.string.category_inspector_delete_loc_internal,
                                    FormatUtils.formatExactBytes(item.internalBytes)
                                ),
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp)
                            )
                        }

                        // Option 2: SD only
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedLocation = CategoryDeleteLocation.SD_ONLY }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selectedLocation == CategoryDeleteLocation.SD_ONLY,
                                onClick = { selectedLocation = CategoryDeleteLocation.SD_ONLY }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(
                                    R.string.category_inspector_delete_loc_sd,
                                    FormatUtils.formatExactBytes(item.sdBytes)
                                ),
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp)
                            )
                        }

                        // Option 3: Both
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedLocation = CategoryDeleteLocation.BOTH }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selectedLocation == CategoryDeleteLocation.BOTH,
                                onClick = { selectedLocation = CategoryDeleteLocation.BOTH }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(
                                    R.string.category_inspector_delete_loc_both,
                                    FormatUtils.formatExactBytes(item.internalBytes + item.sdBytes)
                                ),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                        }
                    }
                }

                if (isDeleting) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = Color(0xFFE53935)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.category_inspector_deleting),
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selectedLocation) },
                enabled = !isDeleting,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFDC2626),
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.category_inspector_delete_confirm_action),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isDeleting
            ) {
                Text(text = stringResource(R.string.common_cancel))
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SmartStoragePartitionBottomSheet(
    availableDisks: List<SdCardDiskInfo>,
    internalFreeBytes: Long,
    selectedCategoryIds: Set<String>,
    categories: List<UnifiedCategoryItem>,
    currentSdBase: String = "/data/sdext2",
    modalMode: TargetModalMode = TargetModalMode.TRANSFER,
    onDismiss: () -> Unit,
    onConfirmMove: (
        dir: MoveDirection,
        targetDisk: SdCardDiskInfo?,
        targetPartition: PartitionInfo?,
        migrationMethods: Map<String, InternalMigrationMethod>
    ) -> Unit,
    onConfirmDirectMount: ((
        targetDisk: SdCardDiskInfo?,
        targetPartition: PartitionInfo?,
        migrationMethods: Map<String, InternalMigrationMethod>
    ) -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var modalStep by remember { mutableStateOf(1) } // 1: Disk, 2: Partition, 3: Confirmation

    val externalDisks = remember(availableDisks) {
        availableDisks
    }

    val selectedItems = remember(selectedCategoryIds, categories) {
        categories.filter { selectedCategoryIds.contains(it.id) }
    }
    val allSelectedOnInternal = remember(selectedItems) {
        selectedItems.isNotEmpty() && selectedItems.all { !it.isMicroSd }
    }
    val allSelectedOnMicroSd = remember(selectedItems) {
        selectedItems.isNotEmpty() && selectedItems.all { it.isMicroSd }
    }
    val totalSelectedBytes = remember(selectedItems) {
        selectedItems.sumOf { it.bytes }
    }
    val hasRiskSelected = remember(selectedItems) {
        selectedItems.any { it.isRisk }
    }

    val internalSelectedItems = remember(selectedItems) {
        selectedItems.filter {
            it.id in listOf("private", "private_internal", "cache", "apk", "lib") ||
            it.mountCategory == MountPointCategory.PRIVATE_INTERNAL ||
            it.mountCategory == MountPointCategory.CACHE_SHADERS ||
            it.mountCategory == MountPointCategory.APP_PACKAGE
        }
    }
    val hasInternalCategories = internalSelectedItems.isNotEmpty()

    var defaultMigrationMethod by remember { mutableStateOf(InternalMigrationMethod.AUTO) }
    var isCustomMethodMode by remember { mutableStateOf(false) }
    var categoryMethods by remember(selectedCategoryIds) {
        mutableStateOf(
            selectedCategoryIds.associateWith { InternalMigrationMethod.AUTO }.toMutableMap()
        )
    }

    var isTargetInternal by remember(allSelectedOnMicroSd, modalMode) {
        mutableStateOf(if (modalMode == TargetModalMode.DIRECT_MOUNT) false else allSelectedOnMicroSd)
    }

    var selectedDisk by remember(externalDisks) {
        mutableStateOf<SdCardDiskInfo?>(externalDisks.firstOrNull())
    }

    var selectedPartition by remember(selectedDisk, allSelectedOnMicroSd, currentSdBase, modalMode) {
        val allParts = selectedDisk?.partitions ?: emptyList()
        val validPart = if (modalMode != TargetModalMode.DIRECT_MOUNT && allSelectedOnMicroSd) {
            allParts.firstOrNull { it.mountPoint != null && it.mountPoint.trimEnd('/') != currentSdBase.trimEnd('/') }
        } else {
            allParts.firstOrNull()
        }
        mutableStateOf(validPart)
    }

    val (sourceDiskForInternal, sourcePartitionForInternal) = remember(selectedItems, externalDisks, currentSdBase) {
        resolveSourceDiskAndPartition(
            samplePaths = selectedItems.mapNotNull { it.sdPath.takeIf(String::isNotBlank) },
            disks = externalDisks,
            fallbackBase = currentSdBase
        )
    }

    val targetFsType = (selectedPartition?.fsType
        ?: selectedDisk?.partitions?.firstOrNull { part ->
            part.mountPoint != null && (selectedPartition?.mountPoint ?: "").startsWith(part.mountPoint)
        }?.fsType ?: "").lowercase()
    val isTargetPosix = targetFsType in listOf("ext4", "f2fs", "ext2", "ext3", "btrfs", "xfs") ||
        (selectedPartition == null && isPosixStorageTarget(currentSdBase, availableDisks))

    LaunchedEffect(isTargetPosix) {
        if (!isTargetPosix && defaultMigrationMethod == InternalMigrationMethod.NATIVE_FOLDER) {
            defaultMigrationMethod = InternalMigrationMethod.AUTO
        }
        if (!isTargetPosix) {
            categoryMethods.forEach { (catId, method) ->
                if (method == InternalMigrationMethod.NATIVE_FOLDER) {
                    categoryMethods[catId] = InternalMigrationMethod.AUTO
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header Row with Title and Close Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (modalMode == TargetModalMode.DIRECT_MOUNT) stringResource(R.string.manage_direct_mount_title)
                           else stringResource(R.string.manage_target_modal_title),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 16.5.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.common_close),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // 3-Step Stepper Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StepBadge(
                    stepNumber = 1,
                    label = stringResource(R.string.manage_step_pick_disk),
                    isActive = modalStep == 1,
                    isDone = modalStep > 1
                )

                HorizontalDivider(
                    color = if (modalStep > 1) CyberEmerald else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 6.dp)
                )

                StepBadge(
                    stepNumber = 2,
                    label = stringResource(R.string.manage_step_pick_partition),
                    isActive = modalStep == 2,
                    isDone = modalStep > 2
                )

                HorizontalDivider(
                    color = if (modalStep > 2) CyberEmerald else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 6.dp)
                )

                StepBadge(
                    stepNumber = 3,
                    label = stringResource(R.string.manage_step_confirm),
                    isActive = modalStep == 3,
                    isDone = false
                )
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
            )

            // Step Content
            when (modalStep) {
                1 -> {
                    // ── LANGKAH 1: PILIH DISK ──
                    Text(
                        text = if (modalMode == TargetModalMode.DIRECT_MOUNT) stringResource(R.string.manage_direct_mount_subtitle)
                               else stringResource(R.string.manage_pick_disk_subtitle),
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Option 1: Memori Internal (Only shown in TRANSFER mode)
                        if (modalMode != TargetModalMode.DIRECT_MOUNT) {
                            Card(
                                shape = RoundedCornerShape(10.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (allSelectedOnInternal) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                    else MaterialTheme.colorScheme.surface
                                ),
                                border = BorderStroke(
                                    1.dp,
                                    if (!allSelectedOnInternal && isTargetInternal) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !allSelectedOnInternal) {
                                        isTargetInternal = true
                                        selectedDisk = null
                                        selectedPartition = null
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(36.dp)
                                            .background(
                                                color = if (allSelectedOnInternal) Color.Gray.copy(alpha = 0.15f) else Color(0xFFDF4006).copy(alpha = 0.12f),
                                                shape = RoundedCornerShape(8.dp)
                                            )
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Smartphone,
                                            contentDescription = null,
                                            tint = if (allSelectedOnInternal) Color.Gray else Color(0xFFDF4006),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }

                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(1.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.manage_internal_memory_label),
                                            style = MaterialTheme.typography.titleSmall.copy(
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = if (allSelectedOnInternal) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                                    else MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = if (allSelectedOnInternal) stringResource(R.string.manage_current_location_disabled)
                                                   else stringResource(R.string.manage_available_space, FormatUtils.formatExactBytes(internalFreeBytes)),
                                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                            color = if (allSelectedOnInternal) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    RadioButton(
                                        selected = !allSelectedOnInternal && isTargetInternal,
                                        onClick = if (!allSelectedOnInternal) {
                                            {
                                                isTargetInternal = true
                                                selectedDisk = null
                                                selectedPartition = null
                                            }
                                        } else null,
                                        enabled = !allSelectedOnInternal
                                    )
                                }
                            }
                        }

                        // Option 2+: External Disks (MicroSD / USB OTG)
                        if (externalDisks.isNotEmpty()) {
                            externalDisks.forEach { disk ->
                                val hasOtherPartitions = disk.partitions.any { part ->
                                    !part.mountPoint.isNullOrBlank() && part.mountPoint.trimEnd('/') != currentSdBase.trimEnd('/')
                                }
                                val isDiskDisabled = if (modalMode == TargetModalMode.DIRECT_MOUNT) false else (allSelectedOnMicroSd && !hasOtherPartitions)
                                val isSelected = !isTargetInternal && selectedDisk == disk
                                Card(
                                    shape = RoundedCornerShape(10.dp),
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (isDiskDisabled) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                        else MaterialTheme.colorScheme.surface
                                    ),
                                    border = BorderStroke(
                                        1.dp,
                                        if (!isDiskDisabled && isSelected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = !isDiskDisabled) {
                                            isTargetInternal = false
                                            selectedDisk = disk
                                            selectedPartition = disk.partitions.firstOrNull { it.mountPoint != null && it.mountPoint.trimEnd('/') != currentSdBase.trimEnd('/') }
                                                ?: disk.partitions.firstOrNull()
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(36.dp)
                                                .background(
                                                    color = if (isDiskDisabled) Color.Gray.copy(alpha = 0.15f)
                                                            else if (disk.diskType == DiskType.USB_OTG) Color(0xFF7E57C2).copy(alpha = 0.12f)
                                                            else Color(0xFF3BA71A).copy(alpha = 0.12f),
                                                    shape = RoundedCornerShape(8.dp)
                                                )
                                        ) {
                                            Icon(
                                                imageVector = if (disk.diskType == DiskType.USB_OTG) Icons.Default.Usb else Icons.Default.SdCard,
                                                contentDescription = null,
                                                tint = if (isDiskDisabled) Color.Gray
                                                       else if (disk.diskType == DiskType.USB_OTG) Color(0xFF7E57C2)
                                                       else Color(0xFF3BA71A),
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }

                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(1.dp)
                                        ) {
                                            Text(
                                                text = disk.hardwareTitle,
                                                style = MaterialTheme.typography.titleSmall.copy(
                                                    fontSize = 13.5.sp,
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                color = if (isDiskDisabled) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                                        else MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = if (isDiskDisabled) stringResource(R.string.manage_current_location_disabled)
                                                       else "${FormatUtils.formatLegendBytes(disk.totalFreeBytes)} / ${FormatUtils.formatLegendBytes(disk.totalSizeBytes)}",
                                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                                color = if (isDiskDisabled) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }

                                        RadioButton(
                                            selected = !isDiskDisabled && isSelected,
                                            onClick = if (!isDiskDisabled) {
                                                {
                                                    isTargetInternal = false
                                                    selectedDisk = disk
                                                    selectedPartition = disk.partitions.firstOrNull { it.mountPoint != null && it.mountPoint.trimEnd('/') != currentSdBase.trimEnd('/') }
                                                        ?: disk.partitions.firstOrNull()
                                                }
                                            } else null,
                                            enabled = !isDiskDisabled
                                        )
                                    }
                                }
                            }
                        } else {
                            val isSelected = !isTargetInternal
                            Card(
                                shape = RoundedCornerShape(10.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        isTargetInternal = false
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(36.dp)
                                            .background(Color(0xFF3BA71A).copy(alpha = 0.12f), shape = RoundedCornerShape(8.dp))
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.SdCard,
                                            contentDescription = null,
                                            tint = Color(0xFF3BA71A),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }

                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(1.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.manage_location_badge_microsd),
                                            style = MaterialTheme.typography.titleSmall.copy(
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = stringResource(R.string.manage_microsd_recommended_label),
                                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    RadioButton(
                                        selected = isSelected,
                                        onClick = { isTargetInternal = false }
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Button(
                        onClick = {
                            if (isTargetInternal) {
                                modalStep = 3
                            } else {
                                modalStep = 2
                            }
                        },
                        enabled = if (modalMode == TargetModalMode.DIRECT_MOUNT) {
                            selectedDisk != null || externalDisks.isEmpty()
                        } else {
                            (isTargetInternal && !allSelectedOnInternal) ||
                            (!isTargetInternal && (selectedDisk == null || !allSelectedOnMicroSd || selectedDisk!!.partitions.any { !it.mountPoint.isNullOrBlank() && it.mountPoint.trimEnd('/') != currentSdBase.trimEnd('/') }))
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                    ) {
                        Text(
                            text = if (isTargetInternal) stringResource(R.string.manage_btn_continue_step)
                                   else stringResource(R.string.manage_btn_continue_to_partition),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }

                2 -> {
                    // ── LANGKAH 2: PILIH PARTISI ──
                    Text(
                        text = stringResource(
                            R.string.manage_pick_partition_subtitle,
                            selectedDisk?.hardwareTitle ?: stringResource(R.string.manage_location_badge_microsd)
                        ),
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    val partitions = selectedDisk?.partitions ?: emptyList()

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (partitions.isNotEmpty()) {
                            partitions.forEach { partition ->
                                val isCurrentPartition = if (modalMode == TargetModalMode.DIRECT_MOUNT) false else (allSelectedOnMicroSd && (
                                    (!partition.mountPoint.isNullOrBlank() && partition.mountPoint.trimEnd('/') == currentSdBase.trimEnd('/')) ||
                                    (partition.mountPoint.isNullOrBlank() && currentSdBase == "/data/sdext2" && partition.partitionNumber == 3)
                                ))
                                val isSelected = !isCurrentPartition && selectedPartition == partition
                                Card(
                                    shape = RoundedCornerShape(10.dp),
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (isCurrentPartition) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                        else MaterialTheme.colorScheme.surface
                                    ),
                                    border = BorderStroke(
                                        1.dp,
                                        if (!isCurrentPartition && isSelected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = !isCurrentPartition) { selectedPartition = partition }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(36.dp)
                                                .background(
                                                    if (isCurrentPartition) Color.Gray.copy(alpha = 0.15f)
                                                    else MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                                    shape = RoundedCornerShape(8.dp)
                                                )
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.SdStorage,
                                                contentDescription = null,
                                                tint = if (isCurrentPartition) Color.Gray else MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }

                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(1.dp)
                                        ) {
                                            Text(
                                                text = "${stringResource(R.string.storage_wizard_partition_n, partition.partitionNumber)} (${partition.fsType.ifBlank { "EXT4" }})",
                                                style = MaterialTheme.typography.titleSmall.copy(
                                                    fontSize = 13.5.sp,
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                color = if (isCurrentPartition) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                                        else MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = if (isCurrentPartition) stringResource(R.string.manage_current_location_disabled)
                                                       else "${FormatUtils.formatLegendBytes(partition.freeBytes)} / ${FormatUtils.formatLegendBytes(partition.sizeBytes)}",
                                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                                color = if (isCurrentPartition) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }

                                        RadioButton(
                                            selected = isSelected,
                                            onClick = if (!isCurrentPartition) { { selectedPartition = partition } } else null,
                                            enabled = !isCurrentPartition
                                        )
                                    }
                                }
                            }
                        } else {
                            Card(
                                shape = RoundedCornerShape(10.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(36.dp)
                                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f), shape = RoundedCornerShape(8.dp))
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.SdStorage,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }

                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(1.dp)
                                    ) {
                                        Text(
                                            text = "${stringResource(R.string.storage_wizard_partition_n, 1)} (EXT4)",
                                            style = MaterialTheme.typography.titleSmall.copy(
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = selectedDisk?.hardwareTitle ?: stringResource(R.string.manage_location_badge_microsd),
                                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    RadioButton(
                                        selected = true,
                                        onClick = null
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { modalStep = 1 },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.manage_btn_back_step),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                            )
                        }

                        Button(
                            onClick = { modalStep = 3 },
                            enabled = selectedPartition != null && (modalMode == TargetModalMode.DIRECT_MOUNT || (!allSelectedOnMicroSd || selectedPartition?.mountPoint?.trimEnd('/') != currentSdBase.trimEnd('/') )),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.manage_btn_continue_step),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    }
                }

                3 -> {
                    // ── LANGKAH 3: KONFIRMASI ──
                    val sourceTitle: String
                    val sourceSubtitle: String?
                    val sourceIsInternal: Boolean

                    val destTitle: String
                    val destSubtitle: String?
                    val destIsInternal: Boolean

                    if (modalMode == TargetModalMode.DIRECT_MOUNT) {
                        sourceTitle = stringResource(R.string.manage_internal_memory_label)
                        sourceSubtitle = null
                        sourceIsInternal = true

                        destTitle = selectedDisk?.hardwareTitle ?: stringResource(R.string.manage_location_badge_microsd)
                        destSubtitle = selectedPartition?.let {
                            "${stringResource(R.string.storage_wizard_partition_n, it.partitionNumber)} • ${it.fsType.ifBlank { "EXT4" }.uppercase()}"
                        }
                        destIsInternal = false
                    } else if (isTargetInternal) {
                        val effectiveSourceDisk = sourceDiskForInternal ?: selectedDisk
                        val effectiveSourcePartition = sourcePartitionForInternal ?: selectedPartition
                        sourceTitle = effectiveSourceDisk?.hardwareTitle ?: stringResource(R.string.manage_location_badge_microsd)
                        sourceSubtitle = effectiveSourcePartition?.let {
                            "${stringResource(R.string.storage_wizard_partition_n, it.partitionNumber)} • ${it.fsType.ifBlank { "EXT4" }.uppercase()}"
                        }
                        sourceIsInternal = false

                        destTitle = stringResource(R.string.manage_internal_memory_label)
                        destSubtitle = null
                        destIsInternal = true
                    } else {
                        sourceTitle = stringResource(R.string.manage_internal_memory_label)
                        sourceSubtitle = null
                        sourceIsInternal = true

                        destTitle = selectedDisk?.hardwareTitle ?: stringResource(R.string.manage_location_badge_microsd)
                        destSubtitle = selectedPartition?.let {
                            "${stringResource(R.string.storage_wizard_partition_n, it.partitionNumber)} • ${it.fsType.ifBlank { "EXT4" }.uppercase()}"
                        }
                        destIsInternal = false
                    }

                    // Compact Migration Route Card
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Source Block
                                Column(
                                    modifier = Modifier.weight(1f),
                                    horizontalAlignment = Alignment.Start
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (sourceIsInternal) Icons.Default.PhoneAndroid else Icons.Default.SdCard,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = stringResource(R.string.manage_summary_from).uppercase(),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = 0.6.sp
                                            ),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = sourceTitle,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (sourceSubtitle != null) {
                                        Text(
                                            text = sourceSubtitle,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Medium
                                            ),
                                            color = CyberEmerald,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                // Arrow & Payload
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.padding(horizontal = 6.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
                                    ) {
                                        Text(
                                            text = FormatUtils.formatExactBytes(totalSelectedBytes),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                                        modifier = Modifier.size(15.dp)
                                    )
                                }

                                // Destination Block
                                Column(
                                    modifier = Modifier.weight(1f),
                                    horizontalAlignment = Alignment.End
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.manage_summary_to).uppercase(),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = 0.6.sp
                                            ),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                        )
                                        Icon(
                                            imageVector = if (destIsInternal) Icons.Default.PhoneAndroid else Icons.Default.SdCard,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = destTitle,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.End
                                    )
                                    if (destSubtitle != null) {
                                        Text(
                                            text = destSubtitle,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Medium
                                            ),
                                            color = CyberEmerald,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.End
                                        )
                                    }
                                }
                            }

                            // Footer line with category count
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = stringResource(R.string.manage_summary_selected_data),
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "${selectedCategoryIds.size} ${stringResource(R.string.manage_summary_categories_suffix)}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    // ── STORAGE METHOD SELECTOR (FOR INTERNAL / SYSTEM CATEGORIES) ──
                    if (!isTargetInternal && hasInternalCategories) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Tune,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.manage_method_selector_title),
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Text(
                                    text = stringResource(R.string.manage_method_selector_subtitle),
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.5.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            if (!isTargetPosix) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color(0x1AFFA000),
                                    border = BorderStroke(0.5.dp, Color(0xFFFFA000).copy(alpha = 0.5f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Info,
                                            contentDescription = null,
                                            tint = Color(0xFFFFA000),
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = stringResource(
                                                R.string.manage_method_non_posix_guard_notice,
                                                targetFsType.ifBlank { "exFAT/FAT32" }.uppercase()
                                            ),
                                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp, lineHeight = 13.5.sp),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }

                            // Single Grouped Container for Options
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    MethodOptionRow(
                                        title = stringResource(R.string.manage_method_auto_title),
                                        subtitle = stringResource(R.string.manage_method_auto_desc),
                                        badge = if (isTargetPosix) stringResource(R.string.manage_method_auto_badge_native)
                                                else stringResource(R.string.manage_method_auto_badge_container),
                                        badgeColor = CyberEmerald,
                                        isSelected = !isCustomMethodMode && defaultMigrationMethod == InternalMigrationMethod.AUTO,
                                        isEnabled = true,
                                        onSelect = {
                                            defaultMigrationMethod = InternalMigrationMethod.AUTO
                                            isCustomMethodMode = false
                                        }
                                    )

                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))

                                    MethodOptionRow(
                                        title = stringResource(R.string.manage_method_native_title),
                                        subtitle = stringResource(R.string.manage_method_native_desc),
                                        badge = stringResource(R.string.manage_method_native_badge),
                                        badgeColor = if (isTargetPosix) Color(0xFF00ACC1) else Color.Gray,
                                        isSelected = !isCustomMethodMode && defaultMigrationMethod == InternalMigrationMethod.NATIVE_FOLDER,
                                        isEnabled = isTargetPosix,
                                        onSelect = {
                                            if (isTargetPosix) {
                                                defaultMigrationMethod = InternalMigrationMethod.NATIVE_FOLDER
                                                isCustomMethodMode = false
                                            }
                                        }
                                    )

                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))

                                    MethodOptionRow(
                                        title = stringResource(R.string.manage_method_container_title),
                                        subtitle = stringResource(R.string.manage_method_container_desc),
                                        badge = stringResource(R.string.manage_method_container_badge),
                                        badgeColor = Color(0xFF7E57C2),
                                        isSelected = !isCustomMethodMode && defaultMigrationMethod == InternalMigrationMethod.CONTAINER_IMG,
                                        isEnabled = true,
                                        onSelect = {
                                            defaultMigrationMethod = InternalMigrationMethod.CONTAINER_IMG
                                            isCustomMethodMode = false
                                        }
                                    )
                                }
                            }

                            if (internalSelectedItems.size > 1) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { isCustomMethodMode = !isCustomMethodMode }
                                        .padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = stringResource(R.string.manage_method_customize_per_category),
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Switch(
                                        checked = isCustomMethodMode,
                                        onCheckedChange = { isCustomMethodMode = it }
                                    )
                                }

                                if (isCustomMethodMode) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        internalSelectedItems.forEach { catItem ->
                                            val currentMethod = categoryMethods[catItem.id] ?: defaultMigrationMethod
                                            PerCategoryMethodRow(
                                                item = catItem,
                                                currentMethod = currentMethod,
                                                isPosix = isTargetPosix,
                                                onMethodSelected = { newMethod ->
                                                    categoryMethods = categoryMethods.toMutableMap().apply {
                                                        put(catItem.id, newMethod)
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                            }

                            if (selectedItems.any { it.id in listOf("data", "obb", "media") }) {
                                Text(
                                    text = stringResource(R.string.manage_method_external_note),
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 9.5.sp,
                                        lineHeight = 13.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                            }
                        }
                    }

                    // Warning Card if APK or Lib is included in selection
                    if (hasRiskSelected) {
                        Card(
                            shape = RoundedCornerShape(10.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(0x1AFFA000)),
                            border = BorderStroke(1.dp, Color(0xFFFFA000).copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = Color(0xFFFFA000),
                                    modifier = Modifier.size(20.dp)
                                )

                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = stringResource(R.string.manage_warning_title),
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = Color(0xFFFFA000)
                                    )
                                    Text(
                                        text = stringResource(R.string.manage_warning_apk_lib_desc),
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontSize = 11.sp,
                                            lineHeight = 15.sp
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { if (isTargetInternal) modalStep = 1 else modalStep = 2 },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.manage_btn_back_step),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                            )
                        }

                        if (modalMode == TargetModalMode.DIRECT_MOUNT) {
                            Button(
                                onClick = {
                                    val effectiveMethods: Map<String, InternalMigrationMethod> = if (isCustomMethodMode) {
                                        categoryMethods
                                    } else {
                                        buildMap {
                                            put("default", defaultMigrationMethod)
                                            internalSelectedItems.forEach { put(it.id, defaultMigrationMethod) }
                                        }
                                    }
                                    onConfirmDirectMount?.invoke(
                                        selectedDisk,
                                        selectedPartition,
                                        effectiveMethods
                                    )
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                modifier = Modifier
                                    .weight(1.5f)
                                    .height(44.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Link,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = stringResource(R.string.manage_btn_confirm_direct_mount),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                        } else {
                            Button(
                                onClick = {
                                    val effectiveMethods: Map<String, InternalMigrationMethod> = if (isCustomMethodMode) {
                                        categoryMethods
                                    } else {
                                        buildMap {
                                            put("default", defaultMigrationMethod)
                                            internalSelectedItems.forEach { put(it.id, defaultMigrationMethod) }
                                        }
                                    }
                                    onConfirmMove(
                                        if (isTargetInternal) MoveDirection.TO_INTERNAL else MoveDirection.TO_SD,
                                        if (isTargetInternal) (sourceDiskForInternal ?: selectedDisk) else selectedDisk,
                                        if (isTargetInternal) (sourcePartitionForInternal ?: selectedPartition) else selectedPartition,
                                        effectiveMethods
                                    )
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                modifier = Modifier
                                    .weight(1.5f)
                                    .height(44.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = stringResource(R.string.manage_btn_start_move),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun MethodOptionRow(
    title: String,
    subtitle: String,
    badge: String,
    badgeColor: Color,
    isSelected: Boolean,
    isEnabled: Boolean,
    onSelect: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = isEnabled, onClick = onSelect)
            .background(
                if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
                else Color.Transparent
            )
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = isSelected,
            onClick = if (isEnabled) onSelect else null,
            enabled = isEnabled,
            modifier = Modifier.size(20.dp)
        )

        Spacer(modifier = Modifier.width(10.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold
                    ),
                    color = if (isEnabled) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )

                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = badgeColor.copy(alpha = 0.12f),
                    border = BorderStroke(0.5.dp, badgeColor.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = if (isEnabled) badgeColor else Color.Gray,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp)
                    )
                }
            }

            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 10.sp,
                    lineHeight = 13.sp
                ),
                color = if (isEnabled) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PerCategoryMethodRow(
    item: UnifiedCategoryItem,
    currentMethod: InternalMigrationMethod,
    isPosix: Boolean,
    onMethodSelected: (InternalMigrationMethod) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(8.dp)
            )
            .border(
                0.5.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                RoundedCornerShape(8.dp)
            )
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = item.icon,
                contentDescription = null,
                tint = item.iconTint,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val methods = listOf<Pair<InternalMigrationMethod, String>>(
                InternalMigrationMethod.AUTO to "Auto",
                InternalMigrationMethod.NATIVE_FOLDER to "Folder",
                InternalMigrationMethod.CONTAINER_IMG to ".img"
            )
            methods.forEach { (method, label) ->
                val isSelected = currentMethod == method
                val isEnabled = method != InternalMigrationMethod.NATIVE_FOLDER || isPosix
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                            else if (!isEnabled) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f)
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    border = BorderStroke(
                        0.5.dp,
                        if (isSelected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                    ),
                    modifier = Modifier.clickable(enabled = isEnabled) { onMethodSelected(method) }
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                        ),
                        color = if (isSelected) MaterialTheme.colorScheme.primary
                                else if (!isEnabled) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }
            }
        }
    }
}

/**
 * Tab 1: App Info Tab (Identitas Paket, Versi, Lingkungan Sandbox & Jalur Direktori)
 */
@Composable
private fun AppInfoTabContent(
    game: GameEntry,
    packageInfo: android.content.pm.PackageInfo?,
    onMount: (() -> Unit)? = null,
    onToggleMount: (() -> Unit)? = null,
    onReconcilePermissions: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    var showUnmountedLaunchDialog by remember { mutableStateOf(false) }

    val executeLaunch = {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(game.packageName)
        if (launchIntent != null) {
            context.startActivity(launchIntent)
        } else {
            Toast.makeText(context, context.getString(R.string.app_detail_cannot_open_directly), Toast.LENGTH_SHORT).show()
        }
    }

    val dateFormat = remember { SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()) }
    val installTimeStr = remember(packageInfo) {
        packageInfo?.firstInstallTime?.let { if (it > 0L) dateFormat.format(Date(it)) else "-" } ?: "-"
    }
    val updateTimeStr = remember(packageInfo) {
        packageInfo?.lastUpdateTime?.let { if (it > 0L) dateFormat.format(Date(it)) else "-" } ?: "-"
    }

    val targetSdkStr = remember(packageInfo) {
        packageInfo?.applicationInfo?.targetSdkVersion?.let { target ->
            val androidName = when (target) {
                35 -> "Android 15"
                34 -> "Android 14"
                33 -> "Android 13"
                32 -> "Android 12L"
                31 -> "Android 12"
                30 -> "Android 11"
                29 -> "Android 10"
                28 -> "Android 9"
                26, 27 -> "Android 8"
                else -> "API $target"
            }
            "$target ($androidName)"
        } ?: "-"
    }

    val minSdkStr = remember(packageInfo) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            packageInfo?.applicationInfo?.minSdkVersion?.let { minSdk ->
                val androidName = when (minSdk) {
                    24, 25 -> "Android 7"
                    26, 27 -> "Android 8"
                    28 -> "Android 9"
                    29 -> "Android 10"
                    30 -> "Android 11"
                    else -> "API $minSdk"
                }
                "$minSdk ($androidName)"
            } ?: "-"
        } else "-"
    }

    val uidStr = remember(packageInfo) {
        packageInfo?.applicationInfo?.uid?.toString() ?: "-"
    }

    val installerPackage = remember(packageInfo) {
        val defaultInstaller = context.getString(R.string.app_detail_installer_system_sideload)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.packageManager.getInstallSourceInfo(game.packageName).installingPackageName ?: defaultInstaller
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getInstallerPackageName(game.packageName) ?: defaultInstaller
            }
        } catch (_: Exception) {
            defaultInstaller
        }
    }

    val apkPath = remember(packageInfo) {
        packageInfo?.applicationInfo?.sourceDir ?: "-"
    }

    val nativeLibDir = remember(packageInfo) {
        packageInfo?.applicationInfo?.nativeLibraryDir ?: "-"
    }

    val copyToClipboard: (String, String) -> Unit = { label, value ->
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText(label, value)
        clipboard.setPrimaryClip(clip)
        Toast.makeText(context, context.getString(R.string.common_copied_toast, label), Toast.LENGTH_SHORT).show()
    }

    if (showUnmountedLaunchDialog) {
        val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
        AlertDialog(
            onDismissRequest = { showUnmountedLaunchDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Default.WarningAmber,
                    contentDescription = null,
                    tint = if (isDark) SunsetAmber else WarmAmberLight,
                    modifier = Modifier.size(28.dp)
                )
            },
            title = {
                Text(
                    text = stringResource(R.string.unmounted_launch_warning_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    textAlign = TextAlign.Center
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.unmounted_launch_warning_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showUnmountedLaunchDialog = false
                        onMount?.invoke() ?: onToggleMount?.invoke()
                        executeLaunch()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(stringResource(R.string.unmounted_launch_btn_mount_and_launch))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showUnmountedLaunchDialog = false
                        executeLaunch()
                    }
                ) {
                    Text(
                        text = stringResource(R.string.unmounted_launch_btn_launch_anyway),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // ── Action Buttons: Launch App & System App Settings ──
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = {
                    if (game.mountStatus != MountStatus.MOUNTED) {
                        showUnmountedLaunchDialog = true
                    } else {
                        executeLaunch()
                    }
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp),
                contentPadding = PaddingValues(horizontal = 12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.app_info_btn_launch),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1
                )
            }

            OutlinedButton(
                onClick = {
                    try {
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", game.packageName, null)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                    } catch (e: Exception) {
                        Toast.makeText(context, context.getString(R.string.app_detail_cannot_open_settings), Toast.LENGTH_SHORT).show()
                    }
                },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp),
                contentPadding = PaddingValues(horizontal = 12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Tune,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.app_info_btn_system_settings),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Reconcile Permissions Button (especially useful for modded APKs or UID changes)
        OutlinedButton(
            onClick = {
                onReconcilePermissions?.invoke()
            },
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            contentPadding = PaddingValues(horizontal = 14.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.btn_reconcile_permissions),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary
            )
        }

        // ── Section 1: Identitas Paket & Versi ──
        InfoSectionCard(
            title = stringResource(R.string.app_info_section_identity),
            icon = Icons.Default.Android
        ) {
            InfoRowItem(
                label = stringResource(R.string.app_info_pkg_name),
                value = game.packageName,
                isCopyable = true,
                onCopy = { copyToClipboard("Package Name", game.packageName) }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
            val verCode = packageInfo?.let { PackageInfoCompat.getLongVersionCode(it) }?.toString() ?: "-"
            InfoRowItem(
                label = stringResource(R.string.app_info_version),
                value = "${packageInfo?.versionName ?: "-"} (Build $verCode)"
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
            InfoRowItem(
                label = stringResource(R.string.app_info_sdk_levels),
                value = "$targetSdkStr / $minSdkStr"
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
            InfoRowItem(
                label = stringResource(R.string.app_info_installer),
                value = installerPackage
            )
        }

        // ── Section 2: Lingkungan Runtime & Keamanan ──
        InfoSectionCard(
            title = stringResource(R.string.app_info_section_runtime),
            icon = Icons.Default.Lock
        ) {
            InfoRowItem(
                label = stringResource(R.string.app_info_uid_gid),
                value = uidStr
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
            InfoRowItem(
                label = stringResource(R.string.app_info_install_time),
                value = installTimeStr
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
            InfoRowItem(
                label = stringResource(R.string.app_info_update_time),
                value = updateTimeStr
            )
        }

        // ── Section 3: Jalur Berkas & Penyimpanan ──
        InfoSectionCard(
            title = stringResource(R.string.app_info_section_storage),
            icon = Icons.Default.Folder
        ) {
            InfoRowItem(
                label = stringResource(R.string.app_info_apk_path),
                value = apkPath,
                isCopyable = true,
                onCopy = { copyToClipboard("APK Path", apkPath) }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
            InfoRowItem(
                label = stringResource(R.string.app_info_lib_path),
                value = nativeLibDir,
                isCopyable = true,
                onCopy = { copyToClipboard("Lib Path", nativeLibDir) }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
            val internalData = "/data/data/${game.packageName}"
            InfoRowItem(
                label = stringResource(R.string.app_info_internal_data),
                value = internalData,
                isCopyable = true,
                onCopy = { copyToClipboard("Internal Data Path", internalData) }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
            val extData = "/storage/emulated/0/Android/data/${game.packageName}"
            InfoRowItem(
                label = stringResource(R.string.app_info_external_data),
                value = extData,
                isCopyable = true,
                onCopy = { copyToClipboard("External Data Path", extData) }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
            val extObb = "/storage/emulated/0/Android/obb/${game.packageName}"
            InfoRowItem(
                label = stringResource(R.string.app_info_external_obb),
                value = extObb,
                isCopyable = true,
                onCopy = { copyToClipboard("External OBB Path", extObb) }
            )
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun InfoSectionCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            content()
        }
    }
}

@Composable
private fun InfoRowItem(
    label: String,
    value: String,
    isCopyable: Boolean = false,
    onCopy: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (isCopyable && onCopy != null) Modifier.clickable { onCopy() }
                else Modifier
            )
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (isCopyable) {
            Spacer(modifier = Modifier.width(8.dp))
            IconButton(
                onClick = { onCopy?.invoke() },
                modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = stringResource(R.string.common_copy),
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@Composable
private fun MovingProgressStepContent(
    isMoving: Boolean,
    moveMessage: String?,
    totalBytes: Long,
    onCancel: () -> Unit
) {
    var currentStep by remember { mutableStateOf(0) }
    val progress by animateFloatAsState(
        targetValue = when {
            !isMoving && moveMessage == "SUCCESS" -> 1.0f
            isMoving -> 0.68f
            else -> 0.0f
        },
        label = "moveProgress",
        animationSpec = androidx.compose.animation.core.tween(800)
    )

    LaunchedEffect(isMoving, moveMessage) {
        if (isMoving) {
            currentStep = 0
            kotlinx.coroutines.delay(300)
            currentStep = 1
        } else if (moveMessage == "SUCCESS") {
            currentStep = 4
        }
    }

    val steps = listOf(
        stringResource(R.string.manage_step_preparing),
        stringResource(R.string.manage_step_copying),
        stringResource(R.string.manage_step_verifying),
        stringResource(R.string.manage_step_mounting),
        stringResource(R.string.manage_step_finishing)
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.manage_moving_title),
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            ),
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = stringResource(R.string.manage_moving_subtitle),
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(20.dp))

        // Circular progress donut
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(110.dp)
        ) {
            CircularProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxSize(),
                strokeWidth = 10.dp,
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "${(progress * 100).toInt()}%",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (isMoving) {
                    Text(
                        text = stringResource(R.string.manage_moving_copying),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // 5-stage vertical stepper
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            steps.forEachIndexed { idx, stepName ->
                val isDone = idx < currentStep || (!isMoving && moveMessage == "SUCCESS")
                val isActive = idx == currentStep && isMoving

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .background(
                                color = when {
                                    isDone -> CyberEmerald
                                    isActive -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.surfaceVariant
                                },
                                shape = RoundedCornerShape(10.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isDone) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(12.dp)
                            )
                        } else {
                            Text(
                                text = (idx + 1).toString(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = if (isActive) MaterialTheme.colorScheme.onPrimary
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Text(
                        text = stepName,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 11.5.sp,
                            fontWeight = if (isActive || isDone) FontWeight.SemiBold else FontWeight.Normal
                        ),
                        color = when {
                            isDone -> CyberEmerald
                            isActive -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun MoveSuccessStepContent(
    movedPoints: List<MountPointConfig>,
    totalBytes: Long,
    onDone: () -> Unit,
    onViewDetail: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .background(CyberEmerald, shape = RoundedCornerShape(32.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(38.dp)
            )
        }

        Text(
            text = stringResource(R.string.manage_success_title),
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            ),
            color = MaterialTheme.colorScheme.onSurface
        )

        Text(
            text = stringResource(R.string.manage_success_subtitle, movedPoints.size),
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        Button(
            onClick = onDone,
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
        ) {
            Text(
                text = stringResource(R.string.manage_btn_done),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
            )
        }
    }
}
/**
 * Custom 3.5" Floppy/Hard Disk Icon for internal disk graphic.
 */
@Composable
fun FloppyDiskIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        // Outer disk body
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.08f, h * 0.08f),
            size = Size(w * 0.84f, h * 0.84f),
            cornerRadius = CornerRadius(w * 0.16f, h * 0.16f)
        )
        // Top slider / label slot (white cutout)
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(w * 0.24f, h * 0.16f),
            size = Size(w * 0.52f, h * 0.28f),
            cornerRadius = CornerRadius(w * 0.05f, h * 0.05f)
        )
        // Center hub (white cutout circle)
        drawCircle(
            color = Color.White,
            radius = w * 0.15f,
            center = Offset(w * 0.5f, h * 0.65f)
        )
        // Center dot (tint)
        drawCircle(
            color = tint,
            radius = w * 0.06f,
            center = Offset(w * 0.5f, h * 0.65f)
        )
    }
}

/**
 * Concentric Pie / Donut Storage Telemetry Chart:
 * - Outer Ring: 7 slices for components (Dex, Lib, Data, Cache, Ext 1, Ext 2, Apk) with slice percentage labels
 * - Inner Circle: Solid Internal vs External representation with dashed dividing line and percentage labels
 */
@Composable
internal fun ConcentricStorageChart(
    breakdown: AppStorageBreakdown,
    slices: List<ChartSlice>? = null,
    isUsb: Boolean = false,
    externalTitle: String? = null,
    centerPrimaryText: String? = null,
    centerSubText: String? = null,
    modifier: Modifier = Modifier
) {
    val totalBytes = breakdown.totalBytes

    val activeSlices = remember(breakdown, slices, isUsb) {
        slices ?: listOfNotNull(
            if (!breakdown.isApkMounted && breakdown.apkBytes > 0) ChartSlice("Apk", "APK", breakdown.apkBytes, Color(0xFFE91E63)) else null,
            if (!breakdown.isLibMounted && breakdown.libBytes > 0) ChartSlice("Lib", "Lib", breakdown.libBytes, Color(0xFFFB8C00)) else null,
            if (!breakdown.isApkMounted && breakdown.dexBytes > 0) ChartSlice("Dex", "Dex", breakdown.dexBytes, Color(0xFFAB47BC)) else null,
            if (!breakdown.isPrivateMounted && breakdown.dataBytes > 0) ChartSlice("Data", "Data", breakdown.dataBytes, Color(0xFF00ACC1)) else null,
            if (!breakdown.isCacheMounted && breakdown.cacheBytes > 0) ChartSlice("Cache", "Cache", breakdown.cacheBytes, Color(0xFFE57373)) else null,
            if (breakdown.physicalExt1Bytes > 0) ChartSlice("Ext1", "Shared", breakdown.physicalExt1Bytes, Color(0xFF3149FF)) else null,
            if (breakdown.ext2Bytes > 0) ChartSlice("Ext2", if (isUsb) "USB" else "MicroSD", breakdown.ext2Bytes, if (isUsb) Color(0xFF00ACC1) else Color(0xFF43A047)) else null,
            if (breakdown.customBytes > 0) ChartSlice("Custom", "Custom", breakdown.customBytes, Color(0xFF00BFA5)) else null
        )
    }

    val internalColor = Color(0xFFDF4006)
    val extColor = if (isUsb) Color(0xFF00ACC1) else Color(0xFF3BA71A)
    val neutralTrack = MaterialTheme.colorScheme.surfaceVariant

    val density = LocalDensity.current
    val textPaint = remember(density) {
        android.graphics.Paint().apply {
            color = android.graphics.Color.WHITE
            textSize = with(density) { 9.5.dp.toPx() }
            textAlign = android.graphics.Paint.Align.CENTER
            isFakeBoldText = true
            isAntiAlias = true
        }
    }

    val centerTextPaint = remember(density) {
        android.graphics.Paint().apply {
            color = android.graphics.Color.WHITE
            textSize = with(density) { 9.5.dp.toPx() }
            textAlign = android.graphics.Paint.Align.CENTER
            isFakeBoldText = true
            isAntiAlias = true
        }
    }

    val dashPaint = remember(density) {
        android.graphics.Paint().apply {
            color = android.graphics.Color.argb(180, 255, 255, 255)
            strokeWidth = with(density) { 1.4.dp.toPx() }
            pathEffect = android.graphics.DashPathEffect(floatArrayOf(5f, 4f), 0f)
            style = android.graphics.Paint.Style.STROKE
            isAntiAlias = true
        }
    }

    Canvas(modifier = modifier) {
        val diameter = size.minDimension
        val center = Offset(size.width / 2f, size.height / 2f)

        val outerRadius = diameter * 0.48f
        val innerRadius = diameter * 0.34f
        val strokeWidth = outerRadius - innerRadius
        val ringCenterRadius = (outerRadius + innerRadius) / 2f

        if (totalBytes <= 0L) {
            drawCircle(
                color = neutralTrack.copy(alpha = 0.35f),
                radius = ringCenterRadius,
                center = center,
                style = Stroke(width = strokeWidth)
            )
            val emptyMainPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.argb(140, 160, 175, 190)
                textSize = with(density) { 15.sp.toPx() }
                textAlign = android.graphics.Paint.Align.CENTER
                isFakeBoldText = true
                isAntiAlias = true
            }
            val emptySubPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.argb(100, 150, 165, 180)
                textSize = with(density) { 9.sp.toPx() }
                textAlign = android.graphics.Paint.Align.CENTER
                isAntiAlias = true
            }
            val textCenterY = center.y - (with(density) { 3.dp.toPx() })
            drawContext.canvas.nativeCanvas.drawText(
                centerPrimaryText ?: "0%",
                center.x,
                textCenterY + (emptyMainPaint.textSize / 3f),
                emptyMainPaint
            )
            drawContext.canvas.nativeCanvas.drawText(
                centerSubText ?: "0.0 B",
                center.x,
                textCenterY + (emptyMainPaint.textSize / 3f) + (with(density) { 13.dp.toPx() }),
                emptySubPaint
            )
            return@Canvas
        }

        // 1. Draw Clean Outer Donut Ring with Background Track
        drawCircle(
            color = neutralTrack.copy(alpha = 0.35f),
            radius = ringCenterRadius,
            center = center,
            style = Stroke(width = strokeWidth)
        )

        var currentAngle = -90f
        activeSlices.forEach { slice ->
            if (slice.bytes > 0) {
                val fraction = slice.bytes.toDouble() / totalBytes.toDouble()
                val sweep = (fraction * 360f).toFloat()

                drawArc(
                    color = slice.color,
                    startAngle = currentAngle,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(center.x - ringCenterRadius, center.y - ringCenterRadius),
                    size = Size(ringCenterRadius * 2f, ringCenterRadius * 2f),
                    style = Stroke(width = strokeWidth)
                )

                currentAngle += sweep
            }
        }

        // 2. Hollow Center with High-Contrast Primary Stat & Subtitle (No overlapping discs)
        val extPct = breakdown.externalPercent
        val internalPct = breakdown.internalPercent

        val primaryText = centerPrimaryText ?: when {
            extPct >= 100 -> "100%"
            internalPct >= 100 -> "100%"
            else -> "$extPct%"
        }
        val subText = centerSubText ?: when {
            extPct >= 100 -> externalTitle ?: if (isUsb) "USB" else "MicroSD"
            internalPct >= 100 -> "Internal"
            else -> "Offloaded"
        }
        val primaryColor = when {
            centerPrimaryText != null -> extColor
            extPct >= 100 -> extColor
            internalPct >= 100 -> internalColor
            else -> extColor
        }

        val mainTextPaint = android.graphics.Paint().apply {
            color = primaryColor.toArgb()
            textSize = with(density) { 15.sp.toPx() }
            textAlign = android.graphics.Paint.Align.CENTER
            isFakeBoldText = true
            isAntiAlias = true
        }
        val subTextPaint = android.graphics.Paint().apply {
            color = android.graphics.Color.argb(170, 150, 165, 180)
            textSize = with(density) { 9.sp.toPx() }
            textAlign = android.graphics.Paint.Align.CENTER
            isAntiAlias = true
        }

        val textCenterY = center.y - (with(density) { 3.dp.toPx() })
        drawContext.canvas.nativeCanvas.drawText(
            primaryText,
            center.x,
            textCenterY + (mainTextPaint.textSize / 3f),
            mainTextPaint
        )
        drawContext.canvas.nativeCanvas.drawText(
            subText,
            center.x,
            textCenterY + (mainTextPaint.textSize / 3f) + (with(density) { 13.dp.toPx() }),
            subTextPaint
        )
    }
}

@Composable
private fun BreakdownRow(
    label: String,
    labelColor: Color,
    subLabel: String? = null,
    sizeText: String,
    bytes: Long = 0L,
    isDisk: Boolean = false,
    vectorIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    customIconTint: Color = Color.Unspecified,
    statusBadge: String? = null
) {
    val hasData = bytes > 0L
    val contentAlpha = if (hasData) 1.0f else 0.42f

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 12.sp,
                        fontWeight = if (hasData) FontWeight.SemiBold else FontWeight.Normal
                    ),
                    color = labelColor.copy(alpha = contentAlpha)
                )
                if (statusBadge != null) {
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = CyberEmerald.copy(alpha = 0.15f),
                        border = BorderStroke(0.5.dp, CyberEmerald.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = statusBadge,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = CyberEmerald,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }
            }
            if (!subLabel.isNullOrBlank()) {
                Text(
                    text = subLabel,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 9.5.sp,
                        lineHeight = 12.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (hasData) 0.65f else 0.35f)
                )
            }
        }
        Text(
            text = sizeText,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 12.sp,
                fontWeight = if (hasData) FontWeight.Bold else FontWeight.Normal
            ),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
            modifier = Modifier.padding(end = 10.dp)
        )
        if (isDisk) {
            FloppyDiskIcon(
                tint = customIconTint.copy(alpha = contentAlpha),
                modifier = Modifier.size(15.dp)
            )
        } else if (vectorIcon != null) {
            Icon(
                imageVector = vectorIcon,
                contentDescription = null,
                tint = customIconTint.copy(alpha = contentAlpha),
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

internal data class ChartSlice(
    val name: String,
    val label: String = name,
    val bytes: Long,
    val color: Color
)
