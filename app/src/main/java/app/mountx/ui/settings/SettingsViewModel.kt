package app.mountx.ui.settings

import app.mountx.R

import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.mountx.data.model.AppEntry
import app.mountx.data.model.ConflictStrategy
import app.mountx.data.model.MountMode
import app.mountx.data.model.MountPointCategory
import app.mountx.data.model.MountPointConfig
import app.mountx.data.model.MountStatus
import app.mountx.data.model.UpdateInfo
import app.mountx.data.repository.AppRepository
import app.mountx.data.rescue.EmergencyRescueManager
import app.mountx.root.RootShell
import app.mountx.service.MountNotificationManager
import app.mountx.util.AppLocaleHelper
import app.mountx.util.AppLogger
import app.mountx.util.AppPreferences
import app.mountx.util.ThemeMode
import app.mountx.util.UpdateChecker
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject

enum class ImportMode {
    MERGE,
    REPLACE_ALL
}

data class SnapshotValidationSummary(
    val schemaVersion: Int,
    val appCount: Int,
    val deviceModel: String,
    val exportedAt: Long,
    val appNames: List<String>
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val appPreferences: AppPreferences,
    private val appRepository: AppRepository,
    private val emergencyRescueManager: EmergencyRescueManager,
    private val updateChecker: UpdateChecker,
    private val mountNotificationManager: MountNotificationManager,
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val _isCheckingUpdate = MutableStateFlow(false)
    val isCheckingUpdate: StateFlow<Boolean> = _isCheckingUpdate.asStateFlow()

    private val _updateCheckResult = MutableStateFlow<UpdateInfo?>(null)
    val updateCheckResult: StateFlow<UpdateInfo?> = _updateCheckResult.asStateFlow()

    private val _updateCheckMessage = MutableStateFlow<String?>(null)
    val updateCheckMessage: StateFlow<String?> = _updateCheckMessage.asStateFlow()

    private val _isInstallingUpdate = MutableStateFlow(false)
    val isInstallingUpdate: StateFlow<Boolean> = _isInstallingUpdate.asStateFlow()

    private val _updateInstallStatus = MutableStateFlow<String?>(null)
    val updateInstallStatus: StateFlow<String?> = _updateInstallStatus.asStateFlow()

    fun downloadAndInstallUpdateNow(
        info: UpdateInfo,
        onFallbackOpenBrowser: (String) -> Unit
    ) {
        if (_isInstallingUpdate.value) return
        viewModelScope.launch {
            _isInstallingUpdate.value = true
            _updateInstallStatus.value = context.getString(R.string.update_downloading_apk, info.latestVersion)
            val res = updateChecker.downloadAndInstallUpdate(context, info) { status ->
                _updateInstallStatus.value = status
            }
            _isInstallingUpdate.value = false
            if (res.isSuccess) {
                _updateCheckMessage.value = context.getString(R.string.update_install_success, info.latestVersion)
                _updateCheckResult.value = null
                _updateInstallStatus.value = null
            } else {
                val err = res.exceptionOrNull()?.message ?: "error"
                _updateCheckMessage.value = context.getString(R.string.update_install_failed_fallback, err)
                _updateCheckResult.value = null
                _updateInstallStatus.value = null
                onFallbackOpenBrowser(info.downloadUrl)
            }
        }
    }

    private val _isExecutingRescue = MutableStateFlow(false)
    val isExecutingRescue: StateFlow<Boolean> = _isExecutingRescue.asStateFlow()

    private val _rescueMessage = MutableStateFlow<String?>(null)
    val rescueMessage: StateFlow<String?> = _rescueMessage.asStateFlow()

    // ── Configuration Portability State ──
    private val _isExporting = MutableStateFlow(false)
    val isExporting: StateFlow<Boolean> = _isExporting.asStateFlow()

    private val _isImporting = MutableStateFlow(false)
    val isImporting: StateFlow<Boolean> = _isImporting.asStateFlow()

    private val _portabilityMessage = MutableStateFlow<String?>(null)
    val portabilityMessage: StateFlow<String?> = _portabilityMessage.asStateFlow()

    private val _pendingImportSummary = MutableStateFlow<SnapshotValidationSummary?>(null)
    val pendingImportSummary: StateFlow<SnapshotValidationSummary?> = _pendingImportSummary.asStateFlow()

    private val _pendingImportUri = MutableStateFlow<Uri?>(null)
    val pendingImportUri: StateFlow<Uri?> = _pendingImportUri.asStateFlow()

    val themeMode: StateFlow<ThemeMode> = appPreferences.themeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ThemeMode.SYSTEM)

    val language: StateFlow<String> = appPreferences.language
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "en")

    val sdBasePath: StateFlow<String> = appPreferences.sdBasePath
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "/data/sdext2")

    val sdBlockDevice: StateFlow<String> = appPreferences.sdBlockDevice
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    val autoMountOnBoot: StateFlow<Boolean> = appPreferences.autoMountOnBoot
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val autoCheckUpdate: StateFlow<Boolean> = appPreferences.autoCheckUpdate
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val conflictStrategy: StateFlow<ConflictStrategy> = appPreferences.conflictStrategy
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ConflictStrategy.OVERWRITE)

    fun setAutoCheckUpdate(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setAutoCheckUpdate(enabled) }
    }

    fun checkForUpdateNow() {
        viewModelScope.launch {
            _isCheckingUpdate.value = true
            _updateCheckMessage.value = null
            val result = updateChecker.checkForUpdate(force = true)
            _isCheckingUpdate.value = false
            if (result.isSuccess) {
                val info = result.getOrNull()
                if (info != null && info.isUpdateAvailable) {
                    _updateCheckResult.value = info
                } else {
                    _updateCheckMessage.value = context.getString(app.mountx.R.string.settings_update_up_to_date)
                }
            } else {
                _updateCheckMessage.value = result.exceptionOrNull()?.message ?: context.getString(R.string.update_check_failed)
            }
        }
    }

    fun clearUpdateCheckResult() {
        _updateCheckResult.value = null
    }

    fun clearUpdateCheckMessage() {
        _updateCheckMessage.value = null
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { appPreferences.setThemeMode(mode) }
    }

    private suspend fun applyLanguageInternal(canonicalLang: String) {
        val previousLang = appPreferences.language.first()
        appPreferences.setLanguage(canonicalLang)
        val synced = AppLocaleHelper.applySystemAppLocale(context, canonicalLang)
        appPreferences.setSystemLocaleSynced(synced)
        AppLocaleHelper.applyLocaleToContext(context, canonicalLang)
        if (previousLang != canonicalLang) {
            mountNotificationManager.createNotificationChannels()
            mountNotificationManager.syncActiveMountNotification()
        }
    }

    fun setLanguage(lang: String) {
        val normalized = AppLocaleHelper.parseSupportedLanguageOrNull(lang) ?: return
        viewModelScope.launch {
            applyLanguageInternal(normalized)
        }
    }

    fun setSdBasePath(path: String) {
        viewModelScope.launch { appPreferences.setSdBasePath(path) }
    }

    fun setSdBlockDevice(device: String) {
        viewModelScope.launch { appPreferences.setSdBlockDevice(device) }
    }

    fun setAutoMountOnBoot(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setAutoMountOnBoot(enabled) }
    }

    fun setConflictStrategy(strategy: ConflictStrategy) {
        viewModelScope.launch { appPreferences.setConflictStrategy(strategy) }
    }

    fun resetSettings() {
        viewModelScope.launch {
            val previousLang = appPreferences.language.first()
            appPreferences.resetDefaults()
            AppLocaleHelper.applySystemAppLocale(context, null)
            AppLocaleHelper.applyLocaleToContext(context, AppLocaleHelper.DEFAULT_LANGUAGE)
            if (previousLang != AppLocaleHelper.DEFAULT_LANGUAGE) {
                mountNotificationManager.createNotificationChannels()
                mountNotificationManager.syncActiveMountNotification()
            }
        }
    }

    fun executeEmergencyReset() {
        viewModelScope.launch {
            _isExecutingRescue.value = true
            val result = emergencyRescueManager.executeEmergencyReset()
            _isExecutingRescue.value = false
            if (result.isSuccess) {
                _rescueMessage.value = context.getString(R.string.settings_emergency_reset_success_msg)
            } else {
                _rescueMessage.value = context.getString(R.string.settings_emergency_reset_failed, result.exceptionOrNull()?.message ?: "")
            }
        }
    }

    fun generateRescueScript() {
        viewModelScope.launch {
            val result = emergencyRescueManager.generateRescueScript()
            if (result.isSuccess) {
                _rescueMessage.value = context.getString(R.string.settings_rescue_script_created, result.getOrNull() ?: "")
            } else {
                _rescueMessage.value = context.getString(R.string.settings_rescue_script_failed, result.exceptionOrNull()?.message ?: "")
            }
        }
    }

    fun clearRescueMessage() {
        _rescueMessage.value = null
    }

    fun clearPortabilityMessage() {
        _portabilityMessage.value = null
    }

    fun clearPendingImport() {
        _pendingImportSummary.value = null
        _pendingImportUri.value = null
    }

    // ── Configuration Portability (Full Snapshot JSON v2) ──

    fun exportFullSnapshot(uri: Uri) {
        viewModelScope.launch {
            _isExporting.value = true
            runCatching {
                val currentSdBase = appPreferences.sdBasePath.first()
                val currentSdBlock = appPreferences.sdBlockDevice.first()
                val autoBoot = appPreferences.autoMountOnBoot.first()
                val conflict = appPreferences.conflictStrategy.first()
                val lang = appPreferences.language.first()
                val theme = appPreferences.themeMode.first()
                val apps = appRepository.observeApps().first()

                val rootObj = JSONObject().apply {
                    put("schemaVersion", 2)
                    put("exportTimestamp", System.currentTimeMillis())
                    put("appVersion", app.mountx.BuildConfig.VERSION_NAME)
                    put("deviceModel", "${Build.MANUFACTURER} ${Build.MODEL}")

                    val prefsObj = JSONObject().apply {
                        put("sdBasePath", currentSdBase)
                        put("sdBlockDevice", currentSdBlock)
                        put("autoMountOnBoot", autoBoot)
                        put("conflictStrategy", conflict.name)
                        put("language", lang)
                        put("themeMode", theme.name)
                    }
                    put("preferences", prefsObj)

                    val appsArr = JSONArray()
                    apps.forEach { a ->
                        val appObj = JSONObject().apply {
                            put("packageName", a.packageName)
                            put("displayName", a.displayName)
                            put("mode", a.mode.name)
                            put("isEnabled", a.isEnabled)
                            put("dataSizeBytes", a.dataSizeBytes)
                            if (a.preferredDiskUuid != null) put("preferredDiskUuid", a.preferredDiskUuid)

                            val mpsArr = JSONArray()
                            a.mountPoints.forEach { mp ->
                                val mpObj = JSONObject().apply {
                                    put("id", mp.id)
                                    put("category", mp.category.name)
                                    val relSource = if (mp.sourcePath.startsWith(currentSdBase)) {
                                        mp.sourcePath.removePrefix(currentSdBase).removePrefix("/")
                                    } else {
                                        mp.sourcePath
                                    }
                                    put("relativeSourcePath", relSource)
                                    put("sourcePath", mp.sourcePath)
                                    put("targetPath", mp.targetPath)
                                    put("enabled", mp.enabled)
                                    put("isVirtualContainer", mp.isVirtualContainer)
                                    if (mp.containerImgPath != null) put("containerImgPath", mp.containerImgPath)
                                    if (mp.diskUuid != null) put("diskUuid", mp.diskUuid)
                                    if (mp.label != null) put("label", mp.label)
                                    put("preserveMedia", mp.preserveMedia)
                                }
                                mpsArr.put(mpObj)
                            }
                            put("mountPoints", mpsArr)
                        }
                        appsArr.put(appObj)
                    }
                    put("apps", appsArr)
                }

                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { os ->
                        os.write(rootObj.toString(2).toByteArray())
                    }
                }
                _portabilityMessage.value = "SNAPSHOT_EXPORT_OK"
            }.onFailure { ex ->
                AppLogger.error("Portability", "Snapshot export failed: ${ex.message}")
                _portabilityMessage.value = ex.message ?: context.getString(R.string.settings_portability_export_failed)
            }
            _isExporting.value = false
        }
    }

    fun validateAndPrepareImport(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                val content = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use {
                        it.bufferedReader().readText()
                    }
                } ?: error(context.getString(R.string.settings_portability_err_open_file))

                val trimmed = content.trim()
                if (!trimmed.startsWith("{")) {
                    error(context.getString(R.string.settings_portability_err_invalid_json))
                }

                val rootObj = JSONObject(trimmed)
                val schemaVersion = rootObj.optInt("schemaVersion", 1)
                val exportedAt = rootObj.optLong("exportTimestamp", 0L)
                val deviceModel = rootObj.optString("deviceModel", context.getString(R.string.common_unknown_device))
                val appsArr = rootObj.optJSONArray("apps") ?: rootObj.optJSONArray("games") ?: JSONArray()
                val appNames = mutableListOf<String>()

                for (i in 0 until appsArr.length()) {
                    val obj = appsArr.getJSONObject(i)
                    val pkg = obj.optString("packageName", "")
                    if (pkg.isNotBlank() && !pkg.matches(Regex("^[a-zA-Z0-9._]+$"))) {
                        continue
                    }
                    val name = obj.optString("displayName", if (pkg.isNotBlank()) pkg else "App")
                    appNames.add(name)
                }

                _pendingImportSummary.value = SnapshotValidationSummary(
                    schemaVersion = schemaVersion,
                    appCount = appNames.size,
                    deviceModel = deviceModel,
                    exportedAt = exportedAt,
                    appNames = appNames
                )
                _pendingImportUri.value = uri
            }.onFailure { ex ->
                AppLogger.error("Portability", "Import validation failed: ${ex.message}")
                _portabilityMessage.value = context.getString(R.string.settings_portability_invalid_backup, ex.message ?: "")
            }
        }
    }

    fun executeImport(mode: ImportMode) {
        val uri = _pendingImportUri.value ?: return
        clearPendingImport()
        viewModelScope.launch {
            _isImporting.value = true
            runCatching {
                val content = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use {
                        it.bufferedReader().readText()
                    }
                } ?: error(context.getString(R.string.settings_portability_err_open_file))

                val currentSdBase = appPreferences.sdBasePath.first()
                val rootObj = JSONObject(content.trim())
                var pendingImportLanguage: String? = null

                // 1. If REPLACE_ALL, restore preferences
                if (mode == ImportMode.REPLACE_ALL) {
                    val prefsObj = rootObj.optJSONObject("preferences")
                    if (prefsObj != null) {
                        if (prefsObj.has("sdBasePath") && !prefsObj.isNull("sdBasePath")) {
                            val rawPath = prefsObj.opt("sdBasePath")
                            if (rawPath is String && rawPath.isNotBlank()) {
                                val normalizedPath = rawPath.trim().trimEnd('/').ifEmpty { "/" }
                                if (isValidImportedSdBasePath(normalizedPath)) {
                                    appPreferences.setSdBasePath(normalizedPath)
                                } else {
                                    AppLogger.warn("Portability", "Skipping invalid sdBasePath: ${AppLocaleHelper.sanitizeLogToken(rawPath, 64)}")
                                }
                            } else if (rawPath !is String) {
                                AppLogger.warn("Portability", "Skipping non-string sdBasePath (${rawPath?.javaClass?.simpleName ?: "unknown"})")
                            }
                        }
                        if (prefsObj.has("sdBlockDevice") && !prefsObj.isNull("sdBlockDevice")) {
                            val rawDev = prefsObj.opt("sdBlockDevice")
                            if (rawDev is String && rawDev.isNotBlank()) {
                                val trimmedDev = rawDev.trim()
                                if (isValidImportedBlockDevice(trimmedDev)) {
                                    appPreferences.setSdBlockDevice(trimmedDev)
                                } else {
                                    AppLogger.warn("Portability", "Skipping invalid sdBlockDevice: ${AppLocaleHelper.sanitizeLogToken(rawDev, 64)}")
                                }
                            } else if (rawDev !is String) {
                                AppLogger.warn("Portability", "Skipping non-string sdBlockDevice (${rawDev?.javaClass?.simpleName ?: "unknown"})")
                            }
                        }
                        if (prefsObj.has("autoMountOnBoot")) {
                            appPreferences.setAutoMountOnBoot(prefsObj.getBoolean("autoMountOnBoot"))
                        }
                        prefsObj.optString("conflictStrategy").ifBlank { null }?.let {
                            runCatching { ConflictStrategy.valueOf(it) }.getOrNull()?.let { cs ->
                                appPreferences.setConflictStrategy(cs)
                            }
                        }
                        if (prefsObj.has("language") && !prefsObj.isNull("language")) {
                            when (val rawValue = prefsObj.opt("language")) {
                                is String -> {
                                    if (rawValue.isNotBlank()) {
                                        val validLang = AppLocaleHelper.parseSupportedLanguageOrNull(rawValue)
                                        if (validLang != null) {
                                            pendingImportLanguage = validLang
                                        } else {
                                            val sanitized = AppLocaleHelper.sanitizeLogToken(rawValue)
                                            AppLogger.warn("Portability", "Skipping unsupported language tag: $sanitized")
                                        }
                                    }
                                }
                                else -> {
                                    AppLogger.warn("Portability", "Skipping non-string language value (${rawValue?.javaClass?.simpleName ?: "unknown"})")
                                }
                            }
                        }
                        prefsObj.optString("themeMode").ifBlank { null }?.let {
                            runCatching { ThemeMode.valueOf(it) }.getOrNull()?.let { tm ->
                                appPreferences.setThemeMode(tm)
                            }
                        }
                    }

                    // Unmount and remove old apps
                    val existingApps = appRepository.observeApps().first()
                    existingApps.forEach { a ->
                        appRepository.removeApp(a.packageName)
                    }
                }

                // 2. Parse and import apps
                val appsArr = rootObj.optJSONArray("apps") ?: rootObj.optJSONArray("games") ?: JSONArray()
                var importedCount = 0

                for (i in 0 until appsArr.length()) {
                    val obj = appsArr.getJSONObject(i)
                    val pkg = obj.getString("packageName")
                    if (!pkg.matches(Regex("^[a-zA-Z0-9._]+$"))) {
                        AppLogger.warn("Portability", "Skipping invalid package name: $pkg")
                        continue
                    }
                    val name = obj.optString("displayName", pkg)
                    val modeStr = obj.optString("mode", "PKG")
                    val appMode = runCatching { MountMode.valueOf(modeStr) }.getOrDefault(MountMode.PKG)
                    val isEnabled = obj.optBoolean("isEnabled", true)
                    val sizeBytes = obj.optLong("dataSizeBytes", 0L)
                    val preferredDiskUuid = obj.optString("preferredDiskUuid").ifBlank { null }

                    val mpsList = mutableListOf<MountPointConfig>()
                    val mpsArr = obj.optJSONArray("mountPoints")
                    if (mpsArr != null) {
                        for (j in 0 until mpsArr.length()) {
                            val mpObj = mpsArr.getJSONObject(j)
                            val id = mpObj.optString("id", "mp_${pkg}_$j")
                            val catStr = mpObj.optString("category", "EXTERNAL_DATA")
                            val category = runCatching { MountPointCategory.valueOf(catStr) }
                                .getOrDefault(MountPointCategory.EXTERNAL_DATA)
                            val relSource = mpObj.optString("relativeSourcePath", "")
                            val targetPath = mpObj.optString("targetPath", "/data/media/0/Android/data/$pkg")
                            val containerImgPath = mpObj.optString("containerImgPath").ifBlank { null }

                            if (!isSafePath(relSource) || !isSafePath(targetPath) || !isSafePath(containerImgPath)) {
                                AppLogger.warn("Portability", "Skipping unsafe mount point path for $pkg: $targetPath")
                                continue
                            }

                            val absSource = if (relSource.startsWith("/")) {
                                relSource
                            } else if (relSource.isNotBlank()) {
                                "$currentSdBase/$relSource"
                            } else {
                                "$currentSdBase/MountX/Android/data/$pkg"
                            }
                            val enabled = mpObj.optBoolean("enabled", true)
                            val isVirtualContainer = mpObj.optBoolean("isVirtualContainer", false)
                            val diskUuid = mpObj.optString("diskUuid").ifBlank { null }
                            val label = mpObj.optString("label").ifBlank { null }
                            val preserveMedia = mpObj.optBoolean("preserveMedia", false)

                            mpsList.add(
                                MountPointConfig(
                                    id = id,
                                    category = category,
                                    sourcePath = absSource,
                                    targetPath = targetPath,
                                    enabled = enabled,
                                    isVirtualContainer = isVirtualContainer,
                                    containerImgPath = containerImgPath,
                                    diskUuid = diskUuid,
                                    label = label,
                                    preserveMedia = preserveMedia
                                )
                            )
                        }
                    }

                    val existing = appRepository.getApp(pkg)
                    if (existing != null) {
                        if (mode == ImportMode.REPLACE_ALL) {
                            appRepository.updateApp(
                                existing.copy(
                                    displayName = name,
                                    mode = appMode,
                                    isEnabled = isEnabled,
                                    dataSizeBytes = sizeBytes,
                                    mountPoints = mpsList,
                                    preferredDiskUuid = preferredDiskUuid
                                )
                            )
                            importedCount++
                        }
                    } else {
                        appRepository.addApp(
                            packageName = pkg,
                            displayName = name,
                            mode = appMode,
                            mountPoints = mpsList,
                            initialSizeBytes = sizeBytes
                        )
                        importedCount++
                    }
                }

                // Reconcile dynamic permissions (UID/GID & SELinux) for all imported apps on this device
                val allApps = appRepository.observeApps().first()
                for (a in allApps) {
                    appRepository.reconcileApp(a, currentSdBase)
                }

                appRepository.syncModuleConfig()
                appRepository.syncDiskCatalog(currentSdBase)
                _portabilityMessage.value = "SNAPSHOT_IMPORT_OK:$importedCount"
                _isImporting.value = false
                // Apply imported locale after state finalizes so Android 13+ Activity recreation
                // never interrupts remove/import/reconcile work mid-flight.
                pendingImportLanguage?.let { lang ->
                    runCatching { applyLanguageInternal(lang) }.onFailure { ex ->
                        AppLogger.warn("Portability", "Imported snapshot succeeded but failed to apply language: ${ex.message}")
                    }
                }
            }.onFailure { ex ->
                AppLogger.error("Portability", "Snapshot import failed: ${ex.message}")
                _portabilityMessage.value = ex.message ?: context.getString(R.string.settings_portability_import_failed)
            }
            _isImporting.value = false
        }
    }

    private fun isSafePath(path: String?): Boolean {
        if (path.isNullOrBlank()) return true
        if (path.contains("..")) return false
        val dangerousChars = setOf(';', '&', '|', '`', '$', '\n', '\r', '\t', '<', '>', '\\')
        return path.none { it in dangerousChars }
    }

    companion object {
        private val IMPORTED_SD_BASE_REGEX = Regex("^/[A-Za-z0-9._/-]+$")
        private val IMPORTED_BLOCK_DEV_REGEX = Regex("^/dev/block/[A-Za-z0-9_./:,-]+$")
        private val FORBIDDEN_SD_BASE_PREFIXES = listOf(
            "/system", "/vendor", "/product", "/odm", "/etc",
            "/proc", "/sys", "/bin", "/sbin", "/apex",
            "/data/data", "/data/app", "/data/adb", "/data/system"
        )

        internal fun isValidImportedSdBasePath(rawPath: String): Boolean {
            val trimmed = rawPath.trim()
            if (trimmed.isEmpty() || !trimmed.startsWith("/")) return false
            val normalized = trimmed.trimEnd('/')
            if (normalized.isEmpty()) return false
            if (normalized.contains("..") || normalized.contains("//")) return false
            if (!IMPORTED_SD_BASE_REGEX.matches(normalized)) return false
            return FORBIDDEN_SD_BASE_PREFIXES.none { prefix ->
                normalized == prefix || normalized.startsWith("$prefix/")
            }
        }

        internal fun isValidImportedBlockDevice(rawDev: String): Boolean {
            val trimmed = rawDev.trim()
            if (trimmed.isEmpty() || trimmed.contains("..") || trimmed.contains("//")) return false
            return IMPORTED_BLOCK_DEV_REGEX.matches(trimmed)
        }
    }
}
