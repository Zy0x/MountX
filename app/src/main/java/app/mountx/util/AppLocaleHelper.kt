package app.mountx.util

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import java.util.Locale
import kotlinx.coroutines.sync.withLock

/**
 * Centralized locale allowlist, normalization, synchronous cold-start cache,
 * and Android per-app locale sync helper.
 */
object AppLocaleHelper {

    const val DEFAULT_LANGUAGE = "en"
    const val LANGUAGE_ENGLISH = "en"
    const val LANGUAGE_INDONESIAN = "id"
    const val LANGUAGE_SIMPLIFIED_CHINESE = "zh-CN"

    private const val CACHE_PREFS_NAME = "mountx_locale_cache"
    private const val KEY_CACHED_LANGUAGE = "cached_language"
    private const val KEY_CACHED_SYSTEM_SYNCED = "cached_system_locale_synced"

    val SUPPORTED_LANGUAGES: List<String> = listOf(
        LANGUAGE_ENGLISH,
        LANGUAGE_INDONESIAN,
        LANGUAGE_SIMPLIFIED_CHINESE
    )

    // Standard BCP-47 subset: language[-script(4)][-region(2 or UN M.49 3 digits)]
    private val BCP47_TAG_REGEX = Regex("^[a-z]{2,3}(?:-[a-z]{4})?(?:-(?:[a-z]{2}|\\d{3}))?$")
    private val LOG_STRIP_REGEX = Regex("[\\p{Cc}\\p{Cf}]")

    sealed class SystemAppLocaleState {
        data class Set(val languageTag: String) : SystemAppLocaleState()
        data object Empty : SystemAppLocaleState()
        data object Unsupported : SystemAppLocaleState()
        data object Unavailable : SystemAppLocaleState()
    }

    data class StartupLocaleResolution(
        val effectiveLanguage: String,
        val shouldPersistLanguage: Boolean,
        val shouldPersistSystemLocaleSynced: Boolean,
        val targetSystemLocaleSynced: Boolean
    )

    data class LocaleReconciliationResult(
        val resolution: StartupLocaleResolution,
        val didRefreshNotifications: Boolean
    )

    /**
     * Returns true when a configuration change should trigger async DataStore reconciliation.
     * Avoids redundant DataStore reads on unrelated UI config changes (rotation, night mode, font scale).
     */
    fun shouldReconcileOnConfigurationChange(
        previousSystemState: SystemAppLocaleState,
        currentSystemState: SystemAppLocaleState,
        cachedLanguage: String?
    ): Boolean {
        return currentSystemState != previousSystemState || cachedLanguage == null
    }

