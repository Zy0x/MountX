package app.mountx

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import app.mountx.data.model.AppStatus
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import app.mountx.data.model.FilesystemType
import app.mountx.data.model.GameEntry
import app.mountx.data.model.MountMode
import app.mountx.data.model.MountStatus
import app.mountx.data.model.RootSolution
import app.mountx.data.model.StorageInfo
import app.mountx.data.model.UpdateInfo
import app.mountx.service.MountNotificationManager
import app.mountx.service.SystemSyncMonitor
import app.mountx.ui.components.ModernNavigationBar
import app.mountx.ui.components.UpdateOverlayDialog
import app.mountx.ui.dashboard.DashboardContent
import app.mountx.ui.apps.GamesContent
import app.mountx.ui.navigation.NavGraph
import app.mountx.ui.navigation.Screen
import app.mountx.ui.storage.StorageContent
import app.mountx.ui.theme.MountXTheme
import app.mountx.util.AppPreferences
import app.mountx.util.ThemeMode
import app.mountx.util.UpdateChecker
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var appPreferences: AppPreferences

    @Inject
    lateinit var systemSyncMonitor: SystemSyncMonitor

    @Inject
    lateinit var updateChecker: UpdateChecker

    @Inject
    lateinit var mountNotificationManager: MountNotificationManager

    @Inject
    lateinit var storageRepository: app.mountx.data.repository.StorageRepository

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    private var hasCompletedInitialResume = false
    private var systemLocaleState by mutableStateOf<app.mountx.util.AppLocaleHelper.SystemAppLocaleState>(
        app.mountx.util.AppLocaleHelper.SystemAppLocaleState.Unavailable
    )

    override fun onResume() {
        super.onResume()
        val latestLocaleState = app.mountx.util.AppLocaleHelper.readSystemAppLocaleState(this)
        if (latestLocaleState != systemLocaleState) {
            systemLocaleState = latestLocaleState
        }
        if (!hasCompletedInitialResume) {
            hasCompletedInitialResume = true
            return
        }
        // When app returns to foreground from root manager, settings, or external dialog,
        // trigger global synchronization so root elevation and storages refresh immediately
        systemSyncMonitor.notifyRefreshAll()
    }

    override fun onDestroy() {
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        systemSyncMonitor.startMonitoring()

        // Ask for notification permission on Android 13+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        handleShortcutIntent(intent)
        systemLocaleState = app.mountx.util.AppLocaleHelper.readSystemAppLocaleState(this)

        setContent {
            val themeMode by appPreferences.themeMode.collectAsState(initial = app.mountx.util.ThemeMode.SYSTEM)
            val initialCacheLang = remember { app.mountx.util.AppLocaleHelper.readCachedLanguage(this@MainActivity) }
            val initialCacheSynced = remember { app.mountx.util.AppLocaleHelper.readCachedSystemLocaleSynced(this@MainActivity) }
            val initialResolution = remember {
                app.mountx.util.AppLocaleHelper.resolveStartupLocale(
                    systemState = systemLocaleState,
                    storedLanguage = initialCacheLang,
                    systemLocaleSynced = initialCacheSynced,
                    deviceSystemLanguage = app.mountx.util.AppLocaleHelper.readDeviceSystemLanguage()
                )
            }
            var pendingOverrideLanguage by remember {
                mutableStateOf(
                    if (initialResolution.shouldPersistLanguage || initialResolution.shouldPersistSystemLocaleSynced) {
                        initialResolution.effectiveLanguage
                    } else {
                        null
                    }
                )
            }
            val storedLanguage by appPreferences.language.collectAsState(initial = initialResolution.effectiveLanguage)
            val language = pendingOverrideLanguage ?: storedLanguage

            androidx.compose.runtime.LaunchedEffect(systemLocaleState) {
                val currentState = systemLocaleState
                try {
                    val currentStored = appPreferences.language.first()
                    val currentSynced = appPreferences.systemLocaleSynced.first()
                    val liveDeviceLang = app.mountx.util.AppLocaleHelper.readDeviceSystemLanguage()
                    val resolution = app.mountx.util.AppLocaleHelper.resolveStartupLocale(
                        systemState = currentState,
                        storedLanguage = currentStored,
                        systemLocaleSynced = currentSynced,
                        deviceSystemLanguage = liveDeviceLang
                    )
                    if (resolution.shouldPersistLanguage || resolution.shouldPersistSystemLocaleSynced) {
                        pendingOverrideLanguage = resolution.effectiveLanguage
                        appPreferences.setLanguageWithSyncState(
                            lang = resolution.effectiveLanguage,
                            syncedToSystem = resolution.targetSystemLocaleSynced
                        )
                        if (resolution.shouldPersistLanguage) {
                            app.mountx.util.AppLocaleHelper.applyLocaleToContext(
                                this@MainActivity.applicationContext,
                                resolution.effectiveLanguage
                            )
                            mountNotificationManager.createNotificationChannels()
                            mountNotificationManager.syncActiveMountNotification()
                        }
                        androidx.compose.runtime.withFrameNanos { }
                    } else {
                        app.mountx.util.AppLocaleHelper.writeLocaleCache(
                            this@MainActivity,
                            resolution.effectiveLanguage,
                            resolution.targetSystemLocaleSynced
                        )
                    }
                } catch (_: Exception) {
                } finally {
                    pendingOverrideLanguage = null
                }
            }

            val baseConfig = androidx.compose.ui.platform.LocalConfiguration.current
            val localizedContext = remember(
                language,
                baseConfig.orientation,
                baseConfig.screenWidthDp,
                baseConfig.screenHeightDp,
                baseConfig.smallestScreenWidthDp,
                baseConfig.densityDpi,
                baseConfig.fontScale,
                baseConfig.uiMode,
                baseConfig.screenLayout
            ) {
                val config = app.mountx.util.AppLocaleHelper.applyLocaleToContext(
                    this@MainActivity,
                    language,
                    baseConfig
                )
                app.mountx.util.AppLocaleHelper.applyLocaleToContext(
                    this@MainActivity.applicationContext,
                    language
                )
                LocalizedActivityContext(this@MainActivity, config)
            }

            val darkTheme = when (themeMode) {
                app.mountx.util.ThemeMode.LIGHT -> false
                app.mountx.util.ThemeMode.DARK -> true
                app.mountx.util.ThemeMode.SYSTEM -> androidx.compose.foundation.isSystemInDarkTheme()
            }

            val view = androidx.compose.ui.platform.LocalView.current
            androidx.compose.runtime.DisposableEffect(darkTheme) {
                val window = this@MainActivity.window
                val insetsController = androidx.core.view.WindowCompat.getInsetsController(window, view)
                insetsController.isAppearanceLightStatusBars = !darkTheme
                insetsController.isAppearanceLightNavigationBars = !darkTheme
                onDispose {}
            }

            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalConfiguration provides localizedContext.resources.configuration,
                androidx.compose.ui.platform.LocalContext provides localizedContext
            ) {
                MountXTheme(themeMode = themeMode) {
                    var showPermissionSheet by remember {
                        val state = app.mountx.util.PermissionManager.checkAllPermissions(this@MainActivity)
                        mutableStateOf(!state.areEssentialGranted)
                    }

                    var availableUpdateInfo by remember { mutableStateOf<UpdateInfo?>(null) }

                    androidx.compose.runtime.LaunchedEffect(Unit) {
                        val autoCheck = appPreferences.autoCheckUpdate.first()
                        if (autoCheck) {
                            // Non-blocking jitter delay (1.5s) to ensure ultra-smooth cold launch
                            delay(1500)
                            val result = updateChecker.checkForUpdate(force = false)
                            if (result.isSuccess) {
                                val info = result.getOrNull()
                                if (info != null && info.isUpdateAvailable) {
                                    val lastDismissed = appPreferences.lastDismissedUpdateVersion.first()
                                    if (lastDismissed != info.latestVersion) {
                                        availableUpdateInfo = info
                                    }

                                    val lastNotified = appPreferences.lastNotifiedUpdateVersion.first()
                                    if (lastNotified != info.latestVersion) {
                                        mountNotificationManager.postUpdateAvailableNotification(info.latestVersion, info.downloadUrl)
                                        appPreferences.setLastNotifiedUpdateVersion(info.latestVersion)
                                    }
                                }
                            }
                        }
                    }

                    Surface(modifier = Modifier.fillMaxSize()) {
                        NavGraph()

                        if (showPermissionSheet) {
                            app.mountx.ui.components.PermissionOnboardingSheet(
                                onDismiss = {
                                    showPermissionSheet = false
                                    storageRepository.refreshStorage()
                                }
                            )
                        }

                        var isDownloadingUpdate by remember { mutableStateOf(false) }
                        var updateStatusText by remember { mutableStateOf<String?>(null) }

                        availableUpdateInfo?.let { updateInfo ->
                            UpdateOverlayDialog(
                                updateInfo = updateInfo,
                                isUpdating = isDownloadingUpdate,
                                updateStatusText = updateStatusText,
                                onOpenReleasePage = {
                                    val intent = android.content.Intent(
                                        android.content.Intent.ACTION_VIEW,
                                        android.net.Uri.parse(updateInfo.downloadUrl)
                                    )
                                    startActivity(intent)
                                    availableUpdateInfo = null
                                },
                                onDismiss = {
                                    if (!isDownloadingUpdate) {
                                        lifecycleScope.launch {
                                            appPreferences.setLastDismissedUpdateVersion(updateInfo.latestVersion)
                                        }
                                        availableUpdateInfo = null
                                        updateStatusText = null
                                    }
                                },
                                onDownload = {
                                    if (isDownloadingUpdate) return@UpdateOverlayDialog
                                    isDownloadingUpdate = true
                                    lifecycleScope.launch {
                                        val res = updateChecker.downloadAndInstallUpdate(this@MainActivity, updateInfo) { status ->
                                            updateStatusText = status
                                        }
                                        isDownloadingUpdate = false
                                        if (res.isSuccess) {
                                            updateStatusText = getString(R.string.update_install_success, updateInfo.latestVersion)
                                            android.widget.Toast.makeText(
                                                this@MainActivity,
                                                updateStatusText,
                                                android.widget.Toast.LENGTH_LONG
                                            ).show()
                                            availableUpdateInfo = null
                                        } else {
                                            val err = res.exceptionOrNull()?.message ?: "unknown error"
                                            android.widget.Toast.makeText(
                                                this@MainActivity,
                                                getString(R.string.update_install_failed_fallback, err),
                                                android.widget.Toast.LENGTH_LONG
                                            ).show()
                                            val intent = android.content.Intent(
                                                android.content.Intent.ACTION_VIEW,
                                                android.net.Uri.parse(updateInfo.downloadUrl)
                                            )
                                            startActivity(intent)
                                            availableUpdateInfo = null
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleShortcutIntent(intent)
    }

    private fun handleShortcutIntent(intent: android.content.Intent?) {
        when (intent?.action) {
            "app.mountx.ACTION_MOUNT_ALL" -> {
                app.mountx.service.MountService.startMountAll(this)
            }
            "app.mountx.ACTION_UNMOUNT_ALL" -> {
                app.mountx.service.MountService.startUnmountAll(this)
            }
        }
    }
}

private class LocalizedActivityContext(
    base: android.app.Activity,
    private val localizedConfig: android.content.res.Configuration
) : android.content.ContextWrapper(base) {
    private val localizedResources: android.content.res.Resources by lazy {
        base.createConfigurationContext(localizedConfig).resources
    }

    override fun getResources(): android.content.res.Resources = localizedResources
}

// ── Full App Compose Previews (Android Studio Design / Split View) ──

@Preview(
    name = "MountX - Full App (Dark Theme)",
    showBackground = true,
    showSystemUi = true,
    device = "spec:width=1080px,height=2400px,dpi=420",
    uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES
)
@Composable
private fun MainActivityFullAppPreviewDark() {
    MountXTheme(themeMode = app.mountx.util.ThemeMode.DARK) {
        FullAppPreviewLayout()
    }
}

@Preview(
    name = "MountX - Full App (Light Theme)",
    showBackground = true,
    showSystemUi = true,
    device = "spec:width=1080px,height=2400px,dpi=420",
    uiMode = android.content.res.Configuration.UI_MODE_NIGHT_NO
)
@Composable
private fun MainActivityFullAppPreviewLight() {
    MountXTheme(themeMode = app.mountx.util.ThemeMode.LIGHT) {
        FullAppPreviewLayout()
    }
}

@Composable
fun FullAppPreviewLayout(
    initialRoute: String = Screen.Dashboard.route
) {
    var currentRoute by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(initialRoute) }

    androidx.compose.material3.Scaffold(
        bottomBar = {
            app.mountx.ui.components.ModernNavigationBar(
                screens = Screen.bottomNavItems,
                currentRoute = currentRoute,
                onNavigate = { screen -> currentRoute = screen.route }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (currentRoute) {
                Screen.Dashboard.route -> {
                    app.mountx.ui.dashboard.DashboardContent(
                        status = AppStatus(
                            rootSolution = RootSolution.MAGISK,
                            isModuleInstalled = true,
                            moduleVersion = "2.1.6",
                            storageInfo = StorageInfo(
                                blockDevice = "/dev/block/mmcblk0p2",
                                mountPoint = "/data/sdext2",
                                filesystem = "f2fs",
                                totalBytes = 64_000_000_000L,
                                usedBytes = 28_000_000_000L,
                                freeBytes = 36_000_000_000L,
                                isMounted = true
                            ),
                            mountedGamesCount = 2,
                            totalGamesCount = 3
                        ),
                        isRefreshing = false,
                        games = listOf(
                            app.mountx.data.model.GameEntry(
                                packageName = "com.kurogame.wutheringwaves.global",
                                displayName = "Wuthering Waves",
                                mode = app.mountx.data.model.MountMode.PKG,
                                mountStatus = app.mountx.data.model.MountStatus.MOUNTED,
                                dataSizeBytes = 25_400_000_000L
                            ),
                            app.mountx.data.model.GameEntry(
                                packageName = "com.miHoYo.GenshinImpact",
                                displayName = "Genshin Impact",
                                mode = app.mountx.data.model.MountMode.FILES,
                                mountStatus = app.mountx.data.model.MountStatus.MOUNTED,
                                dataSizeBytes = 32_100_000_000L
                            )
                        ),
                        onRefresh = {},
                        onNavigateToGames = { currentRoute = Screen.Games.route },
                        onNavigateToStorage = { currentRoute = Screen.Storage.route },
                        onNavigateToLogs = { currentRoute = Screen.Logs.route },
                        onMountAll = {},
                        onUnmountAll = {},
                        onToggleGameMount = {}
                    )
                }
                Screen.Apps.route -> {
                    app.mountx.ui.apps.GamesContent(
                        games = listOf(
                            app.mountx.data.model.GameEntry(
                                packageName = "com.kurogame.wutheringwaves.global",
                                displayName = "Wuthering Waves",
                                mode = app.mountx.data.model.MountMode.PKG,
                                mountStatus = app.mountx.data.model.MountStatus.MOUNTED,
                                dataSizeBytes = 25_400_000_000L
                            ),
                            app.mountx.data.model.GameEntry(
                                packageName = "com.miHoYo.GenshinImpact",
                                displayName = "Genshin Impact",
                                mode = app.mountx.data.model.MountMode.FILES,
                                mountStatus = app.mountx.data.model.MountStatus.MOUNTED,
                                dataSizeBytes = 32_100_000_000L
                            )
                        ),
                        searchQuery = "",
                        filterStatus = app.mountx.ui.apps.GameFilterStatus.ALL,
                        sortOption = app.mountx.ui.apps.GameSortOption.SIZE_DESC,
                        onSearchQueryChange = {},
                        onFilterStatusChange = {},
                        onSortOptionChange = {},
                        onAddClick = {},
                        onToggleMount = {},
                        onMountAll = {},
                        onUnmountAll = {},
                        onSelectGameForDetail = {}
                    )
                }
                Screen.Storage.route -> {
                    app.mountx.ui.storage.StorageContent(
                        storage = app.mountx.data.model.StorageInfo(
                            blockDevice = "/dev/block/mmcblk0p2",
                            mountPoint = "/data/sdext2",
                            filesystem = "f2fs",
                            totalBytes = 64_000_000_000L,
                            usedBytes = 28_000_000_000L,
                            freeBytes = 36_000_000_000L,
                            isMounted = true
                        ),
                        internalStorage = null,
                        diskInfo = null,
                        allDisks = emptyList(),
                        isScanning = false,
                        statusMessage = null,
                        offloadedStats = 0 to 0L
                    )
                }
                else -> {
                    androidx.compose.foundation.layout.Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = androidx.compose.ui.Alignment.Center
                    ) {
                        androidx.compose.material3.Text(
                            text = "Layar: $currentRoute",
                            style = androidx.compose.material3.MaterialTheme.typography.titleMedium
                        )
                    }
                }
            }
        }
    }
}
