package app.mountx.service

import app.mountx.data.model.GameEntry
import app.mountx.data.model.MountMode
import app.mountx.data.model.MountPointCategory
import app.mountx.data.model.MountPointConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MountNotificationDiskMatchTest {

    @Test
    fun ignoresInternalDmSubmountInsideGenshinFolder() {
        val sampleMounts = listOf(
            "/dev/block/dm-2 /mnt/runtime/full/emulated/0/Android/data/com.miHoYo.GenshinImpact/files/UnityShaderBin f2fs rw 0 0",
            "/dev/block/dm-2 /storage/emulated/0/Android/data/com.miHoYo.GenshinImpact/files/NativeFileCache f2fs rw 0 0",
            "/dev/block/mmcblk0p3 /data/sdext2 f2fs rw 0 0",
            "/dev/block/mmcblk0p3 /mnt/runtime/default/emulated/0/Android/data/com.HoYoverse.hkrpgoversea f2fs rw 0 0",
            "/dev/block/mmcblk0p3 /mnt/user/0/emulated/0/Android/data/com.miHoYo.GenshinImpact f2fs rw 0 0"
        )
        val entries = MountNotificationManager.parseBlockMountEntries(sampleMounts)

        val genshin = GameEntry(
            packageName = "com.miHoYo.GenshinImpact",
            displayName = "Genshin Impact",
            mode = MountMode.PKG,
            mountPoints = listOf(
                MountPointConfig(
                    id = "gs_data",
                    category = MountPointCategory.EXTERNAL_DATA,
                    sourcePath = "/data/sdext2/MountX/Android/data/com.miHoYo.GenshinImpact",
                    targetPath = "/data/media/0/Android/data/com.miHoYo.GenshinImpact",
                    enabled = true
                )
            )
        )
        val hsr = GameEntry(
            packageName = "com.HoYoverse.hkrpgoversea",
            displayName = "Honkai: Star Rail",
            mode = MountMode.PKG,
            mountPoints = listOf(
                MountPointConfig(
                    id = "hsr_data",
                    category = MountPointCategory.EXTERNAL_DATA,
                    sourcePath = "/data/sdext2/MountX/Android/data/com.HoYoverse.hkrpgoversea",
                    targetPath = "/data/media/0/Android/data/com.HoYoverse.hkrpgoversea",
                    enabled = true
                )
            )
        )

        assertEquals(
            "/dev/block/mmcblk0p3",
            MountNotificationManager.resolveGameBlockDeviceFromMounts(genshin, entries)
        )
        assertEquals(
            "/dev/block/mmcblk0p3",
            MountNotificationManager.resolveGameBlockDeviceFromMounts(hsr, entries)
        )
    }

    @Test
    fun distinguishesMultiDiskAndAvoidsPrefixCollision() {
        val sampleMounts = listOf(
            "/dev/block/mmcblk0p3 /data/sdext2 f2fs rw 0 0",
            "/dev/block/sda1 /mnt/media_rw/2CCD-D818 exfat rw 0 0",
            "/dev/block/sda1 /storage/emulated/0/Android/data/com.kurogame.wutheringwaves.global exfat rw 0 0",
            "/dev/block/mmcblk0p3 /storage/emulated/0/Android/data/com.kurogame.wutheringwaves f2fs rw 0 0"
        )
        val entries = MountNotificationManager.parseBlockMountEntries(sampleMounts)

        val wuwaGlobal = GameEntry(
            packageName = "com.kurogame.wutheringwaves.global",
            displayName = "Wuthering Waves",
            mode = MountMode.PKG,
            mountPoints = listOf(
                MountPointConfig(
                    id = "ww_data",
                    category = MountPointCategory.EXTERNAL_DATA,
                    sourcePath = "/mnt/media_rw/2CCD-D818/com.kurogame.wutheringwaves.global",
                    targetPath = "/data/media/0/Android/data/com.kurogame.wutheringwaves.global",
                    diskUuid = "2CCD-D818",
                    enabled = true
                )
            )
        )
        val wuwaShort = GameEntry(
            packageName = "com.kurogame.wutheringwaves",
            displayName = "WuWa Base",
            mode = MountMode.PKG
        )

        assertEquals(
            "/dev/block/sda1",
            MountNotificationManager.resolveGameBlockDeviceFromMounts(wuwaGlobal, entries)
        )
        assertEquals(
            "/dev/block/mmcblk0p3",
            MountNotificationManager.resolveGameBlockDeviceFromMounts(wuwaShort, entries)
        )
        assertTrue(MountNotificationManager.isInternalSystemBlockDevice("/dev/block/dm-2"))
        assertFalse(MountNotificationManager.isInternalSystemBlockDevice("/dev/block/mmcblk0p3"))
    }
}