    /**
     * Serialized, cancellation-safe locale reconciliation shared across [app.mountx.MountXApp]
     * and [app.mountx.MainActivity]. Guarantees that once DataStore persistence begins for a
     * language transition, context locale update and notification refresh complete even if the
     * calling Activity coroutine is cancelled mid-flight, and prevents duplicate refreshes when
     * multiple lifecycle callbacks race on the same transition.
     */
    suspend fun reconcileLocaleWithStore(
        mutex: kotlinx.coroutines.sync.Mutex,
        systemState: SystemAppLocaleState,
        deviceSystemLanguage: String,
        readStoredLanguage: suspend () -> String?,
        readSystemLocaleSynced: suspend () -> Boolean?,
        persistLocale: suspend (lang: String, syncedToSystem: Boolean) -> Unit,
        writeCache: (lang: String, syncedToSystem: Boolean) -> Unit,
        applyContextAndRefreshNotifications: suspend (lang: String) -> Unit,
        onBeforePersist: ((StartupLocaleResolution) -> Unit)? = null,
        shouldRefreshNotifications: (StartupLocaleResolution) -> Boolean = { it.shouldPersistLanguage }
    ): LocaleReconciliationResult? = mutex.withLock {
        val currentStored = readStoredLanguage() ?: return@withLock null
        val currentSynced = readSystemLocaleSynced() ?: return@withLock null
        val resolution = resolveStartupLocale(
            systemState = systemState,
            storedLanguage = currentStored,
            systemLocaleSynced = currentSynced,
            deviceSystemLanguage = deviceSystemLanguage
        )
        if (resolution.shouldPersistLanguage || resolution.shouldPersistSystemLocaleSynced) {
            onBeforePersist?.invoke(resolution)
            var refreshed = false
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                persistLocale(resolution.effectiveLanguage, resolution.targetSystemLocaleSynced)
                if (shouldRefreshNotifications(resolution)) {
                    applyContextAndRefreshNotifications(resolution.effectiveLanguage)
                    refreshed = true
                }
            }
            LocaleReconciliationResult(resolution = resolution, didRefreshNotifications = refreshed)
        } else {
            writeCache(resolution.effectiveLanguage, resolution.targetSystemLocaleSynced)
            var refreshed = false
            if (shouldRefreshNotifications(resolution)) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                    applyContextAndRefreshNotifications(resolution.effectiveLanguage)
                    refreshed = true
                }
            }
            LocaleReconciliationResult(resolution = resolution, didRefreshNotifications = refreshed)
        }
    }

    /**
     * Parses a raw language tag into a canonical supported MountX language code,
     * or returns null if the tag is blank, malformed, or unsupported.
     *
     * Note: Traditional Chinese variants (zh-TW, zh-HK, zh-MO, zh-Hant*) are
     * intentionally rejected so they are never silently mapped to Simplified Chinese.
     */
    fun parseSupportedLanguageOrNull(raw: String?): String? {
        val cleaned = raw?.trim()?.replace('_', '-')?.lowercase(Locale.ROOT) ?: return null
        if (cleaned.isEmpty() || !BCP47_TAG_REGEX.matches(cleaned)) return null

        return when {
            cleaned == "en" || cleaned.startsWith("en-") -> LANGUAGE_ENGLISH
            cleaned == "id" || cleaned.startsWith("id-") ||
                cleaned == "in" || cleaned.startsWith("in-") -> LANGUAGE_INDONESIAN
            cleaned == "zh" || cleaned == "zh-cn" ||
                cleaned == "zh-hans" || cleaned.startsWith("zh-hans-") -> LANGUAGE_SIMPLIFIED_CHINESE
            else -> null
        }
    }

    /**
     * Returns a canonical supported language code, falling back to [DEFAULT_LANGUAGE].
     */
    fun normalizeLanguageTag(raw: String?): String {
        return parseSupportedLanguageOrNull(raw) ?: DEFAULT_LANGUAGE
    }

    /**
     * Strips ISO control and format (including ANSI/BiDi override) characters and truncates
     * untrusted tags before writing them to logs.
     */
    fun sanitizeLogToken(raw: String, maxLen: Int = 32): String {
        return raw.take(maxLen).replace(LOG_STRIP_REGEX, " ")
    }

    /**
     * Picks the first supported MountX language tag from an ordered locale tag list.
     */
    fun resolveSupportedLanguageFromTags(tags: List<String>): String? {
        for (tag in tags) {
            val matched = parseSupportedLanguageOrNull(tag)
            if (matched != null) return matched
        }
        return null
    }

    /**
     * Resolves the effective startup language.
     * Android 13+ per-app system locale overrides stored preferences when set.
     */
    fun resolveEffectiveStartupLanguage(systemAppLocale: String?, storedLanguage: String?): String {
        return parseSupportedLanguageOrNull(systemAppLocale) ?: normalizeLanguageTag(storedLanguage)
    }

    /**
     * Full startup reconciliation across Android 13+ [LocaleManager.applicationLocales],
     * persisted DataStore language preference, legacy sync flag, and OS system locale.
     *
     * - [SystemAppLocaleState.Set]: per-app OS locale wins and marks sync flag true.
     * - [SystemAppLocaleState.Empty] with [systemLocaleSynced] == true: user explicitly reset
     *   MountX to "System default" in Android 13+ System Settings; resolve device system locale.
     * - [SystemAppLocaleState.Empty] with [systemLocaleSynced] == false: legacy upgrade or
     *   fresh/reset state; preserve [storedLanguage].
     * - [SystemAppLocaleState.Unsupported] / [SystemAppLocaleState.Unavailable]: preserve [storedLanguage].
     */
    fun resolveStartupLocale(
        systemState: SystemAppLocaleState,
        storedLanguage: String?,
        systemLocaleSynced: Boolean,
        deviceSystemLanguage: String?
    ): StartupLocaleResolution {
        val normalizedStored = normalizeLanguageTag(storedLanguage)
        return when (systemState) {
            is SystemAppLocaleState.Set -> {
                val canonical = parseSupportedLanguageOrNull(systemState.languageTag) ?: DEFAULT_LANGUAGE
                StartupLocaleResolution(
                    effectiveLanguage = canonical,
                    shouldPersistLanguage = storedLanguage != canonical,
                    shouldPersistSystemLocaleSynced = !systemLocaleSynced,
                    targetSystemLocaleSynced = true
                )
            }
            SystemAppLocaleState.Empty -> {
                if (systemLocaleSynced) {
                    val target = normalizeLanguageTag(deviceSystemLanguage)
                    StartupLocaleResolution(
                        effectiveLanguage = target,
                        shouldPersistLanguage = normalizedStored != target || storedLanguage != target,
                        shouldPersistSystemLocaleSynced = true,
                        targetSystemLocaleSynced = false
                    )
                } else {
                    StartupLocaleResolution(
                        effectiveLanguage = normalizedStored,
                        shouldPersistLanguage = false,
                        shouldPersistSystemLocaleSynced = false,
                        targetSystemLocaleSynced = false
                    )
                }
            }
            SystemAppLocaleState.Unsupported,
            SystemAppLocaleState.Unavailable -> StartupLocaleResolution(
                effectiveLanguage = normalizedStored,
                shouldPersistLanguage = false,
                shouldPersistSystemLocaleSynced = false,
                targetSystemLocaleSynced = systemLocaleSynced
            )
        }
    }

    /**
     * Maps a language tag to its primary and fallback [Locale] pair for Android resource resolution.
     */
    @Suppress("DEPRECATION")
    fun resolveLocalePair(raw: String?): Pair<Locale, Locale> {
        return when (normalizeLanguageTag(raw)) {
            LANGUAGE_INDONESIAN -> Locale("id", "ID") to Locale("in", "ID")
            LANGUAGE_SIMPLIFIED_CHINESE -> Locale.SIMPLIFIED_CHINESE to Locale.US
            else -> Locale.US to Locale.UK
        }
    }

    /**
     * Reads the unmodified OS system locale list (immune to [Locale.setDefault] mutations)
     * and maps it to a supported MountX language tag, defaulting to [DEFAULT_LANGUAGE].
     */
    fun readDeviceSystemLanguage(): String {
        return try {
            val locales = Resources.getSystem().configuration.locales
            val tags = locales.toLanguageTags().split(",").map { it.trim() }.filter { it.isNotEmpty() }
            resolveSupportedLanguageFromTags(tags) ?: DEFAULT_LANGUAGE
        } catch (_: Exception) {
            DEFAULT_LANGUAGE
        }
    }

    /**
     * Reads the Android 13+ per-app locale state via [LocaleManager].
     */
    fun readSystemAppLocaleState(context: Context): SystemAppLocaleState {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return SystemAppLocaleState.Unavailable
        }
        return try {
            val localeManager = context.getSystemService(LocaleManager::class.java)
                ?: return SystemAppLocaleState.Unavailable
            val locales = localeManager.applicationLocales
            if (locales.isEmpty) {
                return SystemAppLocaleState.Empty
            }
            val tags = locales.toLanguageTags().split(",").map { it.trim() }.filter { it.isNotEmpty() }
            val matched = resolveSupportedLanguageFromTags(tags)
            if (matched != null) {
                SystemAppLocaleState.Set(matched)
            } else {
                SystemAppLocaleState.Unsupported
            }
        } catch (_: Exception) {
            SystemAppLocaleState.Unavailable
        }
    }

    /**
     * Reads the Android 13+ per-app locale override via [LocaleManager], if set and supported.
     */
    fun readSystemAppLocale(context: Context): String? {
        return (readSystemAppLocaleState(context) as? SystemAppLocaleState.Set)?.languageTag
    }

    /**
     * Writes the Android 13+ per-app locale override via [LocaleManager].
     * Pass null to clear back to the empty locale list (used when resetting preferences).
     * Returns true when [LocaleManager] was updated (or already matched) on API 33+.
     */
    fun applySystemAppLocale(context: Context, langTag: String?): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        val targetList = if (langTag == null) {
            LocaleList.getEmptyLocaleList()
        } else {
            val canonical = parseSupportedLanguageOrNull(langTag) ?: return false
            LocaleList.forLanguageTags(canonical)
        }
        return try {
            val localeManager = context.getSystemService(LocaleManager::class.java) ?: return false
            if (localeManager.applicationLocales.toLanguageTags() != targetList.toLanguageTags()) {
                localeManager.applicationLocales = targetList
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Reads the synchronous non-sensitive language cache used during cold-start
     * before DataStore finishes its async disk load (especially API 29-32 background starts).
     */
    fun readCachedLanguage(context: Context): String? {
        return try {
            val raw = context.applicationContext
                .getSharedPreferences(CACHE_PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_CACHED_LANGUAGE, null)
            parseSupportedLanguageOrNull(raw)
        } catch (_: Exception) {
            null
        }
    }

    fun readCachedSystemLocaleSynced(context: Context): Boolean {
        return try {
            context.applicationContext
                .getSharedPreferences(CACHE_PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_CACHED_SYSTEM_SYNCED, false)
        } catch (_: Exception) {
            false
        }
    }

    fun writeLocaleCache(context: Context, langTag: String, systemLocaleSynced: Boolean? = null) {
        val canonical = parseSupportedLanguageOrNull(langTag) ?: return
        try {
            val editor = context.applicationContext
                .getSharedPreferences(CACHE_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_CACHED_LANGUAGE, canonical)
            if (systemLocaleSynced != null) {
                editor.putBoolean(KEY_CACHED_SYSTEM_SYNCED, systemLocaleSynced)
            }
            editor.apply()
        } catch (_: Exception) {
        }
    }

    fun writeCachedSystemLocaleSynced(context: Context, synced: Boolean) {
        try {
            context.applicationContext
                .getSharedPreferences(CACHE_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_CACHED_SYSTEM_SYNCED, synced)
                .apply()
        } catch (_: Exception) {
        }
    }

    fun clearLocaleCache(context: Context) {
        try {
            context.applicationContext
                .getSharedPreferences(CACHE_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .apply()
        } catch (_: Exception) {
        }
    }

    /**
     * Returns a copy of [baseConfig] with the normalized MountX locale applied.
     */
    fun applyLocaleToConfig(baseConfig: Configuration, rawLang: String?): Configuration {
        val (locale, fallbackLocale) = resolveLocalePair(rawLang)
        val config = Configuration(baseConfig)
        config.setLocale(locale)
        config.setLocales(LocaleList(locale, fallbackLocale))
        config.setLayoutDirection(locale)
        return config
    }

    /**
     * Applies the normalized MountX locale to [context]'s resources and JVM default locale.
     */
    fun applyLocaleToContext(
        context: Context,
        rawLang: String?,
        baseConfig: Configuration = context.resources.configuration
    ): Configuration {
        val (locale, _) = resolveLocalePair(rawLang)
        Locale.setDefault(locale)

        val config = applyLocaleToConfig(baseConfig, rawLang)
        @Suppress("DEPRECATION")
        context.resources.updateConfiguration(config, context.resources.displayMetrics)
        return config
    }
}
