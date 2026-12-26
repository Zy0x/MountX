package app.mountx.root

import app.mountx.ui.theme.AdaptiveWidthClass
import app.mountx.ui.theme.MountXDisplayScale
import app.mountx.ui.theme.computeAdaptiveMetrics
import app.mountx.util.UpdateChecker
import androidx.compose.ui.unit.Density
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

    @Test
    fun displayScaleIgnoresExtremeOsDpiOverridesAndScalesTablets() {
        // 1080x2340 phone with aggressive high DPI (540 dpi -> 3.375f) vs low DPI (300 dpi -> 1.875f)
        val highDpi = MountXDisplayScale.computeDensityFromPixels(1080, 2340, Density(3.375f, 1.0f), MountXDisplayScale.MODE_STABILIZED)
        val lowDpi = MountXDisplayScale.computeDensityFromPixels(1080, 2340, Density(1.875f, 1.0f), MountXDisplayScale.MODE_STABILIZED)
        val landscape = MountXDisplayScale.computeDensityFromPixels(2340, 1080, Density(3.375f, 1.0f), MountXDisplayScale.MODE_STABILIZED)

        // Identical stabilized density regardless of OS DPI or orientation
        assertEquals(1080f / MountXDisplayScale.PHONE_REF_SHORT_SIDE_DP, highDpi.density, 0.001f)
        assertEquals(highDpi.density, lowDpi.density, 0.0001f)
        assertEquals(highDpi.density, landscape.density, 0.0001f)

        // Font scale clamped safely for stabilized mode
        val hugeFont = MountXDisplayScale.computeDensityFromPixels(1080, 2340, Density(2.625f, 2.2f), MountXDisplayScale.MODE_STABILIZED)
        assertEquals(1.50f, hugeFont.fontScale, 0.001f)

        // Genuine tablet stays roomy using tablet baseline (680dp)
        val tablet = MountXDisplayScale.computeDensityFromPixels(1600, 2560, Density(2.0f, 1.0f), MountXDisplayScale.MODE_STABILIZED)
        assertEquals(1600f / MountXDisplayScale.TABLET_REF_SHORT_SIDE_DP, tablet.density, 0.001f)

        // System mode clamps extreme phone density so logical width stays within 360..480dp
        val clampedHigh = MountXDisplayScale.computeDensityFromPixels(1080, 2340, Density(4.0f, 1.0f), MountXDisplayScale.MODE_SYSTEM)
        assertEquals(1080f / 360f, clampedHigh.density, 0.001f)
        val clampedLow = MountXDisplayScale.computeDensityFromPixels(1080, 2340, Density(1.5f, 1.0f), MountXDisplayScale.MODE_SYSTEM)
        assertEquals(1080f / 480f, clampedLow.density, 0.001f)
    }

    @Test
    fun updateUrlTrustAndIoPresetParityMatchModuleService() {
        assertTrue(UpdateChecker.isTrustedUpdateUrl("https://github.com/Zy0x/MountX/releases/download/v2.3.0/MountX-v2.3.0.apk"))
        assertTrue(UpdateChecker.isTrustedUpdateUrl("https://objects.githubusercontent.com/github-production-release-asset-2e65be/abc.apk"))
        assertTrue(UpdateChecker.isTrustedUpdateUrl("https://release-assets.githubusercontent.com/assets/MountX.apk"))
        assertFalse(UpdateChecker.isTrustedUpdateUrl("http://github.com/Zy0x/MountX/releases/download/v2.3.0/MountX.apk"))
        assertFalse(UpdateChecker.isTrustedUpdateUrl("https://github.com/evil/MountX/releases/download/v2.3.0/MountX.apk"))
        assertFalse(UpdateChecker.isTrustedUpdateUrl("https://example.com/MountX.apk"))

        assertEquals(24, StorageManager.resolveIoReadExpireMs(64))
        assertEquals(50, StorageManager.resolveIoReadExpireMs(256))
        assertEquals(250, StorageManager.IOSCHED_WRITE_EXPIRE_MS)
        assertEquals(2, StorageManager.IOSCHED_WRITES_STARVED)
        assertEquals(64, StorageManager.IOSCHED_FIFO_BATCH)
    }
}
