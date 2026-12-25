package com.zeph.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.zeph.launcher.data.AppShortcutItem
import com.zeph.launcher.data.DisplayApp

@Composable
fun AppContextMenuDialog(
    app: DisplayApp,
    onPinToggle: () -> Unit,
    onRename: () -> Unit,
    onHide: () -> Unit,
    onPauseGateToggle: () -> Unit,
    onAssignSwipeRight: () -> Unit,
    onAppInfo: () -> Unit,
    onUninstall: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        title = {
            Column {
                Text(
                    text = app.displayName,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                if (app.displayName != app.info.label) {
                    Text(
                        text = app.info.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("app_context_menu"),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ContextActionItem(
                    label = if (app.isPinned) "Unpin from Home" else "Pin to Home",
                    onClick = onPinToggle
                )
                ContextActionItem(label = "Rename", onClick = onRename)
                ContextActionItem(label = "Hide from Drawer", onClick = onHide)
                ContextActionItem(
                    label = if (app.isPauseGated) "Disable Pause Gate" else "Enable Mindful Pause Gate",
                    onClick = onPauseGateToggle
                )
                if (app.isPinned) {
                    ContextActionItem(
                        label = if (app.swipeRightTarget != null) "Change Swipe-Right Action" else "Set Swipe-Right Action",
                        onClick = onAssignSwipeRight
                    )
                }
                ContextActionItem(label = "App Info", onClick = onAppInfo)
                ContextActionItem(label = "Uninstall", onClick = onUninstall, isDestructive = true)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun ContextActionItem(
    label: String,
    onClick: () -> Unit,
    isDestructive: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onBackground
        )
    }
}

@Composable
fun RenameAppDialog(
    app: DisplayApp,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember(app.key) { mutableStateOf(app.displayName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        title = { Text("Rename ${app.info.label}") },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    placeholder = { Text(app.info.label) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rename_app_input")
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Leave blank to restore original name.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text) }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun SwipeRightTargetDialog(
    sourceApp: DisplayApp,
    shortcuts: List<AppShortcutItem>,
    allApps: List<DisplayApp>,
    onSelectShortcut: (AppShortcutItem) -> Unit,
    onSelectApp: (DisplayApp) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        title = { Text("Swipe right on ${sourceApp.displayName}") },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (sourceApp.swipeRightTarget != null) {
                    item(key = "clear_target") {
                        ContextActionItem(
                            label = "Clear swipe-right action",
                            onClick = onClear,
                            isDestructive = true
                        )
                    }
                }
                if (shortcuts.isNotEmpty()) {
                    item(key = "shortcuts_header") {
                        Text(
                            text = "APP SHORTCUTS",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp, start = 12.dp)
                        )
                    }
                    items(shortcuts, key = { "sc_${it.id}" }) { shortcut ->
                        ContextActionItem(
                            label = shortcut.shortLabel,
                            onClick = { onSelectShortcut(shortcut) }
                        )
                    }
                }
                item(key = "apps_header") {
                    Text(
                        text = "PAIRED APP",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp, start = 12.dp)
                    )
                }
                items(
                    items = allApps.filterNot { it.key == sourceApp.key },
                    key = { "app_${it.key}" }
                ) { candidate ->
                    ContextActionItem(
                        label = candidate.displayName,
                        onClick = { onSelectApp(candidate) }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}
