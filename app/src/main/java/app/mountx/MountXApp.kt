package app.mountx

import android.app.Application
import app.mountx.root.ModuleManager
import app.mountx.root.RootDetector
import app.mountx.service.MountNotificationManager
import app.mountx.service.MountWatchdogDaemon
import com.topjohnwu.superuser.Shell
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first

/**
 * Application class for MountX.
 * Initializes libsu Shell with root access configuration.
 */
@HiltAndroidApp
class MountXApp : Application() {

    @Inject
    lateinit var watchdogDaemon: MountWatchdogDaemon

    @Inject
    lateinit var mountNotificationManager: MountNotificationManager

    @Inject
    lateinit var appDatabase: app.mountx.data.db.AppDatabase

    @Inject
    lateinit var appPreferences: app.mountx.util.AppPreferences

    @Inject
    lateinit var systemSyncMonitor: app.mountx.service.SystemSyncMonitor

    class ShellInitializer : Shell.Initializer() {
        override fun onInit(context: android.content.Context, shell: Shell): Boolean {
            shell.newJob().add("case \":\$PATH:\" in *\":/dev/mountx_bin:\"*) ;; *) export PATH=\"/dev/mountx_bin:/data/adb/modules/MountX/bin:/data/adb/modules/mountx/bin:/data/adb/ap/modules/MountX/bin:/data/adb/ksu/modules/MountX/bin:/data/adb/ap/bin:/data/adb/magisk:\$PATH\" ;; esac").exec()
            return true
        }
    }

    private val appScope = CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    private val localeReconcileMutex = kotlinx.coroutines.sync.Mutex()
    @Volatile
    private var lastObservedSystemLocaleState: app.mountx.util.AppLocaleHelper.SystemAppLocaleState =
        app.mountx.util.AppLocaleHelper.SystemAppLocaleState.Unavailable

    companion object {
        lateinit var instance: MountXApp
            private set
    }

