package app.mountx.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class AppLocaleHelperTest {

    @Test
    fun parseSupportedLanguageAcceptsCanonicalAndValidVariants() {
        assertEquals("en", AppLocaleHelper.parseSupportedLanguageOrNull("en"))
        assertEquals("en", AppLocaleHelper.parseSupportedLanguageOrNull("EN"))
        assertEquals("en", AppLocaleHelper.parseSupportedLanguageOrNull("en-US"))
        assertEquals("en", AppLocaleHelper.parseSupportedLanguageOrNull("en_GB"))

        assertEquals("id", AppLocaleHelper.parseSupportedLanguageOrNull("id"))
        assertEquals("id", AppLocaleHelper.parseSupportedLanguageOrNull("id-ID"))
        assertEquals("id", AppLocaleHelper.parseSupportedLanguageOrNull("id_ID"))
        assertEquals("id", AppLocaleHelper.parseSupportedLanguageOrNull("in"))
        assertEquals("id", AppLocaleHelper.parseSupportedLanguageOrNull("in-ID"))

        assertEquals("zh-CN", AppLocaleHelper.parseSupportedLanguageOrNull("zh"))
        assertEquals("zh-CN", AppLocaleHelper.parseSupportedLanguageOrNull("zh-CN"))
        assertEquals("zh-CN", AppLocaleHelper.parseSupportedLanguageOrNull("zh_cn"))
        assertEquals("zh-CN", AppLocaleHelper.parseSupportedLanguageOrNull("zh-Hans"))
        assertEquals("zh-CN", AppLocaleHelper.parseSupportedLanguageOrNull("zh-Hans-CN"))
        assertEquals("zh-CN", AppLocaleHelper.parseSupportedLanguageOrNull("  zh-CN  "))
    }

    @Test
    fun parseSupportedLanguageRejectsUnsupportedAndMalformedTags() {
        assertNull(AppLocaleHelper.parseSupportedLanguageOrNull(null))
        assertNull(AppLocaleHelper.parseSupportedLanguageOrNull(""))
        assertNull(AppLocaleHelper.parseSupportedLanguageOrNull("   "))
        assertNull(AppLocaleHelper.parseSupportedLanguageOrNull("fr"))
        assertNull(AppLocaleHelper.parseSupportedLanguageOrNull("ja-JP"))
        assertNull(AppLocaleHelper.parseSupportedLanguageOrNull("zh-TW"))
        assertNull(AppLocaleHelper.parseSupportedLanguageOrNull("zh-HK"))
        assertNull(AppLocaleHelper.parseSupportedLanguageOrNull("zh-MO"))
        assertNull(AppLocaleHelper.parseSupportedLanguageOrNull("zh-Hant"))
        assertNull(AppLocaleHelper.parseSupportedLanguageOrNull("zh-Hant-TW"))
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
