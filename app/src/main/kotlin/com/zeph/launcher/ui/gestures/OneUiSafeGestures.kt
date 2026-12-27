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
        if (!touchXPx.isFinite() || !screenWidthPx.isFinite() || !density.isFinite() || !edgeDeadZoneDp.isFinite()) {
            return false
        }
        if (screenWidthPx <= 0f || density <= 0f || edgeDeadZoneDp < 0f) return false
        val deadZonePx = edgeDeadZoneDp * density
        if (!deadZonePx.isFinite() || deadZonePx * 2f >= screenWidthPx) return false
        return touchXPx >= deadZonePx && touchXPx <= (screenWidthPx - deadZonePx)
    }

    enum class HomeSwipeDirection {
        NONE,
        UP,
        DOWN_SINGLE,
        DOWN_TWO_FINGER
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
        if (!totalDragX.isFinite() || !totalDragY.isFinite() || !thresholdDp.isFinite() || thresholdDp <= 0f) {
            return HomeSwipeDirection.NONE
        }
        if (!isWithinEdgeSafeZone(startXPx, screenWidthPx, density)) {
            return HomeSwipeDirection.NONE
        }
        val thresholdPx = thresholdDp * density
        if (!thresholdPx.isFinite()) return HomeSwipeDirection.NONE
        val absX = kotlin.math.abs(totalDragX)
        val absY = kotlin.math.abs(totalDragY)

        return when {
            absY > absX && totalDragY <= -thresholdPx -> HomeSwipeDirection.UP
            absY > absX && totalDragY >= thresholdPx && maxPointerCount >= 2 -> HomeSwipeDirection.DOWN_TWO_FINGER
            absY > absX && totalDragY >= thresholdPx -> HomeSwipeDirection.DOWN_SINGLE
            else -> HomeSwipeDirection.NONE
        }
    }
}
