package com.zeph.launcher.ui.gestures

import com.zeph.launcher.data.LauncherConstants

/**
 * Pure geometry helpers enforcing Samsung One UI 9's 24dp horizontal edge dead zone
 * on both left and right edges so Samsung Back gesture, Edge Panel, and One Hand Operation+
 * never conflict with launcher swipes.
 */
object OneUiSafeGestures {

    fun isWithinEdgeSafeZone(
        touchXPx: Float,
        screenWidthPx: Float,
        density: Float,
        edgeDeadZoneDp: Float = LauncherConstants.EDGE_DEAD_ZONE_DP
    ): Boolean {
        if (screenWidthPx <= 0f) return false
        val deadZonePx = edgeDeadZoneDp * density
        if (deadZonePx * 2f >= screenWidthPx) return false
        return touchXPx >= deadZonePx && touchXPx <= (screenWidthPx - deadZonePx)
    }

    enum class HomeSwipeDirection {
        NONE,
        UP,
        DOWN_SINGLE,
        DOWN_TWO_FINGER,
        RIGHT
    }

    fun classifyHomeSwipe(
        startXPx: Float,
        screenWidthPx: Float,
        density: Float,
        totalDragX: Float,
        totalDragY: Float,
        maxPointerCount: Int,
        thresholdDp: Float = 56f
    ): HomeSwipeDirection {
        if (!isWithinEdgeSafeZone(startXPx, screenWidthPx, density)) {
            return HomeSwipeDirection.NONE
        }
        val thresholdPx = thresholdDp * density
        val absX = kotlin.math.abs(totalDragX)
        val absY = kotlin.math.abs(totalDragY)

        return when {
            absY > absX && totalDragY <= -thresholdPx -> HomeSwipeDirection.UP
            absY > absX && totalDragY >= thresholdPx && maxPointerCount >= 2 -> HomeSwipeDirection.DOWN_TWO_FINGER
            absY > absX && totalDragY >= thresholdPx -> HomeSwipeDirection.DOWN_SINGLE
            absX > absY && totalDragX >= thresholdPx -> HomeSwipeDirection.RIGHT
            else -> HomeSwipeDirection.NONE
        }
    }
}