    /**
     * Reconciles Android 13+ per-app locale state with DataStore, application resources,
     * notification channels, and the active ongoing mount notification.
     * Serialized via [localeReconcileMutex] so concurrent lifecycle paths never duplicate refreshes.
     */
    suspend fun reconcileLocaleWithSystem(
        systemState: app.mountx.util.AppLocaleHelper.SystemAppLocaleState,
        onBeforePersist: ((app.mountx.util.AppLocaleHelper.StartupLocaleResolution) -> Unit)? = null,
        shouldRefreshNotifications: (app.mountx.util.AppLocaleHelper.StartupLocaleResolution) -> Boolean = { it.shouldPersistLanguage }
    ): app.mountx.util.AppLocaleHelper.LocaleReconciliationResult? {
        return app.mountx.util.AppLocaleHelper.reconcileLocaleWithStore(
            mutex = localeReconcileMutex,
            systemState = systemState,
            deviceSystemLanguage = app.mountx.util.AppLocaleHelper.readDeviceSystemLanguage(),
            readStoredLanguage = {
                try {
                    appPreferences.language.first()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    app.mountx.util.AppLogger.warn("MountXApp", "Failed to read stored language: ${e.message}")
                    null
                }
            },
            readSystemLocaleSynced = {
                try {
                    appPreferences.systemLocaleSynced.first()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    app.mountx.util.AppLogger.warn("MountXApp", "Failed to read locale sync state: ${e.message}")
                    null
                }
            },
            persistLocale = { lang, syncedToSystem ->
                try {
                    appPreferences.setLanguageWithSyncState(lang = lang, syncedToSystem = syncedToSystem)
                } catch (e: Exception) {
                    app.mountx.util.AppLogger.warn("MountXApp", "Failed to persist reconciled locale: ${e.message}")
                }
                lastObservedSystemLocaleState = systemState
            },
            writeCache = { lang, syncedToSystem ->
                val cachedLang = app.mountx.util.AppLocaleHelper.readCachedLanguage(this@MountXApp)
                val cachedSynced = app.mountx.util.AppLocaleHelper.readCachedSystemLocaleSynced(this@MountXApp)
                if (cachedLang != lang || cachedSynced != syncedToSystem) {
                    app.mountx.util.AppLocaleHelper.writeLocaleCache(this@MountXApp, lang, syncedToSystem)
                }
                lastObservedSystemLocaleState = systemState
            },
            applyContextAndRefreshNotifications = { lang ->
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
                    app.mountx.util.AppLocaleHelper.applyLocaleToContext(this@MountXApp, lang)
                }
                kotlinx.coroutines.withContext(Dispatchers.IO) {
                    mountNotificationManager.createNotificationChannels()
                }
                mountNotificationManager.syncActiveMountNotification()
            },
            onBeforePersist = onBeforePersist,
            shouldRefreshNotifications = shouldRefreshNotifications
        )
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        val liveSystemState = app.mountx.util.AppLocaleHelper.readSystemAppLocaleState(this)
        val cachedLang = app.mountx.util.AppLocaleHelper.readCachedLanguage(this)
        val cachedSynced = app.mountx.util.AppLocaleHelper.readCachedSystemLocaleSynced(this)
        val resolution = app.mountx.util.AppLocaleHelper.resolveStartupLocale(
            systemState = liveSystemState,
            storedLanguage = cachedLang,
            systemLocaleSynced = cachedSynced,
            deviceSystemLanguage = app.mountx.util.AppLocaleHelper.readDeviceSystemLanguage()
        )
        // Re-apply MountX locale on top of OS config changes (protects API 29-32 and un-synced
        // API 33+ states from reverting Application resources back to the system locale).
        app.mountx.util.AppLocaleHelper.applyLocaleToContext(
            this,
            resolution.effectiveLanguage,
            newConfig
        )
        val previousState = lastObservedSystemLocaleState
        lastObservedSystemLocaleState = liveSystemState
        if (app.mountx.util.AppLocaleHelper.shouldReconcileOnConfigurationChange(
                previousSystemState = previousState,
                currentSystemState = liveSystemState,
                cachedLanguage = cachedLang
            )
        ) {
            appScope.launch {
                try {
                    reconcileLocaleWithSystem(liveSystemState)
                } catch (e: Exception) {
                    app.mountx.util.AppLogger.warn("MountXApp", "Config-change locale reconciliation failed: ${e.message}")
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        // Apply per-app system locale (Android 13+) or synchronous cached preference immediately
        // so cold-start services/notifications render in the user's language before DataStore loads.
        val initialSystemState = app.mountx.util.AppLocaleHelper.readSystemAppLocaleState(this)
        lastObservedSystemLocaleState = initialSystemState
        val cachedLang = app.mountx.util.AppLocaleHelper.readCachedLanguage(this)
        val cachedSynced = app.mountx.util.AppLocaleHelper.readCachedSystemLocaleSynced(this)
        val initialResolution = app.mountx.util.AppLocaleHelper.resolveStartupLocale(
            systemState = initialSystemState,
            storedLanguage = cachedLang,
            systemLocaleSynced = cachedSynced,
            deviceSystemLanguage = app.mountx.util.AppLocaleHelper.readDeviceSystemLanguage()
        )
        app.mountx.util.AppLocaleHelper.applyLocaleToContext(this, initialResolution.effectiveLanguage)

        // Configure libsu for root shell access
        Shell.enableVerboseLogging = BuildConfig.DEBUG
        @Suppress("DEPRECATION")
        val shellFlags = Shell.FLAG_REDIRECT_STDERR or Shell.FLAG_MOUNT_MASTER
        Shell.setDefaultBuilder(
            Shell.Builder.create()
                .setFlags(shellFlags)
                .setTimeout(30)
                .setInitializers(ShellInitializer::class.java)
        )

        // Initialize notification channels & sync status bar notification
        mountNotificationManager.createNotificationChannels()

        // [COLD-START] Pre-warm critical subsystems in parallel BEFORE watchdog
        // so the first UI interaction is already fast:
        // 1. libsu root shell spawn (most expensive: 200-800ms)
        // 2. Room DB connection warmup (SQLite WAL init)
        // 3. DataStore first-read warm (disk I/O, Protobuf decode)
        // 4. RootDetector cache population
        appScope.launch {
            try {
                // Fire all warmups concurrently
                val shellWarm = async {
                    runCatching { Shell.getShell() }
                }
                val dbWarm = async {
                    runCatching { appDatabase.openHelper.readableDatabase }
                }
                val prefsWarm = async {
                    runCatching { appPreferences.sdBasePath.first() }
                }
                // Wait for shell to be ready, then initialize toolchain and populate RootDetector cache
                shellWarm.await()
                dbWarm.await()
                prefsWarm.await()
                // Initialize universal toolchain (/dev/mountx_bin) in RAM
                runCatching { app.mountx.root.ToolchainManager.setupToolchain(applicationInfo.nativeLibraryDir) }
                    .onFailure { app.mountx.util.AppLogger.warn("MountXApp", "Toolchain warm-up failed: ${it.message}") }
                // Pre-cache root solution so dashboard doesn't wait
                runCatching { RootDetector.getRootAndModuleInfo(forceRefresh = false) }
                    .onFailure { app.mountx.util.AppLogger.warn("MountXApp", "RootDetector warm-up failed: ${it.message}") }
            } catch (e: Exception) {
                app.mountx.util.AppLogger.warn("MountXApp", "Startup warm-up error: ${e.message}")
            }
        }

        // Start passive event-driven watchdog daemon and system sync monitor
        watchdogDaemon.start()
        systemSyncMonitor.startMonitoring()

        // Asynchronously check and synchronize Magisk/KernelSU/APatch module silently
        appScope.launch {
            try {
                val liveSystemState = app.mountx.util.AppLocaleHelper.readSystemAppLocaleState(this@MountXApp)
                reconcileLocaleWithSystem(
                    systemState = liveSystemState,
                    shouldRefreshNotifications = { resolution ->
                        resolution.shouldPersistLanguage ||
                            resolution.effectiveLanguage != initialResolution.effectiveLanguage
                    }
                )
                ModuleManager.checkAndSyncModuleSilently(this@MountXApp)
                mountNotificationManager.syncActiveMountNotification()
            } catch (e: Exception) {
                app.mountx.util.AppLogger.warn("MountXApp", "Background module sync skipped: ${e.message}")
            }
        }
    }
}
