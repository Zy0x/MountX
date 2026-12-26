package app.mountx.root

import org.junit.Assert.assertEquals
import org.junit.Test

class StorageDfParserTest {

    @Test
    fun parsesSingleLineAndWrappedDfEntries() {
        val sample = listOf(
            "Filesystem                   1K-blocks     Used Available Use% Mounted on",
            "/dev/block/vold/public:179,1  20006912 14494432   5512480  73% /mnt/media_rw/7BFB-AFA4",
            "/dev/block/mmcblk0p3",
            "                             105145324 98500000   6645324  94% /data/sdext2"
        )

        val map = StorageManager.parseDfUsageMap(sample)

        assertEquals(
            Pair(14494432L * 1024L, 5512480L * 1024L),
            map["/mnt/media_rw/7BFB-AFA4"]
        )
        assertEquals(
            Pair(98500000L * 1024L, 6645324L * 1024L),
            map["/data/sdext2"]
        )
        assertEquals(
            Pair(98500000L * 1024L, 6645324L * 1024L),
            map["/dev/block/mmcblk0p3"]
        )
    }
}
