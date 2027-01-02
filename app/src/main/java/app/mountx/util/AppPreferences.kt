package app.mountx.util

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import app.mountx.data.model.RootSolution
import app.mountx.root.RootDetector
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "mountx_settings")

enum class ThemeMode { LIGHT, DARK, SYSTEM }

@Singleton
class AppPreferences @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        val KEY_THEME = stringPreferencesKey("theme_mode")
        val KEY_LANGUAGE = stringPreferencesKey("language")
        val KEY_SYSTEM_LOCALE_SYNCED = booleanPreferencesKey("system_locale_synced")
        val KEY_SD_BASE_PATH = stringPreferencesKey("sd_base_path")
        val KEY_SD_BLOCK_DEVICE = stringPreferencesKey("sd_block_device")
        val KEY_AUTO_MOUNT = booleanPreferencesKey("auto_mount_on_boot")
        val KEY_IO_TWEAKS_ENABLED = booleanPreferencesKey("io_tweaks_enabled")
        val KEY_IO_PRESET = stringPreferencesKey("io_preset")
        val KEY_IO_READ_AHEAD_KB = androidx.datastore.preferences.core.intPreferencesKey("io_read_ahead_kb")
        val KEY_IO_SCHEDULER = stringPreferencesKey("io_scheduler")
        val KEY_BASELINE_READ_AHEAD_KB = androidx.datastore.preferences.core.intPreferencesKey("baseline_read_ahead_kb")
        val KEY_BASELINE_SCHEDULER = stringPreferencesKey("baseline_scheduler")
        val KEY_BASELINE_CAPTURED = booleanPreferencesKey("baseline_captured")
        val KEY_CONFLICT_STRATEGY = stringPreferencesKey("conflict_strategy")
        val KEY_AUTO_CHECK_UPDATE = booleanPreferencesKey("auto_check_update")
        val KEY_LAST_UPDATE_CHECK_TIME = androidx.datastore.preferences.core.longPreferencesKey("last_update_check_time")
        val KEY_LAST_NOTIFIED_UPDATE_VERSION = stringPreferencesKey("last_notified_update_version")
        val KEY_LAST_DISMISSED_UPDATE_VERSION = stringPreferencesKey("last_dismissed_update_version")
    }

    val conflictStrategy: Flow<app.mountx.data.model.ConflictStrategy> = context.dataStore.data.map { prefs ->
        val name = prefs[KEY_CONFLICT_STRATEGY] ?: app.mountx.data.model.ConflictStrategy.MERGE.name
        try {
            app.mountx.data.model.ConflictStrategy.valueOf(name)
        } catch (_: Exception) {
            app.mountx.data.model.ConflictStrategy.MERGE
        }
    }

    suspend fun setConflictStrategy(strategy: app.mountx.data.model.ConflictStrategy) {
        context.dataStore.edit { it[KEY_CONFLICT_STRATEGY] = strategy.name }
    }

    val themeMode: Flow<ThemeMode> = context.dataStore.data.map { prefs ->
        val name = prefs[KEY_THEME] ?: ThemeMode.SYSTEM.name
        try {
            ThemeMode.valueOf(name)
        } catch (e: Exception) {
            ThemeMode.SYSTEM
        }
    }

    val language: Flow<String> = context.dataStore.data.map { prefs ->
        AppLocaleHelper.normalizeLanguageTag(prefs[KEY_LANGUAGE])
    }

    val systemLocaleSynced: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_SYSTEM_LOCALE_SYNCED] ?: false
    }

    val sdBasePath: Flow<String> = context.dataStore.data.map { prefs ->
        val custom = prefs[KEY_SD_BASE_PATH]
        if (custom != null) {
            custom
        } else {
            val cached = RootDetector.cachedInfo
            if (cached != null && cached.rootSolution == RootSolution.TEMPROOT && !cached.isModuleInstalled) {
                "/dev/mountx/sdext2"
            } else {
                "/data/sdext2"
            }
        }
    }

    val sdBlockDevice: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_SD_BLOCK_DEVICE] ?: ""
    }

    val autoMountOnBoot: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_AUTO_MOUNT] ?: true
    }

    val ioTweaksEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_IO_TWEAKS_ENABLED] ?: true
    }

    val ioPreset: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_IO_PRESET] ?: "BALANCED"
    }

    val ioReadAheadKb: Flow<Int> = context.dataStore.data.map { prefs ->
        prefs[KEY_IO_READ_AHEAD_KB] ?: 256
    }

    val ioScheduler: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_IO_SCHEDULER] ?: "mq-deadline"
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[KEY_THEME] = mode.name }
    }

    suspend fun setLanguage(lang: String) {
        val normalized = AppLocaleHelper.parseSupportedLanguageOrNull(lang) ?: return
        context.dataStore.edit { it[KEY_LANGUAGE] = normalized }
        AppLocaleHelper.writeLocaleCache(context, normalized)
    }

    suspend fun setSystemLocaleSynced(synced: Boolean) {
        context.dataStore.edit { it[KEY_SYSTEM_LOCALE_SYNCED] = synced }
        AppLocaleHelper.writeCachedSystemLocaleSynced(context, synced)
    }

    suspend fun setLanguageWithSyncState(lang: String, syncedToSystem: Boolean) {
        val normalized = AppLocaleHelper.parseSupportedLanguageOrNull(lang) ?: return
        context.dataStore.edit { prefs ->
            prefs[KEY_LANGUAGE] = normalized
            prefs[KEY_SYSTEM_LOCALE_SYNCED] = syncedToSystem
        }
        AppLocaleHelper.writeLocaleCache(context, normalized, syncedToSystem)
    }

    suspend fun setSdBasePath(path: String) {
        context.dataStore.edit { it[KEY_SD_BASE_PATH] = path }
    }

    suspend fun setSdBlockDevice(device: String) {
        context.dataStore.edit { it[KEY_SD_BLOCK_DEVICE] = device }
    }

    suspend fun setAutoMountOnBoot(enabled: Boolean) {
        context.dataStore.edit { it[KEY_AUTO_MOUNT] = enabled }
    }

    suspend fun setIoTweaksEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_IO_TWEAKS_ENABLED] = enabled }
    }

    suspend fun setIoPreset(preset: String) {
        context.dataStore.edit { it[KEY_IO_PRESET] = preset }
    }

    suspend fun setIoReadAheadKb(kb: Int) {
        context.dataStore.edit { it[KEY_IO_READ_AHEAD_KB] = kb }
    }

    suspend fun setIoScheduler(scheduler: String) {
        context.dataStore.edit { it[KEY_IO_SCHEDULER] = scheduler }
    }

    val baselineCaptured: Flow<Boolean> = context.dataStore.data.map { it[KEY_BASELINE_CAPTURED] ?: false }
    val baselineReadAheadKb: Flow<Int> = context.dataStore.data.map { it[KEY_BASELINE_READ_AHEAD_KB] ?: 128 }
    val baselineScheduler: Flow<String> = context.dataStore.data.map { it[KEY_BASELINE_SCHEDULER] ?: "" }

    suspend fun saveBaselineIfFirstTime(readAheadKb: Int, scheduler: String) {
        context.dataStore.edit { prefs ->
            if (prefs[KEY_BASELINE_CAPTURED] != true) {
                prefs[KEY_BASELINE_CAPTURED] = true
                prefs[KEY_BASELINE_READ_AHEAD_KB] = readAheadKb
                prefs[KEY_BASELINE_SCHEDULER] = scheduler
            }
        }
    }

    val autoCheckUpdate: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_AUTO_CHECK_UPDATE] ?: true
    }

    suspend fun setAutoCheckUpdate(enabled: Boolean) {
        context.dataStore.edit { it[KEY_AUTO_CHECK_UPDATE] = enabled }
    }

    val lastUpdateCheckTime: Flow<Long> = context.dataStore.data.map { prefs ->
        prefs[KEY_LAST_UPDATE_CHECK_TIME] ?: 0L
    }

    suspend fun setLastUpdateCheckTime(timestamp: Long) {
        context.dataStore.edit { it[KEY_LAST_UPDATE_CHECK_TIME] = timestamp }
    }

    val lastNotifiedUpdateVersion: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_LAST_NOTIFIED_UPDATE_VERSION] ?: ""
    }

    suspend fun setLastNotifiedUpdateVersion(version: String) {
        context.dataStore.edit { it[KEY_LAST_NOTIFIED_UPDATE_VERSION] = version }
    }

    val lastDismissedUpdateVersion: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_LAST_DISMISSED_UPDATE_VERSION] ?: ""
    }

    suspend fun setLastDismissedUpdateVersion(version: String) {
        context.dataStore.edit { it[KEY_LAST_DISMISSED_UPDATE_VERSION] = version }
    }

    suspend fun resetDefaults() {
        context.dataStore.edit { prefs ->
            prefs.clear()
        }
        AppLocaleHelper.clearLocaleCache(context)
    }
}

