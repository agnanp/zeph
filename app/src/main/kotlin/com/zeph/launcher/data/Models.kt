package com.zeph.launcher.data

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

enum class VisualMode {
    TYPOGRAPHIC,
    MINIMAL_GLYPH,
    ORIGINAL_ICON
}

enum class DrawerBackgroundMode {
    WALLPAPER_GRADIENT,
    WALLPAPER,
    CUSTOM_COLOR,
    SOLID_BLACK
}

@Immutable
data class DrawerColorPreset(
    val name: String,
    val argb: Long
)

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
    val timestamp: Long,
    val userSerial: Long = 0L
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
    val showWallpaper: Boolean = false,
    val drawerBackgroundMode: DrawerBackgroundMode = DrawerBackgroundMode.WALLPAPER_GRADIENT,
    val drawerCustomColorArgb: Long = 0xFF0B1324L,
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
    val schema: String,
    val version: Int = 1,
    val visualMode: String = VisualMode.TYPOGRAPHIC.name,
    val trueBlackAmoled: Boolean = true,
    val showWallpaper: Boolean = false,
    val drawerBackgroundMode: String = DrawerBackgroundMode.WALLPAPER_GRADIENT.name,
    val drawerCustomColorArgb: Long = 0xFF0B1324L,
    val autoLaunchSingleMatch: Boolean = true,
    val pinnedKeys: List<String> = emptyList(),
    val hiddenKeys: List<String> = emptyList(),
    val customLabels: Map<String, String> = emptyMap(),
    val pauseGatePackages: List<String> = emptyList(),
    val swipeRightTargets: Map<String, String> = emptyMap()
)

data class ParsedShortcutTarget(
    val packageName: String,
    val shortcutId: String,
    val userSerial: Long
)

object LauncherConstants {
    const val BACKUP_SCHEMA = "zeph-launcher-backup"
    const val BACKUP_VERSION = 1
    const val MAX_PINNED_APPS = 7
    const val EDGE_DEAD_ZONE_DP = 24f
    const val PAUSE_GATE_SECONDS = 3
    const val SWIPE_TARGET_APP_PREFIX = "app:"
    const val SWIPE_TARGET_SHORTCUT_PREFIX = "shortcut:"

    val DRAWER_COLOR_PRESETS: List<DrawerColorPreset> = listOf(
        DrawerColorPreset("Midnight Navy", 0xFF0B1324L),
        DrawerColorPreset("Obsidian Slate", 0xFF101318L),
        DrawerColorPreset("Deep Forest", 0xFF0A1A14L),
        DrawerColorPreset("Cosmic Plum", 0xFF170F24L),
        DrawerColorPreset("Burgundy Velvet", 0xFF1E0D14L),
        DrawerColorPreset("Warm Espresso", 0xFF1A130EL)
    )

    fun encodeShortcutTarget(packageName: String, shortcutId: String, userSerial: Long): String =
        "$SWIPE_TARGET_SHORTCUT_PREFIX$packageName|$shortcutId|$userSerial"

    fun parseShortcutTarget(encoded: String): ParsedShortcutTarget? {
        if (!encoded.startsWith(SWIPE_TARGET_SHORTCUT_PREFIX)) return null
        val payload = encoded.removePrefix(SWIPE_TARGET_SHORTCUT_PREFIX)
        val firstPipe = payload.indexOf('|')
        val lastPipe = payload.lastIndexOf('|')
        if (firstPipe <= 0 || lastPipe <= firstPipe + 1 || lastPipe >= payload.lastIndex) return null
        val packageName = payload.substring(0, firstPipe)
        val shortcutId = payload.substring(firstPipe + 1, lastPipe)
        val userSerial = payload.substring(lastPipe + 1).toLongOrNull() ?: return null
        if (packageName.isBlank() || shortcutId.isBlank() || userSerial < 0L) return null
        return ParsedShortcutTarget(packageName, shortcutId, userSerial)
    }
}
