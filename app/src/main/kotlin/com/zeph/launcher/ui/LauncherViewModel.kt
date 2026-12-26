package com.zeph.launcher.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.zeph.launcher.data.AppInfo
import com.zeph.launcher.data.AppRepository
import com.zeph.launcher.data.AppShortcutItem
import com.zeph.launcher.data.DisplayApp
import com.zeph.launcher.data.LauncherConstants
import com.zeph.launcher.data.LauncherPreferences
import com.zeph.launcher.data.LauncherSettings
import com.zeph.launcher.data.NotificationPreview
import com.zeph.launcher.data.ParsedShortcutTarget
import com.zeph.launcher.data.VisualMode
import com.zeph.launcher.domain.FuzzyMatcher
import com.zeph.launcher.service.ZephAccessibilityService
import com.zeph.launcher.service.ZephNotificationListenerService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class LauncherSurface {
    HOME,
    DRAWER,
    SETTINGS
}

@Immutable
data class PauseGateRequest(
    val app: DisplayApp,
    val dailyLaunchCount: Int,
    val pendingShortcut: ParsedShortcutTarget? = null
)

@Immutable
data class LauncherUiState(
    val surface: LauncherSurface = LauncherSurface.HOME,
    val settings: LauncherSettings = LauncherSettings(),
    val pinnedApps: List<DisplayApp> = emptyList(),
    val visibleDrawerApps: List<DisplayApp> = emptyList(),
    val filteredDrawerApps: List<DisplayApp> = emptyList(),
    val hiddenApps: List<DisplayApp> = emptyList(),
    val searchQuery: String = "",
    val contextMenuApp: DisplayApp? = null,
    val renameDialogApp: DisplayApp? = null,
    val swipeTargetDialogApp: DisplayApp? = null,
    val swipeTargetShortcuts: List<AppShortcutItem> = emptyList(),
    val pauseGateRequest: PauseGateRequest? = null,
    val accessibilityConnected: Boolean = false,
    val notificationListenerConnected: Boolean = false,
    val statusBanner: String? = null
)

