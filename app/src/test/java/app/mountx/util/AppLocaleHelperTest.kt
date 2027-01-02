package app.mountx.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex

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

    @Test
    fun shouldReconcileOnConfigurationChangeDetectsOnlyLocaleTransitionsAndMissingCache() {
        assertTrue(
            AppLocaleHelper.shouldReconcileOnConfigurationChange(
                previousSystemState = AppLocaleHelper.SystemAppLocaleState.Set("en"),
                currentSystemState = AppLocaleHelper.SystemAppLocaleState.Set("zh-CN"),
                cachedLanguage = "en"
            )
        )
        assertTrue(
            AppLocaleHelper.shouldReconcileOnConfigurationChange(
                previousSystemState = AppLocaleHelper.SystemAppLocaleState.Set("zh-CN"),
                currentSystemState = AppLocaleHelper.SystemAppLocaleState.Empty,
                cachedLanguage = "zh-CN"
            )
        )
        assertTrue(
            AppLocaleHelper.shouldReconcileOnConfigurationChange(
                previousSystemState = AppLocaleHelper.SystemAppLocaleState.Empty,
                currentSystemState = AppLocaleHelper.SystemAppLocaleState.Set("id"),
                cachedLanguage = "en"
            )
        )
        assertTrue(
            AppLocaleHelper.shouldReconcileOnConfigurationChange(
                previousSystemState = AppLocaleHelper.SystemAppLocaleState.Unavailable,
                currentSystemState = AppLocaleHelper.SystemAppLocaleState.Unavailable,
                cachedLanguage = null
            )
        )
        assertFalse(
            AppLocaleHelper.shouldReconcileOnConfigurationChange(
                previousSystemState = AppLocaleHelper.SystemAppLocaleState.Set("zh-CN"),
                currentSystemState = AppLocaleHelper.SystemAppLocaleState.Set("zh-CN"),
                cachedLanguage = "zh-CN"
            )
        )
        assertFalse(
            AppLocaleHelper.shouldReconcileOnConfigurationChange(
                previousSystemState = AppLocaleHelper.SystemAppLocaleState.Unavailable,
                currentSystemState = AppLocaleHelper.SystemAppLocaleState.Unavailable,
                cachedLanguage = "id"
            )
        )
    }

    @Test
    fun reconcileLocaleWithStoreRefreshesOnceOnOsChangeAndReset() = runBlocking {
        val mutex = Mutex()
        var storedLang = "en"
        var synced = true
        var cachedLang = "en"
        var cachedSynced = true
        val refreshes = mutableListOf<String>()
        val persists = mutableListOf<Pair<String, Boolean>>()

        suspend fun runOnce(
            state: AppLocaleHelper.SystemAppLocaleState,
            deviceLang: String = "en"
        ) = AppLocaleHelper.reconcileLocaleWithStore(
            mutex = mutex,
            systemState = state,
            deviceSystemLanguage = deviceLang,
            readStoredLanguage = { storedLang },
            readSystemLocaleSynced = { synced },
            persistLocale = { lang, isSynced ->
                storedLang = lang
                synced = isSynced
                cachedLang = lang
                cachedSynced = isSynced
                persists += lang to isSynced
            },
            writeCache = { lang, isSynced ->
                cachedLang = lang
                cachedSynced = isSynced
            },
            applyContextAndRefreshNotifications = { lang -> refreshes += lang }
        )

        // 1. OS per-app locale change (en -> zh-CN) refreshes once
        val first = runOnce(AppLocaleHelper.SystemAppLocaleState.Set("zh-CN"))
        assertTrue(first!!.didRefreshNotifications)
        assertEquals(listOf("zh-CN" to true), persists)
        assertEquals(listOf("zh-CN"), refreshes)

        // 2. Subsequent MainActivity reconciliation sees stored == zh-CN -> no duplicate refresh
        val duplicate = runOnce(AppLocaleHelper.SystemAppLocaleState.Set("zh-CN"))
        assertFalse(duplicate!!.didRefreshNotifications)
        assertEquals(listOf("zh-CN" to true), persists)
        assertEquals(listOf("zh-CN"), refreshes)

        // 3. OS reset to System default while device locale is id -> persists ("id", false) and refreshes once
        val reset = runOnce(AppLocaleHelper.SystemAppLocaleState.Empty, deviceLang = "id")
        assertTrue(reset!!.didRefreshNotifications)
        assertEquals("id", storedLang)
        assertFalse(synced)
        assertEquals(listOf("zh-CN" to true, "id" to false), persists)
        assertEquals(listOf("zh-CN", "id"), refreshes)

        // 4. SettingsViewModel.resetSettings() window (Empty, stored=en, synced=false, device=id)
        storedLang = "en"
        synced = false
        val postReset = runOnce(AppLocaleHelper.SystemAppLocaleState.Empty, deviceLang = "id")
        assertFalse(postReset!!.didRefreshNotifications)
        assertEquals("en", storedLang)
        assertFalse(synced)
        assertEquals(2, persists.size)
        assertEquals(2, refreshes.size)

        // 5. SettingsViewModel.applyLanguageInternal() window (Set("zh-CN"), stored="zh-CN", synced=false)
        storedLang = "zh-CN"
        synced = false
        val inAppWindow = runOnce(AppLocaleHelper.SystemAppLocaleState.Set("zh-CN"), deviceLang = "id")
        assertFalse(inAppWindow!!.didRefreshNotifications)
        assertTrue(synced)
        assertEquals(listOf("zh-CN" to true, "id" to false, "zh-CN" to true), persists)
        assertEquals(2, refreshes.size)
        assertEquals("zh-CN", cachedLang)
        assertTrue(cachedSynced)
    }

    @Test
    fun reconcileLocaleWithStoreCompletesRefreshWhenCallerCancelledAndSerializesRaces() = runBlocking {
        // 1. Cancellation after commit still finishes context update & notification refresh
        val cancelMutex = Mutex()
        val persistStarted = CompletableDeferred<Unit>()
        val allowPersistFinish = CompletableDeferred<Unit>()
        var storedLang = "en"
        var synced = true
        val refreshedAfterCancel = mutableListOf<String>()

        val job = launch(Dispatchers.Default) {
            AppLocaleHelper.reconcileLocaleWithStore(
                mutex = cancelMutex,
                systemState = AppLocaleHelper.SystemAppLocaleState.Set("zh-CN"),
                deviceSystemLanguage = "en",
                readStoredLanguage = { storedLang },
                readSystemLocaleSynced = { synced },
                persistLocale = { lang, isSynced ->
                    persistStarted.complete(Unit)
                    allowPersistFinish.await()
                    storedLang = lang
                    synced = isSynced
                },
                writeCache = { _, _ -> },
                applyContextAndRefreshNotifications = { lang ->
                    refreshedAfterCancel += lang
                }
            )
        }
        persistStarted.await()
        job.cancel(CancellationException("Activity destroyed during locale transition"))
        allowPersistFinish.complete(Unit)
        job.join()

        assertTrue(job.isCancelled)
        assertEquals("zh-CN", storedLang)
        assertTrue(synced)
        assertEquals(listOf("zh-CN"), refreshedAfterCancel)

        // 2. Concurrent MountXApp + MainActivity race executes persist & refresh exactly once
        val raceMutex = Mutex()
        val firstEntered = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        var raceStored = "en"
        var raceSynced = true
        var persistCount = 0
        var refreshCount = 0

        suspend fun raceCall() = AppLocaleHelper.reconcileLocaleWithStore(
            mutex = raceMutex,
            systemState = AppLocaleHelper.SystemAppLocaleState.Set("id"),
            deviceSystemLanguage = "en",
            readStoredLanguage = { raceStored },
            readSystemLocaleSynced = { raceSynced },
            persistLocale = { lang, isSynced ->
                persistCount++
                firstEntered.complete(Unit)
                releaseFirst.await()
                raceStored = lang
                raceSynced = isSynced
            },
            writeCache = { _, _ -> },
            applyContextAndRefreshNotifications = {
                refreshCount++
            }
        )

        val a = async(Dispatchers.Default) { raceCall() }
        firstEntered.await()
        val b = async(Dispatchers.Default) { raceCall() }
        releaseFirst.complete(Unit)
        val resA = a.await()!!
        val resB = b.await()!!

        assertEquals(1, persistCount)
        assertEquals(1, refreshCount)
        assertTrue(resA.didRefreshNotifications xor resB.didRefreshNotifications)
        assertEquals("id", raceStored)
        assertTrue(raceSynced)
    }

    @Test
    fun reconcileLocaleWithStoreAbortsOnNullStoreReadAndHandlesColdStartCacheMiss() = runBlocking {
        var persisted = false
        var refreshed = mutableListOf<String>()

        val aborted = AppLocaleHelper.reconcileLocaleWithStore(
            mutex = Mutex(),
            systemState = AppLocaleHelper.SystemAppLocaleState.Set("zh-CN"),
            deviceSystemLanguage = "en",
            readStoredLanguage = { null },
            readSystemLocaleSynced = { true },
            persistLocale = { _, _ -> persisted = true },
            writeCache = { _, _ -> },
            applyContextAndRefreshNotifications = { lang -> refreshed += lang }
        )
        assertNull(aborted)
        assertFalse(persisted)
        assertTrue(refreshed.isEmpty())

        // Cold-start cache miss: initialResolution was "en", DataStore has "id", synced=false
        val cacheMiss = AppLocaleHelper.reconcileLocaleWithStore(
            mutex = Mutex(),
            systemState = AppLocaleHelper.SystemAppLocaleState.Empty,
            deviceSystemLanguage = "en",
            readStoredLanguage = { "id" },
            readSystemLocaleSynced = { false },
            persistLocale = { _, _ -> persisted = true },
            writeCache = { _, _ -> },
            applyContextAndRefreshNotifications = { lang -> refreshed += lang },
            shouldRefreshNotifications = { it.shouldPersistLanguage || it.effectiveLanguage != "en" }
        )
        assertFalse(persisted)
        assertTrue(cacheMiss!!.didRefreshNotifications)
        assertEquals(listOf("id"), refreshed)
    }
}
