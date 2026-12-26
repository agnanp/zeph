package com.zeph.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.zeph.launcher.data.DisplayApp
import com.zeph.launcher.data.DrawerBackgroundMode
import com.zeph.launcher.data.LauncherConstants
import com.zeph.launcher.data.LauncherSettings
import com.zeph.launcher.data.VisualMode

@Composable
fun SettingsScreen(
    settings: LauncherSettings,
    hiddenApps: List<DisplayApp>,
    accessibilityConnected: Boolean,
    notificationListenerConnected: Boolean,
    onSetVisualMode: (VisualMode) -> Unit,
    onSetTrueBlackAmoled: (Boolean) -> Unit,
    onSetShowWallpaper: (Boolean) -> Unit,
    onSetDrawerBackgroundMode: (DrawerBackgroundMode) -> Unit,
    onSetDrawerCustomColor: (Long) -> Unit,
    onOpenWallpaperPicker: () -> Unit,
    onSetAutoLaunch: (Boolean) -> Unit,
    onUnhideApp: (DisplayApp) -> Unit,
    onOpenHomeRoleSettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp)
            .testTag("settings_screen"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Zeph Settings",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onClose)
                    .padding(horizontal = 12.dp)
                    .testTag("settings_done_button"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Done",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        SettingsSection(title = "APPEARANCE") {
            SettingsActionRow(
                title = "Visual Mode",
                subtitle = when (settings.visualMode) {
                    VisualMode.TYPOGRAPHIC -> "Pure Typographic (text-only, fastest)"
                    VisualMode.MINIMAL_GLYPH -> "Minimal Glyph (text + monochrome icon)"
                    VisualMode.ORIGINAL_ICON -> "Original Icons (text + full-color app icon)"
                },
                onClick = {
                    val next = when (settings.visualMode) {
                        VisualMode.TYPOGRAPHIC -> VisualMode.MINIMAL_GLYPH
                        VisualMode.MINIMAL_GLYPH -> VisualMode.ORIGINAL_ICON
                        VisualMode.ORIGINAL_ICON -> VisualMode.TYPOGRAPHIC
                    }
                    onSetVisualMode(next)
                },
                testTag = "setting_visual_mode"
            )
            SettingsActionRow(
                title = "Drawer Background",
                subtitle = when (settings.drawerBackgroundMode) {
                    DrawerBackgroundMode.WALLPAPER_GRADIENT -> "Wallpaper Gradient (dynamic accent gradient)"
                    DrawerBackgroundMode.WALLPAPER -> "System Wallpaper (live wallpaper + dark scrim)"
                    DrawerBackgroundMode.CUSTOM_COLOR -> {
                        val name = LauncherConstants.DRAWER_COLOR_PRESETS
                            .firstOrNull { it.argb == settings.drawerCustomColorArgb }?.name
                            ?: "Custom"
                        "Custom Color ($name)"
                    }
                    DrawerBackgroundMode.SOLID_BLACK -> "Solid Black (AMOLED #000000)"
                },
                onClick = {
                    val next = when (settings.drawerBackgroundMode) {
                        DrawerBackgroundMode.WALLPAPER_GRADIENT -> DrawerBackgroundMode.WALLPAPER
                        DrawerBackgroundMode.WALLPAPER -> DrawerBackgroundMode.CUSTOM_COLOR
                        DrawerBackgroundMode.CUSTOM_COLOR -> DrawerBackgroundMode.SOLID_BLACK
                        DrawerBackgroundMode.SOLID_BLACK -> DrawerBackgroundMode.WALLPAPER_GRADIENT
                    }
                    onSetDrawerBackgroundMode(next)
                },
                testTag = "setting_drawer_background"
            )
            if (settings.drawerBackgroundMode == DrawerBackgroundMode.CUSTOM_COLOR) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(top = 2.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LauncherConstants.DRAWER_COLOR_PRESETS.forEach { preset ->
                        val selected = settings.drawerCustomColorArgb == preset.argb
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable { onSetDrawerCustomColor(preset.argb) }
                                .semantics { contentDescription = preset.name }
                                .testTag("drawer_color_${preset.name}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(Color(preset.argb))
                                    .border(
                                        width = if (selected) 2.5.dp else 1.dp,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.outline
                                        },
                                        shape = CircleShape
                                    )
                            )
                        }
                    }
                }
            }
            SettingsToggleRow(
                title = "True-Black AMOLED (#000000)",
                subtitle = if (settings.showWallpaper) {
                    "Applies to Drawer and Settings while wallpaper is shown"
                } else {
                    "Pure black pixels with One UI Material You accent"
                },
                checked = settings.trueBlackAmoled,
                onCheckedChange = onSetTrueBlackAmoled,
                testTag = "setting_true_black"
            )
            SettingsToggleRow(
                title = "Show System Wallpaper",
                subtitle = "Display your Samsung wallpaper behind Home with a subtle dark scrim",
                checked = settings.showWallpaper,
                onCheckedChange = onSetShowWallpaper,
                testTag = "setting_show_wallpaper"
            )
            SettingsActionRow(
                title = "Change Wallpaper",
                subtitle = "Open system wallpaper picker",
                onClick = onOpenWallpaperPicker,
                testTag = "setting_change_wallpaper"
            )
        }

        SettingsSection(title = "SEARCH & SPEED") {
            SettingsToggleRow(
                title = "Zero-Tap Auto-Launch",
                subtitle = "Launch immediately when fuzzy search narrows to one app",
                checked = settings.autoLaunchSingleMatch,
                onCheckedChange = onSetAutoLaunch,
                testTag = "setting_auto_launch"
            )
        }

        SettingsSection(title = "ONE UI 9 & SYSTEM INTEGRATION") {
            SettingsActionRow(
                title = "Default Home App",
                subtitle = "Select Zeph in Settings → Apps → Choose default apps",
                onClick = onOpenHomeRoleSettings
            )
            SettingsActionRow(
                title = "Rootless Gestures (Accessibility)",
                subtitle = if (accessibilityConnected) {
                    "Active — double-tap lock, swipe-down shade, 2-finger Quick Settings"
                } else {
                    "Off — tap to enable rootless global actions (24dp edge-safe)"
                },
                onClick = onOpenAccessibilitySettings
            )
            SettingsActionRow(
                title = "Inline Notification Peek",
                subtitle = if (notificationListenerConnected) {
                    "Active — muted preview line underneath pinned apps"
                } else {
                    "Off — tap to grant Notification Access (zero red badges)"
                },
                onClick = onOpenNotificationSettings
            )
        }

        if (hiddenApps.isNotEmpty()) {
            SettingsSection(title = "HIDDEN APPS (${hiddenApps.size})") {
                hiddenApps.forEach { app ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = app.displayName,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp)
                        )
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onUnhideApp(app) }
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Unhide",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }

        SettingsSection(title = "LOCAL BACKUP & RESTORE (OFFLINE)") {
            SettingsActionRow(
                title = "Export Settings to JSON",
                subtitle = "Save pinned apps, aliases, hidden apps, and Pause Gate list",
                onClick = onExportBackup
            )
            SettingsActionRow(
                title = "Import Settings from JSON",
                subtitle = "Restore a portable local Zeph backup file",
                onClick = onImportBackup
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "Zeph v1.0 • 100% Offline • Android 17 (API 37) • 24dp One UI Edge-Safe",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary
        )
        content()
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .testTag(testTag),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsActionRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String? = null
) {
    val mod = if (testTag != null) {
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp)
            .testTag(testTag)
    } else {
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp)
    }
    Column(modifier = mod) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
