package app.mountx.ui.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsImportValidationTest {

    @Test
    fun acceptsValidSdBasePaths() {
        assertTrue(SettingsViewModel.isValidImportedSdBasePath("/data/sdext2"))
        assertTrue(SettingsViewModel.isValidImportedSdBasePath("/dev/mountx/sdext2"))
        assertTrue(SettingsViewModel.isValidImportedSdBasePath("/mnt/media_rw/3339-3331"))
        assertTrue(SettingsViewModel.isValidImportedSdBasePath("/mnt/media_rw/3339-3331/"))
    }

    @Test
    fun rejectsUnsafeOrSystemSdBasePaths() {
        assertFalse(SettingsViewModel.isValidImportedSdBasePath(""))
        assertFalse(SettingsViewModel.isValidImportedSdBasePath("/"))
        assertFalse(SettingsViewModel.isValidImportedSdBasePath("relative/path"))
        assertFalse(SettingsViewModel.isValidImportedSdBasePath("/data/sdext2/../adb"))
        assertFalse(SettingsViewModel.isValidImportedSdBasePath("/data//sdext2"))
        assertFalse(SettingsViewModel.isValidImportedSdBasePath("/data/sdext2;rm -rf /"))
        assertFalse(SettingsViewModel.isValidImportedSdBasePath("/data/sdext2\nFAKE"))
        assertFalse(SettingsViewModel.isValidImportedSdBasePath("/system"))
        assertFalse(SettingsViewModel.isValidImportedSdBasePath("/data/adb/modules"))
        assertFalse(SettingsViewModel.isValidImportedSdBasePath("/data/data/app.mountx"))
    }

    @Test
    fun validatesImportedBlockDevicePaths() {
        assertTrue(SettingsViewModel.isValidImportedBlockDevice("/dev/block/mmcblk1p1"))
        assertTrue(SettingsViewModel.isValidImportedBlockDevice("/dev/block/sda1"))
        assertTrue(SettingsViewModel.isValidImportedBlockDevice("/dev/block/vold/public:179,33"))
        assertFalse(SettingsViewModel.isValidImportedBlockDevice(""))
        assertFalse(SettingsViewModel.isValidImportedBlockDevice("/dev/block/../zero"))
        assertFalse(SettingsViewModel.isValidImportedBlockDevice("/dev/block/mmcblk1p1;id"))
        assertFalse(SettingsViewModel.isValidImportedBlockDevice("/dev/block//sda1"))
        assertFalse(SettingsViewModel.isValidImportedBlockDevice("/etc/passwd"))
    }
}
