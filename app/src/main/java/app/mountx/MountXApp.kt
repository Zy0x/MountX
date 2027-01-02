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

    companion object {
        lateinit var instance: MountXApp
            private set
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        // Apply per-app system locale immediately on Android 13+, otherwise default to EN
        // until DataStore preference is loaded below for background notifications/services.
        val systemAppLang = app.mountx.util.AppLocaleHelper.readSystemAppLocale(this)
        val initialLang = app.mountx.util.AppLocaleHelper.resolveEffectiveStartupLanguage(systemAppLang, null)
        app.mountx.util.AppLocaleHelper.applyLocaleToContext(this, initialLang)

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
        CoroutineScope(Dispatchers.IO).launch {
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
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val storedLang = runCatching { appPreferences.language.first() }.getOrNull()
                val effectiveLang = app.mountx.util.AppLocaleHelper.resolveEffectiveStartupLanguage(systemAppLang, storedLang)
                if (systemAppLang != null && storedLang != systemAppLang) {
                    runCatching { appPreferences.setLanguage(systemAppLang) }
                }
                if (effectiveLang != initialLang) {
                    kotlinx.coroutines.withContext(Dispatchers.Main) {
                        app.mountx.util.AppLocaleHelper.applyLocaleToContext(this@MountXApp, effectiveLang)
                    }
                    mountNotificationManager.createNotificationChannels()
                }
                ModuleManager.checkAndSyncModuleSilently(this@MountXApp)
                mountNotificationManager.syncActiveMountNotification()
            } catch (e: Exception) {
                app.mountx.util.AppLogger.warn("MountXApp", "Background module sync skipped: ${e.message}")
            }
        }
    }
}
