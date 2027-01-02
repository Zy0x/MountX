package app.mountx.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.net.Uri
import android.content.Intent
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import app.mountx.R
import app.mountx.ui.components.CompactScreenHeader
import app.mountx.ui.components.ConfirmDialog
import app.mountx.ui.components.SectionHeader
import app.mountx.ui.components.UpdateOverlayDialog
import app.mountx.ui.theme.CyberEmerald
import app.mountx.ui.theme.ForestGreenLight
import app.mountx.ui.theme.MountXDisplayScale
import app.mountx.ui.theme.NeonCrimson
import app.mountx.ui.theme.TerracottaRedLight
import app.mountx.ui.theme.adaptiveCrimson
import app.mountx.ui.theme.adaptiveEmerald
import app.mountx.util.PermissionManager
import app.mountx.util.ThemeMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateToAbout: () -> Unit,
    onNavigateToBackup: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val themeMode by viewModel.themeMode.collectAsState()
    val language by viewModel.language.collectAsState()
    val autoMount by viewModel.autoMountOnBoot.collectAsState()
    val autoCheckUpdate by viewModel.autoCheckUpdate.collectAsState()
    val isCheckingUpdate by viewModel.isCheckingUpdate.collectAsState()
    val updateCheckResult by viewModel.updateCheckResult.collectAsState()
    val updateCheckMessage by viewModel.updateCheckMessage.collectAsState()

    val isExporting by viewModel.isExporting.collectAsState()
    val isImporting by viewModel.isImporting.collectAsState()
    val portabilityMessage by viewModel.portabilityMessage.collectAsState()
    val pendingImportSummary by viewModel.pendingImportSummary.collectAsState()

    var showResetDialog by remember { mutableStateOf(false) }
    var showEmergencyPanicDialog by remember { mutableStateOf(false) }
    var showPermissionSheet by remember { mutableStateOf(false) }
    val isExecutingRescue by viewModel.isExecutingRescue.collectAsState()
    val rescueMessage by viewModel.rescueMessage.collectAsState()

    val exportSnapshotLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        uri?.let { viewModel.exportFullSnapshot(it) }
    }

    val importSnapshotLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let { viewModel.validateAndPrepareImport(it) }
    }

    var permState by remember {
        mutableStateOf(PermissionManager.checkAllPermissions(context))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permState = PermissionManager.checkAllPermissions(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    Scaffold(
        topBar = {
            CompactScreenHeader(
                title = stringResource(R.string.settings_title),
                actions = {
                    IconButton(
                        onClick = onNavigateToAbout,
                        modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp)
                    ) {
                        Icon(
                            Icons.Default.Info,
                            contentDescription = stringResource(R.string.about_title),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            )
        },
        snackbarHost = {
            val messageToShow = rescueMessage ?: portabilityMessage?.let { msg ->
                when {
                    msg == "SNAPSHOT_EXPORT_OK" -> stringResource(R.string.settings_portability_export_success)
                    msg.startsWith("SNAPSHOT_IMPORT_OK:") -> {
                        val count = msg.substringAfter("SNAPSHOT_IMPORT_OK:").toIntOrNull() ?: 0
                        stringResource(R.string.settings_portability_import_success, count)
                    }
                    else -> msg
                }
            } ?: updateCheckMessage
            if (messageToShow != null) {
                Snackbar(
                    action = {
                        TextButton(onClick = {
                            viewModel.clearRescueMessage()
                            viewModel.clearPortabilityMessage()
                            viewModel.clearUpdateCheckMessage()
                        }) {
                            Text(stringResource(R.string.common_ok), color = MaterialTheme.colorScheme.primary)
                        }
                    },
                    modifier = Modifier.padding(14.dp)
                ) {
                    Text(messageToShow)
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
        modifier = modifier
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .wrapContentWidth(Alignment.CenterHorizontally)
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 2.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Appearance
            item {
                SectionHeader(title = stringResource(R.string.settings_appearance))
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = stringResource(R.string.settings_theme),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        val themeOptions = listOf(
                            ThemeMode.LIGHT to stringResource(R.string.settings_theme_light),
                            ThemeMode.DARK to stringResource(R.string.settings_theme_dark),
                            ThemeMode.SYSTEM to stringResource(R.string.settings_theme_system)
                        )
                        SettingsSegmentedGroup(
                            options = themeOptions,
                            selectedValue = themeMode,
                            onSelect = { viewModel.setThemeMode(it) },
                            minPillWidthDp = 84f
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        val displayScaleMode by MountXDisplayScale.modeFlow.collectAsState()
                        Text(
                            text = stringResource(R.string.settings_display_scale),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.settings_display_scale_desc),
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        val scaleOptions = listOf(
                            MountXDisplayScale.MODE_STABILIZED to stringResource(R.string.settings_display_scale_stabilized),
                            MountXDisplayScale.MODE_COMPACT to stringResource(R.string.settings_display_scale_compact),
                            MountXDisplayScale.MODE_LARGE to stringResource(R.string.settings_display_scale_large),
                            MountXDisplayScale.MODE_SYSTEM to stringResource(R.string.settings_display_scale_system)
                        )
                        SettingsSegmentedGroup(
                            options = scaleOptions,
                            selectedValue = displayScaleMode,
                            onSelect = { MountXDisplayScale.setMode(context, it) },
                            minPillWidthDp = 68f
                        )
                    }
                }
            }

            // Language
            item {
                SectionHeader(title = stringResource(R.string.settings_language))
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        val languageOptions = listOf(
                            "en" to stringResource(R.string.settings_language_en),
                            "id" to stringResource(R.string.settings_language_id),
                            "zh-CN" to stringResource(R.string.settings_language_zh)
                        )
                        SettingsSegmentedGroup(
                            options = languageOptions,
                            selectedValue = language,
                            onSelect = { viewModel.setLanguage(it) },
                            minPillWidthDp = 98f
                        )
                    }
                }
            }

            // Behavior
            item {
                SectionHeader(title = stringResource(R.string.settings_behavior))
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_auto_mount),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.settings_auto_mount_desc),
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                            )
                        }
                        Switch(
                            checked = autoMount,
                            onCheckedChange = { viewModel.setAutoMountOnBoot(it) }
                        )
                    }
                }
            }

            // Software Updates
            item {
                SectionHeader(title = stringResource(R.string.settings_updates_section))
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = stringResource(R.string.settings_auto_check_update_title),
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.settings_auto_check_update_desc),
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                )
                            }
                            Switch(
                                checked = autoCheckUpdate,
                                onCheckedChange = { viewModel.setAutoCheckUpdate(it) }
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                        Spacer(modifier = Modifier.height(10.dp))

                        val infiniteTransition = rememberInfiniteTransition(label = "settings_spin")
                        val spinAngle by infiniteTransition.animateFloat(
                            initialValue = 0f,
                            targetValue = 360f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(750, easing = LinearEasing),
                                repeatMode = RepeatMode.Restart
                            ),
                            label = "settings_spin_angle"
                        )

                        OutlinedButton(
                            onClick = { viewModel.checkForUpdateNow() },
                            enabled = !isCheckingUpdate,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(16.dp)
                                    .graphicsLayer {
                                        if (isCheckingUpdate) rotationZ = spinAngle
                                    }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isCheckingUpdate) stringResource(R.string.settings_update_checking) else stringResource(R.string.settings_check_update_btn),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Permissions & System Access Section
            item {
                SectionHeader(title = stringResource(R.string.settings_permissions_title))
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(
                        1.dp,
                        if (permState.areAllGranted) adaptiveEmerald().copy(alpha = 0.4f) else MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showPermissionSheet = true }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = stringResource(R.string.settings_permissions_title),
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (permState.areAllGranted) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = adaptiveEmerald().copy(alpha = 0.15f)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.status_active),
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = adaptiveEmerald(),
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (permState.areAllGranted) {
                                    stringResource(R.string.settings_permissions_all_granted_desc)
                                } else {
                                    stringResource(R.string.settings_permissions_desc)
                                },
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                color = if (permState.areAllGranted) {
                                    adaptiveEmerald().copy(alpha = 0.85f)
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                }
                            )
                        }
                        if (permState.areAllGranted) {
                            Surface(
                                shape = androidx.compose.foundation.shape.CircleShape,
                                color = adaptiveEmerald().copy(alpha = 0.15f),
                                modifier = Modifier.size(28.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = stringResource(R.string.settings_permissions_all_granted),
                                        tint = adaptiveEmerald(),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        } else {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // ── Configuration Portability Section ──
            item {
                SectionHeader(title = stringResource(R.string.settings_portability_title))
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_portability_desc),
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val timestamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())
                                    exportSnapshotLauncher.launch("mountx_backup_$timestamp.json")
                                },
                                enabled = !isExporting && !isImporting,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.FileDownload,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        stringResource(R.string.settings_portability_export),
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    )
                                }
                            }

                            Button(
                                onClick = {
                                    importSnapshotLauncher.launch(arrayOf("application/json"))
                                },
                                enabled = !isExporting && !isImporting,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.FileUpload,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp),
                                        tint = Color.White
                                    )
                                    Text(
                                        stringResource(R.string.settings_portability_import),
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    )
                                }
                            }
                        }

                        FilledTonalButton(
                            onClick = onNavigateToBackup,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.rom_migration_title),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                    }
                }
            }

            // Emergency Rescue Section
            item {
                SectionHeader(title = stringResource(R.string.settings_emergency_title))
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, adaptiveCrimson().copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_emergency_desc),
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        val adaptive = app.mountx.ui.theme.LocalMountXAdaptive.current
                        if (adaptive.stackActionButtons) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { viewModel.generateRescueScript() },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        stringResource(R.string.settings_emergency_generate_script),
                                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
                                        maxLines = 2,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                }
                                Button(
                                    onClick = { showEmergencyPanicDialog = true },
                                    enabled = !isExecutingRescue,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = adaptiveCrimson()),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        stringResource(R.string.settings_emergency_panic_confirm_title),
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        ),
                                        maxLines = 2,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { viewModel.generateRescueScript() },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        stringResource(R.string.settings_emergency_generate_script),
                                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                                        maxLines = 2,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                }

                                Button(
                                    onClick = { showEmergencyPanicDialog = true },
                                    enabled = !isExecutingRescue,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = adaptiveCrimson()),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        stringResource(R.string.settings_emergency_panic_confirm_title),
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        ),
                                        maxLines = 2,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Advanced / Reset
            item {
                SectionHeader(title = stringResource(R.string.settings_advanced))
                OutlinedButton(
                    onClick = { showResetDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
                ) {
                    Text(
                        stringResource(R.string.settings_reset),
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }

    if (showResetDialog) {
        ConfirmDialog(
            title = stringResource(R.string.settings_reset),
            message = stringResource(R.string.settings_reset_confirm),
            isDestructive = true,
            confirmText = stringResource(R.string.common_confirm),
            onConfirm = {
                viewModel.resetSettings()
                showResetDialog = false
            },
            onDismiss = { showResetDialog = false }
        )
    }

    if (showEmergencyPanicDialog) {
        ConfirmDialog(
            title = stringResource(R.string.settings_emergency_panic_confirm_title),
            message = stringResource(R.string.settings_emergency_panic_confirm_msg),
            isDestructive = true,
            confirmText = stringResource(R.string.common_confirm),
            onConfirm = {
                viewModel.executeEmergencyReset()
                showEmergencyPanicDialog = false
            },
            onDismiss = { showEmergencyPanicDialog = false }
        )
    }

    if (showPermissionSheet) {
        app.mountx.ui.components.PermissionOnboardingSheet(
            onDismiss = { showPermissionSheet = false }
        )
    }

    pendingImportSummary?.let { summary ->
        AlertDialog(
            onDismissRequest = { viewModel.clearPendingImport() },
            title = {
                Text(
                    text = stringResource(R.string.settings_portability_import_dialog_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.settings_portability_import_dialog_msg, summary.appCount, summary.deviceModel),
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (summary.appNames.isNotEmpty()) {
                        val preview = summary.appNames.take(5).joinToString(", ") + if (summary.appNames.size > 5) "..." else ""
                        Text(
                            text = stringResource(R.string.settings_portability_import_apps_preview, preview),
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    // Option 1: Merge
                    Card(
                        onClick = { viewModel.executeImport(ImportMode.MERGE) },
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.settings_portability_merge_btn),
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = stringResource(R.string.settings_portability_merge_desc),
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Option 2: Replace All
                    Card(
                        onClick = { viewModel.executeImport(ImportMode.REPLACE_ALL) },
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                        border = BorderStroke(1.dp, adaptiveCrimson().copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.settings_portability_replace_btn),
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                                color = adaptiveCrimson()
                            )
                            Text(
                                text = stringResource(R.string.settings_portability_replace_desc),
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { viewModel.clearPendingImport() }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    val isInstallingUpdate by viewModel.isInstallingUpdate.collectAsState()
    val updateInstallStatus by viewModel.updateInstallStatus.collectAsState()

    updateCheckResult?.let { updateInfo ->
        UpdateOverlayDialog(
            updateInfo = updateInfo,
            isUpdating = isInstallingUpdate,
            updateStatusText = updateInstallStatus,
            onOpenReleasePage = {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(updateInfo.downloadUrl))
                context.startActivity(intent)
                viewModel.clearUpdateCheckResult()
            },
            onDismiss = { viewModel.clearUpdateCheckResult() },
            onDownload = {
                viewModel.downloadAndInstallUpdateNow(updateInfo) { fallbackUrl ->
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUrl))
                    context.startActivity(intent)
                }
            }
        )
    }
}

internal enum class SegmentedLayoutMode {
    SINGLE_ROW,
    TWO_BY_TWO,
    STACKED_COLUMN
}

internal fun resolveSegmentedLayoutMode(
    maxWidthDp: Float,
    itemCount: Int,
    fontScale: Float,
    minPillWidthDp: Float,
    spacingDp: Float = 6f
): SegmentedLayoutMode {
    if (itemCount <= 1) return SegmentedLayoutMode.SINGLE_ROW
    val effectiveScale = fontScale.coerceAtLeast(1f)
    val requiredWidth = minPillWidthDp * effectiveScale
    val singleRowPillWidth = (maxWidthDp - spacingDp * (itemCount - 1)) / itemCount
    if (singleRowPillWidth >= requiredWidth) {
        return SegmentedLayoutMode.SINGLE_ROW
    }
    if (itemCount == 4) {
        val twoColPillWidth = (maxWidthDp - spacingDp) / 2f
        if (twoColPillWidth >= requiredWidth) {
            return SegmentedLayoutMode.TWO_BY_TWO
        }
    }
    return SegmentedLayoutMode.STACKED_COLUMN
}

@Composable
private fun <T> SettingsSegmentedGroup(
    options: List<Pair<T, String>>,
    selectedValue: T,
    onSelect: (T) -> Unit,
    minPillWidthDp: Float,
    modifier: Modifier = Modifier
) {
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val layoutMode = resolveSegmentedLayoutMode(
            maxWidthDp = maxWidth.value,
            itemCount = options.size,
            fontScale = fontScale,
            minPillWidthDp = minPillWidthDp
        )
        when (layoutMode) {
            SegmentedLayoutMode.SINGLE_ROW -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    options.forEach { (value, label) ->
                        SettingsSegmentedPill(
                            selected = selectedValue == value,
                            onClick = { onSelect(value) },
                            text = label,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .heightIn(min = 44.dp)
                        )
                    }
                }
            }
            SegmentedLayoutMode.TWO_BY_TWO -> {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    options.chunked(2).forEach { rowItems ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            rowItems.forEach { (value, label) ->
                                SettingsSegmentedPill(
                                    selected = selectedValue == value,
                                    onClick = { onSelect(value) },
                                    text = label,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .heightIn(min = 44.dp)
                                )
                            }
                            if (rowItems.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
            SegmentedLayoutMode.STACKED_COLUMN -> {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    options.forEach { (value, label) ->
                        SettingsSegmentedPill(
                            selected = selectedValue == value,
                            onClick = { onSelect(value) },
                            text = label,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSegmentedPill(
    selected: Boolean,
    onClick: () -> Unit,
    text: String,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val activeColor = MaterialTheme.colorScheme.primary
    val containerColor = if (selected) activeColor.copy(alpha = if (isDark) 0.22f else 0.14f) else Color.Transparent
    val borderColor = if (selected) activeColor else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
    val contentColor = if (selected) activeColor else MaterialTheme.colorScheme.onSurface

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier.semantics {
            this.selected = selected
            this.role = Role.RadioButton
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .padding(horizontal = 6.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                fontSize = 11.5.sp,
                lineHeight = 14.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = contentColor,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
