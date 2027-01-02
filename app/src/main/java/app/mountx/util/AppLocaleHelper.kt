package app.mountx.util

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * Centralized locale allowlist, normalization, and Android per-app locale sync helper.
 */
object AppLocaleHelper {

    const val DEFAULT_LANGUAGE = "en"
    const val LANGUAGE_ENGLISH = "en"
    const val LANGUAGE_INDONESIAN = "id"
    const val LANGUAGE_SIMPLIFIED_CHINESE = "zh-CN"

    val SUPPORTED_LANGUAGES: List<String> = listOf(
        LANGUAGE_ENGLISH,
        LANGUAGE_INDONESIAN,
        LANGUAGE_SIMPLIFIED_CHINESE
    )

    private val BCP47_TAG_REGEX = Regex("^[a-z]{2,3}(?:-[a-z]{2,4})?(?:-[a-z]{2})?$")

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
     * Reads the Android 13+ per-app locale override via [LocaleManager], if set and supported.
     */
    fun readSystemAppLocale(context: Context): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        return try {
            val localeManager = context.getSystemService(LocaleManager::class.java) ?: return null
            val locales = localeManager.applicationLocales
            if (locales.isEmpty) return null
            val tags = locales.toLanguageTags().split(",").map { it.trim() }.filter { it.isNotEmpty() }
            resolveSupportedLanguageFromTags(tags)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Writes the Android 13+ per-app locale override via [LocaleManager].
     * Pass null to clear back to the empty locale list (used when resetting preferences).
     */
    fun applySystemAppLocale(context: Context, langTag: String?) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val targetList = if (langTag == null) {
            LocaleList.getEmptyLocaleList()
        } else {
            val canonical = parseSupportedLanguageOrNull(langTag) ?: return
            LocaleList.forLanguageTags(canonical)
        }
        try {
            val localeManager = context.getSystemService(LocaleManager::class.java) ?: return
            if (localeManager.applicationLocales.toLanguageTags() != targetList.toLanguageTags()) {
                localeManager.applicationLocales = targetList
            }
        } catch (_: Exception) {
        }
    }

    /**
     * Applies the normalized MountX locale to [context]'s resources and JVM default locale.
     */
    fun applyLocaleToContext(context: Context, rawLang: String?): Configuration {
        val (locale, fallbackLocale) = resolveLocalePair(rawLang)
        Locale.setDefault(locale)

        val config = Configuration(context.resources.configuration)
        config.setLocale(locale)
        config.setLocales(LocaleList(locale, fallbackLocale))
        config.setLayoutDirection(locale)

        @Suppress("DEPRECATION")
        context.resources.updateConfiguration(config, context.resources.displayMetrics)
        return config
    }
}
