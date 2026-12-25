package com.zeph.launcher.data

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

enum class VisualMode {
    TYPOGRAPHIC,
    MINIMAL_GLYPH
}

@Immutable
data class AppInfo(
    val packageName: String,
    val activityName: String,
    val userSerial: Long,
    val label: String,
    val isWorkProfile: Boolean = false
) {
    val key: String get() = "$packageName/$activityName/$userSerial"
}

@Immutable
data class DisplayApp(
    val info: AppInfo,
    val displayName: String,
    val isPinned: Boolean,
    val isHidden: Boolean,
    val isPauseGated: Boolean,
    val swipeRightTarget: String? = null,
    val notificationPreview: NotificationPreview? = null
) {
    val key: String get() = info.key
}

@Immutable
data class NotificationPreview(
    val packageName: String,
    val title: String,
    val text: String,
    val timestamp: Long
) {
    val summaryLine: String
        get() = when {
            title.isNotBlank() && text.isNotBlank() -> "$title: $text"
            text.isNotBlank() -> text
            else -> title
        }
}

@Immutable
data class AppShortcutItem(
    val id: String,
    val packageName: String,
    val shortLabel: String,
    val userSerial: Long
)

@Immutable
data class LauncherSettings(
    val visualMode: VisualMode = VisualMode.TYPOGRAPHIC,
    val trueBlackAmoled: Boolean = true,
    val autoLaunchSingleMatch: Boolean = true,
    val pinnedKeys: List<String> = emptyList(),
    val hiddenKeys: Set<String> = emptySet(),
    val customLabels: Map<String, String> = emptyMap(),
    val pauseGatePackages: Set<String> = emptySet(),
    val swipeRightTargets: Map<String, String> = emptyMap(),
    val dailyLaunchCounts: Map<String, Int> = emptyMap(),
    val launchCountDate: String = ""
)

@Serializable
data class LauncherBackupData(
    val version: Int = 1,
    val visualMode: String = VisualMode.TYPOGRAPHIC.name,
    val trueBlackAmoled: Boolean = true,
    val autoLaunchSingleMatch: Boolean = true,
    val pinnedKeys: List<String> = emptyList(),
    val hiddenKeys: List<String> = emptyList(),
    val customLabels: Map<String, String> = emptyMap(),
    val pauseGatePackages: List<String> = emptyList(),
    val swipeRightTargets: Map<String, String> = emptyMap()
)

object LauncherConstants {
    const val MAX_PINNED_APPS = 7
    const val EDGE_DEAD_ZONE_DP = 24f
    const val PAUSE_GATE_SECONDS = 3
    const val SWIPE_TARGET_APP_PREFIX = "app:"
    const val SWIPE_TARGET_SHORTCUT_PREFIX = "shortcut:"
}
