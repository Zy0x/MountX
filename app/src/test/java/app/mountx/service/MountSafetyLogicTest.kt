package app.mountx.service

import app.mountx.data.model.AppEntry
import app.mountx.data.model.MountPointCategory
import app.mountx.data.model.MountPointConfig
import app.mountx.data.model.MountStatus
import app.mountx.root.ToolchainManager
import app.mountx.util.UpdateChecker
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MountSafetyLogicTest {

    private fun sampleApp(
        pkg: String,
        status: MountStatus,
        sourcePath: String,
        diskUuid: String? = null,
        isEnabled: Boolean = true
    ): AppEntry {
        return AppEntry(
            packageName = pkg,
            displayName = pkg,
            mountStatus = status,
            isEnabled = isEnabled,
            mountPoints = listOf(
                MountPointConfig(
                    id = "ext_$pkg",
                    category = MountPointCategory.EXTERNAL_DATA,
                    sourcePath = sourcePath,
                    targetPath = "/data/media/0/Android/data/$pkg",
                    enabled = true,
                    diskUuid = diskUuid
                )
            )
        )
    }

    @Test
    fun unmountedAppIsNeverTargetedOnDetachOrDiskError() {
        val unmounted = sampleApp("com.example.game", MountStatus.UNMOUNTED, "/data/sdext2/MountX/Android/data/com.example.game")
        assertFalse(SystemSyncMonitor.isGameDependentOnDetachedPath(unmounted, "/data/sdext2", "/data/sdext2"))
        assertFalse(SystemSyncMonitor.isGameDependentOnDetachedPath(unmounted, "/data/sdext2", ""))
    }

    @Test
    fun appOnDifferentPartitionIsNotTargetedOnOtherDiskDetach() {
        val onPartA = sampleApp("com.example.a", MountStatus.MOUNTED, "/mnt/media_rw/3339-3331/Android/data/com.example.a", diskUuid = "3339-3331")
        assertFalse(SystemSyncMonitor.isGameDependentOnDetachedPath(onPartA, "/data/sdext2", "/mnt/media_rw/3339-33310", detachedUuid = "3339-33310"))
        assertFalse(SystemSyncMonitor.isGameDependentOnDetachedPath(onPartA, "/data/sdext2", "/data/sdext2"))
        assertTrue(SystemSyncMonitor.isGameDependentOnDetachedPath(onPartA, "/data/sdext2", "/mnt/media_rw/3339-3331", detachedUuid = "3339-3331"))
    }

    @Test
    fun onlyDiskDetachedEnabledAppsAutoRemountOnConnect() {
        val detached = sampleApp("com.example.detached", MountStatus.DISK_DETACHED, "/data/sdext2/a", isEnabled = true)
        val unmounted = sampleApp("com.example.unmounted", MountStatus.UNMOUNTED, "/data/sdext2/b", isEnabled = true)
        val disabled = sampleApp("com.example.disabled", MountStatus.DISK_DETACHED, "/data/sdext2/c", isEnabled = false)
        assertTrue(SystemSyncMonitor.shouldAutoRemountOnConnect(detached))
        assertFalse(SystemSyncMonitor.shouldAutoRemountOnConnect(unmounted))
        assertFalse(SystemSyncMonitor.shouldAutoRemountOnConnect(disabled))
    }

    @Test
    fun updateCheckerComparesRcAndReleaseVersionsProperly() {
        assertTrue(UpdateChecker.isNewerVersion("2.3.0", "2.3.0-rc1"))
        assertTrue(UpdateChecker.isNewerVersion("2.3.0-rc2", "2.3.0-rc1"))
        assertTrue(UpdateChecker.isNewerVersion("2.3.1", "2.3.0-rc1"))
        assertFalse(UpdateChecker.isNewerVersion("2.3.0-rc1", "2.3.0"))
        assertFalse(UpdateChecker.isNewerVersion("2.3.0", "2.3.0"))
    }

    @Test
    fun toolchainAllowlistExcludesNonCliJniLibraries() {
        assertTrue("libbusybox.so" in ToolchainManager.ALLOWED_NATIVE_TOOLS)
        assertTrue("libparted.so" in ToolchainManager.ALLOWED_NATIVE_TOOLS)
        assertTrue("libsgdisk.so" in ToolchainManager.ALLOWED_NATIVE_TOOLS)
        assertFalse("libandroidx.graphics.path.so" in ToolchainManager.ALLOWED_NATIVE_TOOLS)
        assertFalse("libdatastore_shared_counter.so" in ToolchainManager.ALLOWED_NATIVE_TOOLS)
    }
}
