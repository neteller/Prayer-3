package app.expressiveclock.ui.screens

import app.expressiveclock.ui.dockFalloffBand
import app.expressiveclock.ui.responsive.timerDockBottomPadding
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimerLayoutTest {
    @Test fun scrollEndsJustAboveTheDockBlur() {
        val dockClearance = 120.dp
        assertEquals(dockFalloffBand(dockClearance) + 8.dp, timerDockBottomPadding(dockClearance))
    }

    @Test fun presetGridWrapsInSavedOrderWithFourColumns() {
        assertEquals(listOf(listOf(1, 2, 3, 4), listOf(5, 6, 7, 8), listOf(9)), presetRows((1..9).toList()))
        assertEquals(emptyList<List<Int>>(), presetRows(emptyList<Int>()))
    }

    @Test fun onlyRowsAfterTheFirstAreCollapsible() {
        assertEquals(listOf(0, 0, 0, 1, 1, 2, 3), listOf(0, 1, 4, 5, 8, 9, 16).map(::extraPresetRowCount))
    }

    @Test fun presetGlideStaggersRowsWithoutDelayingLongGrids() {
        assertEquals(.5f, timerPresetTailExtent(1, .5f), 0f)
        assertEquals(2f, timerPresetTailExtent(2, 1f), 0f)
        assertEquals(0f, timerPresetTailExtent(20, 0f), 0f)
        assertEquals(20f, timerPresetTailExtent(20, 1f), 0f)
        assertTrue(timerPresetRowGlide(1, .15f) > timerPresetRowGlide(2, .15f))
        assertTrue(timerPresetRowGlide(2, .15f) > timerPresetRowGlide(3, .15f))
        assertEquals(timerPresetRowGlide(3, .15f), timerPresetRowGlide(20, .15f), 0f)
    }

    @Test fun roomyScreensKeepOriginalTargets() {
        assertEquals(76.dp, timerKeyHeight(700.dp, 120.dp, 78.dp, 70.dp))
    }
    @Test fun compactViewportReservesSpaceForPresets() {
        val height = timerKeyHeight(540.dp, 120.dp, 78.dp, 70.dp)
        assertEquals(68.dp, height)
        assertEquals(540.dp, height * 4 + 120.dp + 78.dp + 70.dp)
    }
    @Test fun shortScreensScrollRatherThanMakingTinyTargets() {
        assertEquals(60.dp, timerKeyHeight(180.dp, 120.dp, 120.dp, 70.dp))
    }
    @Test fun largerFontsCannotIncreaseKeypadHeight() {
        val ordinary = timerKeyHeight(540.dp, 120.dp, 78.dp, 70.dp)
        val enlarged = timerKeyHeight(540.dp, 120.dp, 156.dp, 70.dp)
        assertTrue(enlarged <= ordinary)
        assertTrue(enlarged >= 60.dp)
    }
}
