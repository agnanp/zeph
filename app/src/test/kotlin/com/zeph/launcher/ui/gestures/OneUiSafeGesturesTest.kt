package com.zeph.launcher.ui.gestures

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OneUiSafeGesturesTest {

    // Samsung Galaxy A36 5G: 1080 x 2340 px, ~2.625x density (411dp width)
    private val screenWidthPx = 1080f
    private val density = 2.625f // 24dp = 63px

    @Test
    fun edgeDeadZonesBlockLeftAndRight24dpStrips() {
        assertFalse(OneUiSafeGestures.isWithinEdgeSafeZone(10f, screenWidthPx, density))
        assertFalse(OneUiSafeGestures.isWithinEdgeSafeZone(62f, screenWidthPx, density))
        assertTrue(OneUiSafeGestures.isWithinEdgeSafeZone(64f, screenWidthPx, density))
        assertTrue(OneUiSafeGestures.isWithinEdgeSafeZone(540f, screenWidthPx, density))
        assertTrue(OneUiSafeGestures.isWithinEdgeSafeZone(1016f, screenWidthPx, density))
        assertFalse(OneUiSafeGestures.isWithinEdgeSafeZone(1018f, screenWidthPx, density))
        assertFalse(OneUiSafeGestures.isWithinEdgeSafeZone(1075f, screenWidthPx, density))
    }

    @Test
    fun edgeOriginatedSwipeRightIsIgnoredForSamsungBackAndEdgePanel() {
        val direction = OneUiSafeGestures.classifyHomeSwipe(
            startXPx = 20f,
            screenWidthPx = screenWidthPx,
            density = density,
            totalDragX = 300f,
            totalDragY = 0f,
            maxPointerCount = 1
        )
        assertEquals(OneUiSafeGestures.HomeSwipeDirection.NONE, direction)
    }

    @Test
    fun innerZoneSwipesClassifyAllHomeGestures() {
        assertEquals(
            OneUiSafeGestures.HomeSwipeDirection.UP,
            OneUiSafeGestures.classifyHomeSwipe(540f, screenWidthPx, density, 0f, -240f, 1)
        )
        assertEquals(
            OneUiSafeGestures.HomeSwipeDirection.DOWN_SINGLE,
            OneUiSafeGestures.classifyHomeSwipe(540f, screenWidthPx, density, 0f, 240f, 1)
        )
        assertEquals(
            OneUiSafeGestures.HomeSwipeDirection.DOWN_TWO_FINGER,
            OneUiSafeGestures.classifyHomeSwipe(540f, screenWidthPx, density, 0f, 240f, 2)
        )
        assertEquals(
            OneUiSafeGestures.HomeSwipeDirection.RIGHT,
            OneUiSafeGestures.classifyHomeSwipe(300f, screenWidthPx, density, 240f, 10f, 1)
        )
    }
}
