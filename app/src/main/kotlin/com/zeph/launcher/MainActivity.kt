package com.zeph.launcher

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.provider.AlarmClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.zeph.launcher.ui.AppContextMenuDialog
import com.zeph.launcher.ui.AppDrawerSheet
import com.zeph.launcher.ui.HomeScreen
import com.zeph.launcher.ui.LauncherSurface
import com.zeph.launcher.ui.LauncherViewModel
import com.zeph.launcher.ui.PauseGateOverlay
import com.zeph.launcher.ui.RenameAppDialog
import com.zeph.launcher.ui.SettingsScreen
import com.zeph.launcher.ui.SwipeRightTargetDialog
import com.zeph.launcher.ui.theme.ZephTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private val viewModel: LauncherViewModel by viewModels()

    private val exportBackupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val payload = viewModel.exportBackupJson()
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    val stream = contentResolver.openOutputStream(uri, "wt")
                        ?: error("Output stream unavailable")
                    stream.use { out ->
                        out.write(payload.toByteArray(Charsets.UTF_8))
                    }
                    true
                }.getOrDefault(false)
            }
            viewModel.showBanner(if (saved) "Backup saved" else "Could not save backup")
        }
    }

    private val importBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val content = withContext(Dispatchers.IO) {
                runCatching {
                    contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                }.getOrNull()
            }
            if (content != null) {
                viewModel.importBackupJson(content)
            } else {
                viewModel.showBanner("Could not read backup file")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val iconCacheVersion by viewModel.iconCacheVersion.collectAsStateWithLifecycle()

            ZephTheme(trueBlackAmoled = uiState.settings.trueBlackAmoled) {
                ZephRootContent(
                    state = uiState,
                    iconCacheVersion = iconCacheVersion,
                    viewModel = viewModel,
                    onOpenClockApp = ::openClockApp,
                    onOpenCalendarApp = ::openCalendarApp,
                    onOpenWallpaperPicker = ::openWallpaperPicker,
                    onOpenHomeRoleSettings = { openSystemSettings(Settings.ACTION_HOME_SETTINGS) },
                    onOpenAccessibilitySettings = { openSystemSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS) },
                    onOpenNotificationSettings = { openSystemSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) },
                    onExportBackup = { exportBackupLauncher.launch("zeph-launcher-backup.json") },
                    onImportBackup = {
                        // Explicit read URI permission is granted by OpenDocument contract
                        importBackupLauncher.launch(arrayOf("application/json", "text/plain"))
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Gracefully reset to clean Home state on Home button / swipe-up-to-home
        viewModel.resetToHome()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Android 17 does not recreate activities on keyboard/navigation config changes;
        // Compose WindowInsets & IME handling adapt seamlessly in-place.
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        viewModel.onTrimMemory(level)
    }

    private fun openClockApp() {
        val showAlarms = Intent(AlarmClock.ACTION_SHOW_ALARMS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { startActivity(showAlarms) }.isSuccess) return

        val clockPackages = listOf(
            "com.sec.android.app.clockpackage",
            "com.google.android.deskclock",
            "com.android.deskclock"
        )
        val fallback = clockPackages.firstNotNullOfOrNull { pkg ->
            packageManager.getLaunchIntentForPackage(pkg)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        if (fallback == null || runCatching { startActivity(fallback) }.isFailure) {
            viewModel.showBanner("No clock app found")
        }
    }

    private fun openCalendarApp() {
        val intent = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { startActivity(intent) }
            .onFailure { viewModel.showBanner("No calendar app found") }
    }

    private fun openWallpaperPicker() {
        val picker = Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Choose Wallpaper").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { startActivity(picker) }
            .onFailure { viewModel.showBanner("No wallpaper picker found") }
    }

    private fun openSystemSettings(action: String) {
        val intent = Intent(action).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { startActivity(intent) }
    }
}

@Composable
private fun ZephRootContent(
    state: com.zeph.launcher.ui.LauncherUiState,
    iconCacheVersion: Int,
    viewModel: LauncherViewModel,
    onOpenClockApp: () -> Unit,
    onOpenCalendarApp: () -> Unit,
    onOpenWallpaperPicker: () -> Unit,
    onOpenHomeRoleSettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit
) {
    BackHandler(enabled = state.surface != LauncherSurface.HOME || state.pauseGateRequest != null) {
        if (state.pauseGateRequest != null) {
            viewModel.cancelPauseGate()
        } else {
            viewModel.resetToHome()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when (state.surface) {
            LauncherSurface.HOME -> {
                HomeScreen(
                    pinnedApps = state.pinnedApps,
                    visualMode = state.settings.visualMode,
                    showWallpaper = state.settings.showWallpaper,
                    iconCacheVersion = iconCacheVersion,
                    getCachedGlyphBitmap = viewModel::getCachedGlyphBitmap,
                    loadGlyphBitmap = viewModel::loadGlyphBitmap,
                    onAppClick = viewModel::onAppClicked,
                    onAppLongClick = viewModel::openContextMenu,
                    onAppSwipeRight = viewModel::onAppSwipedRight,
                    onOpenDrawer = viewModel::openDrawer,
                    onOpenClockApp = onOpenClockApp,
                    onOpenCalendarApp = onOpenCalendarApp,
                    onOpenSettings = viewModel::openSettings,
                    onDoubleTapLock = { viewModel.performLockScreen() },
                    onSwipeDownNotifications = { viewModel.performExpandNotifications() },
                    onTwoFingerSwipeDownQuickSettings = { viewModel.performExpandQuickSettings() }
                )
            }

            LauncherSurface.DRAWER -> {
                AppDrawerSheet(
                    apps = state.filteredDrawerApps,
                    searchQuery = state.searchQuery,
                    visualMode = state.settings.visualMode,
                    drawerBackgroundMode = state.settings.drawerBackgroundMode,
                    drawerCustomColorArgb = state.settings.drawerCustomColorArgb,
                    iconCacheVersion = iconCacheVersion,
                    autoLaunchEnabled = state.settings.autoLaunchSingleMatch,
                    getCachedGlyphBitmap = viewModel::getCachedGlyphBitmap,
                    loadGlyphBitmap = viewModel::loadGlyphBitmap,
                    onQueryChange = viewModel::updateSearchQuery,
                    onSubmitSearch = viewModel::launchTopSearchMatch,
                    onMaybeAutoLaunch = viewModel::maybeAutoLaunchSingleMatch,
                    onAppClick = viewModel::onAppClicked,
                    onAppLongClick = viewModel::openContextMenu,
                    onOpenSettings = viewModel::openSettings
                )
            }

            LauncherSurface.SETTINGS -> {
                SettingsScreen(
                    settings = state.settings,
                    hiddenApps = state.hiddenApps,
                    accessibilityConnected = state.accessibilityConnected,
                    notificationListenerConnected = state.notificationListenerConnected,
                    onSetVisualMode = viewModel::setVisualMode,
                    onSetTrueBlackAmoled = viewModel::setTrueBlackAmoled,
                    onSetShowWallpaper = viewModel::setShowWallpaper,
                    onSetDrawerBackgroundMode = viewModel::setDrawerBackgroundMode,
                    onSetDrawerCustomColor = viewModel::setDrawerCustomColor,
                    onOpenWallpaperPicker = onOpenWallpaperPicker,
                    onSetAutoLaunch = viewModel::setAutoLaunchSingleMatch,
                    onUnhideApp = viewModel::unhideApp,
                    onOpenHomeRoleSettings = onOpenHomeRoleSettings,
                    onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                    onOpenNotificationSettings = onOpenNotificationSettings,
                    onExportBackup = onExportBackup,
                    onImportBackup = onImportBackup,
                    onClose = viewModel::resetToHome
                )
            }
        }

        // Mindful Friction Pause Gate overlay
        state.pauseGateRequest?.let { request ->
            PauseGateOverlay(
                request = request,
                onConfirmLaunch = viewModel::confirmPauseGateLaunch,
                onCancel = viewModel::cancelPauseGate
            )
        }

        // Transient status banner
        state.statusBanner?.let { message ->
            LaunchedEffect(message) {
                delay(2_600L)
                viewModel.clearStatusBanner()
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 96.dp, start = 24.dp, end = 24.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable(onClick = viewModel::clearStatusBanner)
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
        }
    }

    // Long-press App Context Menu
    state.contextMenuApp?.let { app ->
        AppContextMenuDialog(
            app = app,
            onPinToggle = { viewModel.togglePin(app) },
            onRename = { viewModel.openRenameDialog(app) },
            onHide = { viewModel.hideApp(app) },
            onPauseGateToggle = { viewModel.togglePauseGate(app) },
            onAssignSwipeRight = { viewModel.openSwipeTargetDialog(app) },
            onAppInfo = { viewModel.openAppInfo(app) },
            onUninstall = { viewModel.requestUninstall(app) },
            onDismiss = viewModel::dismissContextMenu
        )
    }

    // Rename Dialog
    state.renameDialogApp?.let { app ->
        RenameAppDialog(
            app = app,
            onConfirm = { newName -> viewModel.renameApp(app, newName) },
            onDismiss = viewModel::dismissRenameDialog
        )
    }

    // Swipe-Right Secondary Shortcut Picker
    state.swipeTargetDialogApp?.let { app ->
        SwipeRightTargetDialog(
            sourceApp = app,
            shortcuts = state.swipeTargetShortcuts,
            allApps = state.visibleDrawerApps,
            onSelectShortcut = { shortcut -> viewModel.assignSwipeRightShortcut(app, shortcut) },
            onSelectApp = { target -> viewModel.assignSwipeRightApp(app, target) },
            onClear = { viewModel.clearSwipeRightTarget(app) },
            onDismiss = viewModel::dismissSwipeTargetDialog
        )
    }
}
