package app.mountx.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class AppLocaleHelperTest {

    @Test
    fun parseSupportedLanguageAcceptsCanonicalAndValidVariants() {
        assertEquals("en", AppLocaleHelper.parseSupportedLanguageOrNull("en"))
        assertEquals("en", AppLocaleHelper.parseSupportedLanguageOrNull("EN"))
        assertEquals("en", AppLocaleHelper.parseSupportedLanguageOrNull("en-US"))
        assertEquals("en", AppLocaleHelper.parseSupportedLanguageOrNull("en_GB"))
        assertEquals("en", AppLocaleHelper.parseSupportedLanguageOrNull("en-001"))
        assertEquals("en", AppLocaleHelper.parseSupportedLanguageOrNull("en-Latn-US"))

        assertEquals("id", AppLocaleHelper.parseSupportedLanguageOrNull("id"))
        assertEquals("id", AppLocaleHelper.parseSupportedLanguageOrNull("id-ID"))
        assertEquals("id", AppLocaleHelper.parseSupportedLanguageOrNull("id_ID"))
        assertEquals("id", AppLocaleHelper.parseSupportedLanguageOrNull("in"))
        assertEquals("id", AppLocaleHelper.parseSupportedLanguageOrNull("in-ID"))
        assertEquals("id", AppLocaleHelper.parseSupportedLanguageOrNull("id-Latn-ID"))

        assertEquals("zh-CN", AppLocaleHelper.parseSupportedLanguageOrNull("zh"))
        assertEquals("zh-CN", AppLocaleHelper.parseSupportedLanguageOrNull("zh-CN"))
        assertEquals("zh-CN", AppLocaleHelper.parseSupportedLanguageOrNull("zh_cn"))
        assertEquals("zh-CN", AppLocaleHelper.parseSupportedLanguageOrNull("zh-Hans"))
        assertEquals("zh-CN", AppLocaleHelper.parseSupportedLanguageOrNull("zh-Hans-CN"))
        assertEquals("zh-CN", AppLocaleHelper.parseSupportedLanguageOrNull("zh-Hans-001"))
        assertEquals("zh-CN", AppLocaleHelper.parseSupportedLanguageOrNull("  zh-CN  "))
    }

    @Test
    fun parseSupportedLanguageRejectsUnsupportedAndMalformedTags() {
        assertNull(AppLocaleHelper.parseSupportedLanguageOrNull(null))
        assertNull(AppLocaleHelper.parseSupportedLanguageOrNull(""))
        assertNull(AppLocaleHelper.parseSupportedLanguageOrNull("   "))
        assertNull(AppLocaleHelper.parseSupportedLanguageOrNull("null"))
        assertNull(AppLocaleHelper.parseSupportedLanguageOrNull("fr"))
        assertNull(AppLocaleHelper.parseSupportedLanguageOrNull("ja-JP"))
        assertNull(AppLocaleHelper.parseSupportedLanguageOrNull("zh-TW"))
        assertNull(AppLocaleHelper.parseSupportedLanguageOrNull("zh-HK"))
        assertNull(AppLocaleHelper.parseSupportedLanguageOrNull("zh-MO"))
        assertNull(AppLocaleHelper.parseSupportedLanguageOrNull("zh-Hant"))
        assertNull(AppLocaleHelper.parseSupportedLanguageOrNull("zh-Hant-TW"))
        assertNull(AppLocaleHelper.parseSupportedLanguageOrNull("en-foo"))
        assertNull(AppLocaleHelper.parseSupportedLanguageOrNull("en-ab-cd"))
        assertNull(AppLocaleHelper.parseSupportedLanguageOrNull("zh-1234"))
        assertNull(AppLocaleHelper.parseSupportedLanguageOrNull("en-us;rm -rf /"))
        assertNull(AppLocaleHelper.parseSupportedLanguageOrNull("../../etc/passwd"))
        assertNull(AppLocaleHelper.parseSupportedLanguageOrNull("en\nid"))
        assertNull(AppLocaleHelper.parseSupportedLanguageOrNull("invalid_tag_123"))
    }

    @Test
    fun normalizeAndStartupResolutionHandleFallbacksAndPrecedence() {
        assertEquals("en", AppLocaleHelper.normalizeLanguageTag(null))
        assertEquals("en", AppLocaleHelper.normalizeLanguageTag("fr-FR"))
        assertEquals("zh-CN", AppLocaleHelper.normalizeLanguageTag("zh-Hans-CN"))
        assertEquals("id", AppLocaleHelper.normalizeLanguageTag("in_ID"))

        // System per-app locale overrides stored preference
        assertEquals("zh-CN", AppLocaleHelper.resolveEffectiveStartupLanguage("zh-CN", "id"))
        assertEquals("id", AppLocaleHelper.resolveEffectiveStartupLanguage("id-ID", "zh-CN"))
        // Unsupported/empty system locale falls back to stored preference, then default EN
        assertEquals("zh-CN", AppLocaleHelper.resolveEffectiveStartupLanguage(null, "zh-CN"))
        assertEquals("id", AppLocaleHelper.resolveEffectiveStartupLanguage("zh-TW", "id"))
        assertEquals("en", AppLocaleHelper.resolveEffectiveStartupLanguage(null, "fr"))
        assertEquals("en", AppLocaleHelper.resolveEffectiveStartupLanguage(null, null))
    }

    @Test
    fun resolveStartupLocaleHandlesSystemDefaultResetAndLegacyUpgrades() {
        // 1. Android 13+ per-app locale set overrides stored pref and marks synced=true
        val setOverride = AppLocaleHelper.resolveStartupLocale(
            systemState = AppLocaleHelper.SystemAppLocaleState.Set("zh-CN"),
            storedLanguage = "id",
            systemLocaleSynced = false,
            deviceSystemLanguage = "en"
        )
        assertEquals("zh-CN", setOverride.effectiveLanguage)
        assertTrue(setOverride.shouldPersistLanguage)
        assertTrue(setOverride.shouldPersistSystemLocaleSynced)
        assertTrue(setOverride.targetSystemLocaleSynced)

        // 2. Android 13+ per-app locale matches stored pref and synced=true -> no redundant write
        val setMatching = AppLocaleHelper.resolveStartupLocale(
            systemState = AppLocaleHelper.SystemAppLocaleState.Set("id"),
            storedLanguage = "id",
            systemLocaleSynced = true,
            deviceSystemLanguage = "en"
        )
        assertEquals("id", setMatching.effectiveLanguage)
        assertFalse(setMatching.shouldPersistLanguage)
        assertFalse(setMatching.shouldPersistSystemLocaleSynced)
        assertTrue(setMatching.targetSystemLocaleSynced)

        // 3. Previously synced, now empty -> user explicitly chose System default in OS Settings
        val resetToId = AppLocaleHelper.resolveStartupLocale(
            systemState = AppLocaleHelper.SystemAppLocaleState.Empty,
            storedLanguage = "zh-CN",
            systemLocaleSynced = true,
            deviceSystemLanguage = "id"
        )
        assertEquals("id", resetToId.effectiveLanguage)
        assertTrue(resetToId.shouldPersistLanguage)
        assertTrue(resetToId.shouldPersistSystemLocaleSynced)
        assertFalse(resetToId.targetSystemLocaleSynced)

        // 4. Previously synced, now empty, unsupported device locale -> falls back to EN
        val resetToUnsupported = AppLocaleHelper.resolveStartupLocale(
            systemState = AppLocaleHelper.SystemAppLocaleState.Empty,
            storedLanguage = "zh-CN",
            systemLocaleSynced = true,
            deviceSystemLanguage = "fr-FR"
        )
        assertEquals("en", resetToUnsupported.effectiveLanguage)
        assertTrue(resetToUnsupported.shouldPersistLanguage)
        assertTrue(resetToUnsupported.shouldPersistSystemLocaleSynced)
        assertFalse(resetToUnsupported.targetSystemLocaleSynced)

        // 5. Legacy v2.3.0 upgrade (empty LocaleManager, synced=false) -> preserves stored language
        val legacyUpgrade = AppLocaleHelper.resolveStartupLocale(
            systemState = AppLocaleHelper.SystemAppLocaleState.Empty,
            storedLanguage = "id",
            systemLocaleSynced = false,
            deviceSystemLanguage = "en"
        )
        assertEquals("id", legacyUpgrade.effectiveLanguage)
        assertFalse(legacyUpgrade.shouldPersistLanguage)
        assertFalse(legacyUpgrade.shouldPersistSystemLocaleSynced)
        assertFalse(legacyUpgrade.targetSystemLocaleSynced)

        // 6. Unsupported / unavailable LocaleManager preserves stored preference and sync flag
        val unsupported = AppLocaleHelper.resolveStartupLocale(
            systemState = AppLocaleHelper.SystemAppLocaleState.Unsupported,
            storedLanguage = "zh-CN",
            systemLocaleSynced = true,
            deviceSystemLanguage = "en"
        )
        assertEquals("zh-CN", unsupported.effectiveLanguage)
        assertFalse(unsupported.shouldPersistLanguage)
        assertFalse(unsupported.shouldPersistSystemLocaleSynced)
        assertTrue(unsupported.targetSystemLocaleSynced)

        val unavailable = AppLocaleHelper.resolveStartupLocale(
            systemState = AppLocaleHelper.SystemAppLocaleState.Unavailable,
            storedLanguage = "id",
            systemLocaleSynced = false,
            deviceSystemLanguage = "en"
        )
        assertEquals("id", unavailable.effectiveLanguage)
        assertFalse(unavailable.shouldPersistLanguage)
        assertFalse(unavailable.shouldPersistSystemLocaleSynced)
        assertFalse(unavailable.targetSystemLocaleSynced)

        // 7. In-app SettingsViewModel recreation window: language already persisted, sync flag pending
        // -> must not set shouldPersistLanguage so MainActivity does not duplicate notification refresh
        val inAppRecreationWindow = AppLocaleHelper.resolveStartupLocale(
            systemState = AppLocaleHelper.SystemAppLocaleState.Set("zh-CN"),
            storedLanguage = "zh-CN",
            systemLocaleSynced = false,
            deviceSystemLanguage = "en"
        )
        assertEquals("zh-CN", inAppRecreationWindow.effectiveLanguage)
        assertFalse(inAppRecreationWindow.shouldPersistLanguage)
        assertTrue(inAppRecreationWindow.shouldPersistSystemLocaleSynced)
        assertTrue(inAppRecreationWindow.targetSystemLocaleSynced)

        // 8. Reset to System default when OS locale already matches stored language
        // -> clears sync flag without triggering a redundant notification refresh
        val resetMatchingDevice = AppLocaleHelper.resolveStartupLocale(
            systemState = AppLocaleHelper.SystemAppLocaleState.Empty,
            storedLanguage = "en",
            systemLocaleSynced = true,
            deviceSystemLanguage = "en"
        )
        assertEquals("en", resetMatchingDevice.effectiveLanguage)
        assertFalse(resetMatchingDevice.shouldPersistLanguage)
        assertTrue(resetMatchingDevice.shouldPersistSystemLocaleSynced)
        assertFalse(resetMatchingDevice.targetSystemLocaleSynced)

        // 9. Reset to System default with legacy non-canonical stored tag ("in" vs "id")
        val resetCanonicalizesLegacyTag = AppLocaleHelper.resolveStartupLocale(
            systemState = AppLocaleHelper.SystemAppLocaleState.Empty,
            storedLanguage = "in",
            systemLocaleSynced = true,
            deviceSystemLanguage = "id"
        )
        assertEquals("id", resetCanonicalizesLegacyTag.effectiveLanguage)
        assertTrue(resetCanonicalizesLegacyTag.shouldPersistLanguage)
        assertTrue(resetCanonicalizesLegacyTag.shouldPersistSystemLocaleSynced)
        assertFalse(resetCanonicalizesLegacyTag.targetSystemLocaleSynced)
    }

    @Test
    fun sanitizeLogTokenStripsControlAndBidiCharsAndTruncates() {
        val raw = "fr\u001b[31m\r\n\t\u0000\u202eFAKE_" + "x".repeat(40)
        val sanitized = AppLocaleHelper.sanitizeLogToken(raw, maxLen = 32)
        assertEquals(32, sanitized.length)
        assertFalse(sanitized.any { Character.isISOControl(it) })
        assertFalse(sanitized.contains('\u202e'))
    }

    @Test
    fun resolveSupportedLanguageFromOrderedTagsPicksFirstMatch() {
        assertEquals("zh-CN", AppLocaleHelper.resolveSupportedLanguageFromTags(listOf("fr-FR", "zh-CN", "id")))
        assertEquals("id", AppLocaleHelper.resolveSupportedLanguageFromTags(listOf("zh-TW", "in-ID", "en")))
        assertNull(AppLocaleHelper.resolveSupportedLanguageFromTags(listOf("fr", "de", "zh-Hant-TW")))
        assertNull(AppLocaleHelper.resolveSupportedLanguageFromTags(emptyList()))
    }

    @Test
    fun resolveLocalePairMapsEachSupportedLanguage() {
        val (enPrimary, enFallback) = AppLocaleHelper.resolveLocalePair("en")
        assertEquals(Locale.US, enPrimary)
        assertEquals(Locale.UK, enFallback)

        val (idPrimary, idFallback) = AppLocaleHelper.resolveLocalePair("id")
        assertEquals("id", idPrimary.language)
        assertEquals("ID", idPrimary.country)
        assertEquals("ID", idFallback.country)

        val (zhPrimary, zhFallback) = AppLocaleHelper.resolveLocalePair("zh-CN")
        assertEquals(Locale.SIMPLIFIED_CHINESE, zhPrimary)
        assertEquals(Locale.US, zhFallback)

        val (badPrimary, badFallback) = AppLocaleHelper.resolveLocalePair("xx-YY")
        assertEquals(Locale.US, badPrimary)
        assertEquals(Locale.UK, badFallback)
    }
}
