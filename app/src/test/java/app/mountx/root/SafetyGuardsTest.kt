package app.mountx.root

import app.mountx.ui.theme.AdaptiveWidthClass
import app.mountx.ui.theme.computeAdaptiveMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafetyGuardsTest {

    @Test
    fun sanitizeVolumeLabelStripsShellMetacharacters() {
        assertEquals("MountX_SD-1", StorageManager.sanitizeVolumeLabel("MountX_SD-1"))
        assertEquals("sdext2rm-rf", StorageManager.sanitizeVolumeLabel("sdext2;rm -rf /"))
        assertEquals("sdext2", StorageManager.sanitizeVolumeLabel("   $\"'`  "))
        assertEquals(15, StorageManager.sanitizeVolumeLabel("ABCDEFGHIJKLMNOPQRST").length)
    }

    @Test
    fun protectedSystemMountBlocksInternalEmmcAndSystemPaths() {
        val mounts = listOf(
            "/dev/block/mmcblk0p66 /data f2fs rw 0 0",
            "/dev/block/mmcblk0p57 /metadata ext4 rw 0 0",
            "/dev/block/vold/public:179,33 /mnt/media_rw/3339-3331 exfat rw 0 0",
            "/dev/block/mmcblk1p1 /data/sdext2 f2fs rw 0 0"
        )
        assertTrue(StorageManager.isProtectedSystemMount("/dev/block/mmcblk0", mounts))
        assertTrue(StorageManager.isProtectedSystemMount("/dev/block/mmcblk0p66", mounts))
        assertTrue(StorageManager.isProtectedSystemMount("/dev/block/mmcblk0p1", mounts))
        assertTrue(StorageManager.isProtectedSystemMount("/etc/passwd", mounts))
        assertFalse(StorageManager.isProtectedSystemMount("/dev/block/mmcblk1p1", mounts))
    }

    @Test
    fun adaptiveMetricsScalesAcrossNarrowStandardTabletAndFontScale() {
        val narrow320 = computeAdaptiveMetrics(widthDp = 320, heightDp = 720, fontScale = 1.0f)
        assertEquals(AdaptiveWidthClass.NARROW, narrow320.widthClass)
        assertTrue(narrow320.stackActionButtons)
        assertEquals(0.96f, narrow320.dialogWidthFraction, 0.001f)

        val rn7OrInfinix360 = computeAdaptiveMetrics(widthDp = 360, heightDp = 820, fontScale = 1.0f)
        assertEquals(AdaptiveWidthClass.NARROW, rn7OrInfinix360.widthClass)
        assertFalse(rn7OrInfinix360.stackActionButtons)

        val scaledFont = computeAdaptiveMetrics(widthDp = 360, heightDp = 820, fontScale = 1.3f)
        assertTrue(scaledFont.stackActionButtons)

        val standard = computeAdaptiveMetrics(widthDp = 411, heightDp = 915, fontScale = 1.0f)
        assertEquals(AdaptiveWidthClass.COMPACT, standard.widthClass)

        val tablet = computeAdaptiveMetrics(widthDp = 840, heightDp = 600, fontScale = 1.0f)
        assertEquals(AdaptiveWidthClass.EXPANDED, tablet.widthClass)
        assertTrue(tablet.isLandscape)
        assertEquals(0.62f, tablet.dialogWidthFraction, 0.001f)
    }
}