class LauncherViewModel(
    application: Application
) : AndroidViewModel(application) {

    private val preferences = LauncherPreferences(application)
    val appRepository = AppRepository(application)

    private val surfaceFlow = MutableStateFlow(LauncherSurface.HOME)
    private val searchQueryFlow = MutableStateFlow("")
    private val contextMenuAppKeyFlow = MutableStateFlow<String?>(null)
    private val renameDialogAppKeyFlow = MutableStateFlow<String?>(null)
    private val swipeTargetDialogAppKeyFlow = MutableStateFlow<String?>(null)
    private val swipeTargetShortcutsFlow = MutableStateFlow<List<AppShortcutItem>>(emptyList())
    private val pauseGateFlow = MutableStateFlow<PauseGateRequest?>(null)
    private val statusBannerFlow = MutableStateFlow<String?>(null)

    private val autoLaunchArmedFlow = MutableStateFlow(false)

    private val coreDataFlow = combine(
        appRepository.apps,
        preferences.settingsFlow,
        ZephNotificationListenerService.previews
    ) { rawApps, settings, notifications ->
        Triple(rawApps, settings, notifications)
    }

    private val dialogStateFlow = combine(
        contextMenuAppKeyFlow,
        renameDialogAppKeyFlow,
        swipeTargetDialogAppKeyFlow,
        swipeTargetShortcutsFlow,
        pauseGateFlow
    ) { ctxKey, renameKey, swipeKey, shortcuts, pauseReq ->
        DialogBundle(ctxKey, renameKey, swipeKey, shortcuts, pauseReq)
    }

    private val systemStateFlow = combine(
        surfaceFlow,
        searchQueryFlow,
        ZephAccessibilityService.isConnected,
        ZephNotificationListenerService.isConnected,
        statusBannerFlow
    ) { surface, query, a11y, notif, banner ->
        SystemBundle(surface, query, a11y, notif, banner)
    }

    val uiState: StateFlow<LauncherUiState> = combine(
        coreDataFlow,
        dialogStateFlow,
        systemStateFlow
    ) { (rawApps, settings, notifications), dialogs, sys ->
        val displayApps = buildDisplayApps(rawApps, settings, notifications)
        val byKey = displayApps.associateBy { it.key }

        val pinned = settings.pinnedKeys.mapNotNull { byKey[it] }.filterNot { it.isHidden }
        val visibleDrawer = displayApps.filterNot { it.isHidden }
            .sortedWith(
                compareBy<DisplayApp>(
                    { val l = sectionLetterFor(it.displayName); if (l == '#') 1 else 0 },
                    { sectionLetterFor(it.displayName) },
                    { it.displayName.trim().lowercase() }
                )
            )
        val hidden = displayApps.filter { it.isHidden }
            .sortedBy { it.displayName.lowercase() }
        val filtered = FuzzyMatcher.filterAndRank(visibleDrawer, sys.query)

        LauncherUiState(
            surface = sys.surface,
            settings = settings,
            pinnedApps = pinned,
            visibleDrawerApps = visibleDrawer,
            filteredDrawerApps = filtered,
            hiddenApps = hidden,
            searchQuery = sys.query,
            contextMenuApp = dialogs.contextKey?.let { byKey[it] },
            renameDialogApp = dialogs.renameKey?.let { byKey[it] },
            swipeTargetDialogApp = dialogs.swipeKey?.let { byKey[it] },
            swipeTargetShortcuts = dialogs.shortcuts,
            pauseGateRequest = dialogs.pauseGate,
            accessibilityConnected = sys.accessibilityConnected,
            notificationListenerConnected = sys.notificationListenerConnected,
            statusBanner = sys.banner
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LauncherUiState()
    )

    val iconCacheVersion: StateFlow<Int> get() = appRepository.iconCacheVersion

    init {
        appRepository.start()
        // One-shot starter pin seeding: completes immediately after first non-empty app list
        viewModelScope.launch {
            val installed = appRepository.apps.first { it.isNotEmpty() }
            preferences.setPinnedKeysIfEmpty(installed.take(5).map { it.key })
        }
    }

    override fun onCleared() {
        appRepository.stop()
        super.onCleared()
    }

    fun onTrimMemory(level: Int) {
        appRepository.onTrimMemory(level)
    }

    fun resetToHome() {
        autoLaunchArmedFlow.value = false
        surfaceFlow.value = LauncherSurface.HOME
        searchQueryFlow.value = ""
        contextMenuAppKeyFlow.value = null
        renameDialogAppKeyFlow.value = null
        swipeTargetDialogAppKeyFlow.value = null
        swipeTargetShortcutsFlow.value = emptyList()
        pauseGateFlow.value = null
    }

    fun openDrawer() {
        autoLaunchArmedFlow.value = false
        searchQueryFlow.value = ""
        surfaceFlow.value = LauncherSurface.DRAWER
    }

    fun openSettings() {
        autoLaunchArmedFlow.value = false
        surfaceFlow.value = LauncherSurface.SETTINGS
    }

    fun updateSearchQuery(query: String) {
        val previous = searchQueryFlow.value
        autoLaunchArmedFlow.value = query.isNotBlank() && query.length > previous.length
        searchQueryFlow.value = query
    }

    fun maybeAutoLaunchSingleMatch() {
        if (!autoLaunchArmedFlow.value) return
        val state = uiState.value
        if (state.searchQuery != searchQueryFlow.value) return
        autoLaunchArmedFlow.value = false
        if (
            state.surface == LauncherSurface.DRAWER &&
            state.settings.autoLaunchSingleMatch &&
            state.searchQuery.isNotBlank() &&
            state.filteredDrawerApps.size == 1 &&
            state.pauseGateRequest == null
        ) {
            onAppClicked(state.filteredDrawerApps.first())
        }
    }

    fun launchTopSearchMatch() {
        val top = uiState.value.filteredDrawerApps.firstOrNull() ?: return
        onAppClicked(top)
    }

    fun onAppClicked(app: DisplayApp) {
        if (app.isPauseGated) {
            pauseGateFlow.value = PauseGateRequest(
                app = app,
                dailyLaunchCount = currentDailyCount(app.info.packageName)
            )
        } else {
            launchAppImmediately(app.info)
        }
    }

    fun confirmPauseGateLaunch() {
        val request = pauseGateFlow.value ?: return
        pauseGateFlow.value = null
        val pendingShortcut = request.pendingShortcut
        if (pendingShortcut != null) {
            launchShortcutImmediately(pendingShortcut)
        } else {
            launchAppImmediately(request.app.info)
        }
    }

    fun cancelPauseGate() {
        pauseGateFlow.value = null
    }

    private fun currentDailyCount(packageName: String): Int {
        val settings = uiState.value.settings
        val today = java.time.LocalDate.now().toString()
        return if (settings.launchCountDate == today) {
            settings.dailyLaunchCounts[packageName] ?: 0
        } else {
            0
        }
    }

    private fun launchAppImmediately(info: AppInfo) {
        val launched = appRepository.launchApp(info)
        if (launched) {
            viewModelScope.launch {
                preferences.incrementDailyLaunchCount(info.packageName)
            }
            resetToHome()
        } else {
            showBanner("Unable to launch ${info.label}")
        }
    }

    private fun launchShortcutImmediately(shortcut: ParsedShortcutTarget) {
        val launched = appRepository.launchShortcut(
            packageName = shortcut.packageName,
            shortcutId = shortcut.shortcutId,
            userSerial = shortcut.userSerial
        )
        if (launched) {
            viewModelScope.launch {
                preferences.incrementDailyLaunchCount(shortcut.packageName)
            }
            resetToHome()
        } else {
            showBanner("Shortcut unavailable (set Zeph as default Home)")
        }
    }

    fun onAppSwipedRight(app: DisplayApp) {
        val target = uiState.value.settings.swipeRightTargets[app.key] ?: app.swipeRightTarget
        if (target.isNullOrBlank()) {
            openSwipeTargetDialog(app)
            return
        }
        when {
            target.startsWith(LauncherConstants.SWIPE_TARGET_APP_PREFIX) -> {
                val targetKey = target.removePrefix(LauncherConstants.SWIPE_TARGET_APP_PREFIX)
                val targetApp = (uiState.value.visibleDrawerApps + uiState.value.hiddenApps)
                    .firstOrNull { it.key == targetKey }
                if (targetApp != null) {
                    onAppClicked(targetApp)
                } else {
                    showBanner("Assigned app is no longer installed")
                }
            }
            target.startsWith(LauncherConstants.SWIPE_TARGET_SHORTCUT_PREFIX) -> {
                val parsed = LauncherConstants.parseShortcutTarget(target)
                if (parsed != null) {
                    if (parsed.packageName in uiState.value.settings.pauseGatePackages) {
                        pauseGateFlow.value = PauseGateRequest(
                            app = app,
                            dailyLaunchCount = currentDailyCount(parsed.packageName),
                            pendingShortcut = parsed
                        )
                    } else {
                        launchShortcutImmediately(parsed)
                    }
                } else {
                    showBanner("Invalid shortcut target")
                }
            }
        }
    }

    fun openContextMenu(app: DisplayApp) {
        autoLaunchArmedFlow.value = false
        contextMenuAppKeyFlow.value = app.key
    }

    fun dismissContextMenu() {
        contextMenuAppKeyFlow.value = null
    }

    fun openRenameDialog(app: DisplayApp) {
        contextMenuAppKeyFlow.value = null
        renameDialogAppKeyFlow.value = app.key
    }

    fun dismissRenameDialog() {
        renameDialogAppKeyFlow.value = null
    }

    fun openSwipeTargetDialog(app: DisplayApp) {
        contextMenuAppKeyFlow.value = null
        swipeTargetDialogAppKeyFlow.value = app.key
        swipeTargetShortcutsFlow.value = emptyList()
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val loaded = appRepository.getAppShortcuts(app.info)
            if (swipeTargetDialogAppKeyFlow.value == app.key) {
                swipeTargetShortcutsFlow.value = loaded
            }
        }
    }

    fun dismissSwipeTargetDialog() {
        swipeTargetDialogAppKeyFlow.value = null
        swipeTargetShortcutsFlow.value = emptyList()
    }

    fun togglePin(app: DisplayApp) {
        contextMenuAppKeyFlow.value = null
        if (!app.isPinned && uiState.value.pinnedApps.size >= LauncherConstants.MAX_PINNED_APPS) {
            showBanner("Maximum ${LauncherConstants.MAX_PINNED_APPS} pinned favorites reached")
            return
        }
        val installedKeys = appRepository.apps.value.map { it.key }.toSet()
        viewModelScope.launch {
            preferences.togglePin(app.key, installedKeys = installedKeys)
        }
    }

    fun renameApp(app: DisplayApp, newName: String) {
        autoLaunchArmedFlow.value = false
        renameDialogAppKeyFlow.value = null
        viewModelScope.launch { preferences.setCustomLabel(app.key, newName) }
    }

    fun hideApp(app: DisplayApp) {
        autoLaunchArmedFlow.value = false
        contextMenuAppKeyFlow.value = null
        viewModelScope.launch { preferences.setHidden(app.key, true) }
    }

    fun unhideApp(app: DisplayApp) {
        viewModelScope.launch { preferences.setHidden(app.key, false) }
    }

    fun togglePauseGate(app: DisplayApp) {
        contextMenuAppKeyFlow.value = null
        viewModelScope.launch { preferences.togglePauseGate(app.info.packageName) }
    }

    fun assignSwipeRightApp(sourceApp: DisplayApp, targetApp: DisplayApp) {
        swipeTargetDialogAppKeyFlow.value = null
        viewModelScope.launch {
            preferences.setSwipeRightTarget(
                sourceApp.key,
                "${LauncherConstants.SWIPE_TARGET_APP_PREFIX}${targetApp.key}"
            )
        }
    }

    fun assignSwipeRightShortcut(sourceApp: DisplayApp, shortcut: AppShortcutItem) {
        swipeTargetDialogAppKeyFlow.value = null
        val encoded = LauncherConstants.encodeShortcutTarget(
            packageName = shortcut.packageName,
            shortcutId = shortcut.id,
            userSerial = shortcut.userSerial
        )
        viewModelScope.launch {
            preferences.setSwipeRightTarget(sourceApp.key, encoded)
        }
    }

    fun clearSwipeRightTarget(sourceApp: DisplayApp) {
        swipeTargetDialogAppKeyFlow.value = null
        viewModelScope.launch { preferences.setSwipeRightTarget(sourceApp.key, null) }
    }

    fun openAppInfo(app: DisplayApp) {
        contextMenuAppKeyFlow.value = null
        appRepository.openAppInfo(app.info)
    }

    fun requestUninstall(app: DisplayApp) {
        contextMenuAppKeyFlow.value = null
        appRepository.requestUninstall(app.info)
    }

    fun setVisualMode(mode: VisualMode) {
        viewModelScope.launch { preferences.setVisualMode(mode) }
    }

    fun setTrueBlackAmoled(enabled: Boolean) {
        viewModelScope.launch { preferences.setTrueBlackAmoled(enabled) }
    }

    fun setShowWallpaper(enabled: Boolean) {
        viewModelScope.launch { preferences.setShowWallpaper(enabled) }
    }

    fun setDrawerBackgroundMode(mode: com.zeph.launcher.data.DrawerBackgroundMode) {
        viewModelScope.launch { preferences.setDrawerBackgroundMode(mode) }
    }

    fun setDrawerCustomColor(argb: Long) {
        viewModelScope.launch { preferences.setDrawerCustomColor(argb) }
    }

    fun setAutoLaunchSingleMatch(enabled: Boolean) {
        viewModelScope.launch { preferences.setAutoLaunchSingleMatch(enabled) }
    }

    fun performLockScreen(): Boolean {
        val ok = ZephAccessibilityService.lockScreen()
        if (!ok) showBanner("Enable Zeph Accessibility in Settings for double-tap lock")
        return ok
    }

    fun performExpandNotifications(): Boolean {
        val ok = ZephAccessibilityService.expandNotifications()
        if (!ok) showBanner("Enable Zeph Accessibility in Settings for swipe-down shade")
        return ok
    }

    fun performExpandQuickSettings(): Boolean {
        val ok = ZephAccessibilityService.expandQuickSettings()
        if (!ok) showBanner("Enable Zeph Accessibility in Settings for Quick Settings gesture")
        return ok
    }

    suspend fun exportBackupJson(): String = preferences.exportBackupJson()

    fun importBackupJson(rawJson: String) {
        viewModelScope.launch {
            preferences.importBackupJson(rawJson)
                .onSuccess { showBanner("Backup restored") }
                .onFailure { showBanner("Invalid Zeph backup file") }
        }
    }

    fun getCachedGlyphBitmap(appInfo: AppInfo, sizePx: Int, monochrome: Boolean = true): Bitmap? =
        appRepository.getCachedGlyphBitmap(appInfo, sizePx, monochrome)

    suspend fun loadGlyphBitmap(appInfo: AppInfo, sizePx: Int, monochrome: Boolean = true): Bitmap? =
        appRepository.loadGlyphBitmap(appInfo, sizePx, monochrome)

    fun clearStatusBanner() {
        statusBannerFlow.value = null
    }

    fun showBanner(message: String) {
        statusBannerFlow.value = message
    }

    private fun buildDisplayApps(
        rawApps: List<AppInfo>,
        settings: LauncherSettings,
        notifications: Map<String, NotificationPreview>
    ): List<DisplayApp> {
        val pinnedSet = settings.pinnedKeys.toSet()
        return rawApps.map { info ->
            DisplayApp(
                info = info,
                displayName = settings.customLabels[info.key] ?: info.label,
                isPinned = pinnedSet.contains(info.key),
                isHidden = settings.hiddenKeys.contains(info.key),
                isPauseGated = settings.pauseGatePackages.contains(info.packageName),
                swipeRightTarget = settings.swipeRightTargets[info.key],
                notificationPreview = notifications["${info.packageName}/${info.userSerial}"]
            )
        }
    }

    private data class DialogBundle(
        val contextKey: String?,
        val renameKey: String?,
        val swipeKey: String?,
        val shortcuts: List<AppShortcutItem>,
        val pauseGate: PauseGateRequest?
    )

    private data class SystemBundle(
        val surface: LauncherSurface,
        val query: String,
        val accessibilityConnected: Boolean,
        val notificationListenerConnected: Boolean,
        val banner: String?
    )
}
