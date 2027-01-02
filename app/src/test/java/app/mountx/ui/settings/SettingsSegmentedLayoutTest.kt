package app.mountx.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsSegmentedLayoutTest {

    @Test
    fun languageRowAdaptsForNarrowAndLargeFontScales() {
        // MODE_STABILIZED phone (411dp window -> 355dp inner card width)
        assertEquals(
            SegmentedLayoutMode.SINGLE_ROW,
            resolveSegmentedLayoutMode(maxWidthDp = 355f, itemCount = 3, fontScale = 1.0f, minPillWidthDp = 98f)
        )
        // Elevated fontScale stacks cleanly
        assertEquals(
            SegmentedLayoutMode.STACKED_COLUMN,
            resolveSegmentedLayoutMode(maxWidthDp = 355f, itemCount = 3, fontScale = 1.3f, minPillWidthDp = 98f)
        )
        // Narrow 360dp phone (304dp inner width) stacks to prevent "Indonesia (ID)" clipping
        assertEquals(
            SegmentedLayoutMode.STACKED_COLUMN,
            resolveSegmentedLayoutMode(maxWidthDp = 304f, itemCount = 3, fontScale = 1.0f, minPillWidthDp = 98f)
        )
        // Narrow 320dp split-screen (264dp inner width) stacks
        assertEquals(
            SegmentedLayoutMode.STACKED_COLUMN,
            resolveSegmentedLayoutMode(maxWidthDp = 264f, itemCount = 3, fontScale = 1.0f, minPillWidthDp = 98f)
        )
        // Sub-1.0 fontScale never lowers required pill width
        assertEquals(
            SegmentedLayoutMode.STACKED_COLUMN,
            resolveSegmentedLayoutMode(maxWidthDp = 304f, itemCount = 3, fontScale = 0.85f, minPillWidthDp = 98f)
        )
    }

    @Test
    fun displayScaleGroupAdaptsRowToTwoByTwoToColumn() {
        // Normal 360dp phone (304dp inner width) fits 4x1 row
        assertEquals(
            SegmentedLayoutMode.SINGLE_ROW,
            resolveSegmentedLayoutMode(maxWidthDp = 304f, itemCount = 4, fontScale = 1.0f, minPillWidthDp = 68f)
        )
        // 360dp with fontScale 1.3x drops cleanly to 2x2 grid
        assertEquals(
            SegmentedLayoutMode.TWO_BY_TWO,
            resolveSegmentedLayoutMode(maxWidthDp = 304f, itemCount = 4, fontScale = 1.3f, minPillWidthDp = 68f)
        )
        // Narrow 320dp with fontScale 2.0x drops all the way to stacked column
        assertEquals(
            SegmentedLayoutMode.STACKED_COLUMN,
            resolveSegmentedLayoutMode(maxWidthDp = 264f, itemCount = 4, fontScale = 2.0f, minPillWidthDp = 68f)
        )
    }

    @Test
    fun themeRowAdaptsOnHighFontScaleAndNarrowSplitScreen() {
        assertEquals(
            SegmentedLayoutMode.SINGLE_ROW,
            resolveSegmentedLayoutMode(maxWidthDp = 304f, itemCount = 3, fontScale = 1.0f, minPillWidthDp = 84f)
        )
        assertEquals(
            SegmentedLayoutMode.STACKED_COLUMN,
            resolveSegmentedLayoutMode(maxWidthDp = 304f, itemCount = 3, fontScale = 1.3f, minPillWidthDp = 84f)
        )
        assertEquals(
            SegmentedLayoutMode.STACKED_COLUMN,
            resolveSegmentedLayoutMode(maxWidthDp = 220f, itemCount = 3, fontScale = 1.0f, minPillWidthDp = 84f)
        )
    }
}
