package app.mountx.root

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModuleSyncLogicTest {

    @Test
    fun syncsWhenModuleVersionCodeIsOlderThanApp() {
        assertTrue(
            ModuleManager.shouldSyncBundledModule(
                installedVersionCode = 20250,
                currentVersionCode = 20300,
                binExists = true,
                bundledSizes = mapOf("service.sh" to 100L),
                installedSizes = mapOf("service.sh" to 100L)
            )
        )
    }

    @Test
    fun neverDowngradesWhenFlashedModuleIsNewerThanApp() {
        assertFalse(
            ModuleManager.shouldSyncBundledModule(
                installedVersionCode = 20301,
                currentVersionCode = 20300,
                binExists = true,
                bundledSizes = mapOf("service.sh" to 100L),
                installedSizes = mapOf("service.sh" to 200L),
                bundledHashes = mapOf("service.sh" to "aaa"),
                installedHashes = mapOf("service.sh" to "bbb")
            )
        )
    }

    @Test
    fun syncsOnSameVersionWhenSha256DiffersEvenWithEqualSize() {
        assertTrue(
            ModuleManager.shouldSyncBundledModule(
                installedVersionCode = 20300,
                currentVersionCode = 20300,
                binExists = true,
                bundledSizes = mapOf("service.sh" to 1000L),
                installedSizes = mapOf("service.sh" to 1000L),
                bundledHashes = mapOf("service.sh" to "1111"),
                installedHashes = mapOf("service.sh" to "2222")
            )
        )
    }

    @Test
    fun skipsSyncWhenVersionAndHashesMatchAndBinariesExist() {
        assertFalse(
            ModuleManager.shouldSyncBundledModule(
                installedVersionCode = 20300,
                currentVersionCode = 20300,
                binExists = true,
                bundledSizes = mapOf("service.sh" to 1000L),
                installedSizes = mapOf("service.sh" to 1000L),
                bundledHashes = mapOf("service.sh" to "abcd"),
                installedHashes = mapOf("service.sh" to "abcd")
            )
        )
    }

    @Test
    fun syncsWhenRequiredModuleBinaryOrScriptIsMissing() {
        assertTrue(
            ModuleManager.shouldSyncBundledModule(
                installedVersionCode = 20300,
                currentVersionCode = 20300,
                binExists = false,
                bundledSizes = mapOf("service.sh" to 1000L),
                installedSizes = mapOf("service.sh" to 1000L)
            )
        )
    }
}
