package com.zeph.launcher.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.net.Uri
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.provider.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Lightweight repository caching installed launchable apps in memory and listening to
 * [LauncherApps.Callback] for install/uninstall/update events.
 * Uses [LauncherApps] + [UserManager] so work profiles and Samsung Secure Folder
 * boundaries are respected natively.
 */
class AppRepository(
    context: Context,
    private val iconCache: IconCache = IconCache()
) {
    private val appContext = context.applicationContext
    private val launcherApps = appContext.getSystemService(LauncherApps::class.java)
    private val userManager = appContext.getSystemService(UserManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val refreshLock = Any()
    private var refreshJob: Job? = null

    private val _apps = MutableStateFlow<List<AppInfo>>(emptyList())
    val apps: StateFlow<List<AppInfo>> = _apps.asStateFlow()

    private val _iconCacheVersion = MutableStateFlow(0)
    val iconCacheVersion: StateFlow<Int> = _iconCacheVersion.asStateFlow()

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) {
            iconCache.evictByPackage(packageName)
            _iconCacheVersion.value++
            refreshApps()
        }

        override fun onPackageAdded(packageName: String, user: UserHandle) = refreshApps()

        override fun onPackageChanged(packageName: String, user: UserHandle) {
            iconCache.evictByPackage(packageName)
            _iconCacheVersion.value++
            refreshApps()
        }

        override fun onPackagesAvailable(
            packageNames: Array<out String>,
            user: UserHandle,
            replacing: Boolean
        ) = refreshApps()

        override fun onPackagesUnavailable(
            packageNames: Array<out String>,
            user: UserHandle,
            replacing: Boolean
        ) {
            packageNames.forEach { iconCache.evictByPackage(it) }
            _iconCacheVersion.value++
            refreshApps()
        }
    }

    private var callbackRegistered = false

    fun start() {
        if (!callbackRegistered && launcherApps != null) {
            runCatching {
                launcherApps.registerCallback(callback)
                callbackRegistered = true
            }
        }
        refreshApps()
    }

    fun stop() {
        if (callbackRegistered && launcherApps != null) {
            runCatching {
                launcherApps.unregisterCallback(callback)
                callbackRegistered = false
            }
        }
        synchronized(refreshLock) {
            refreshJob?.cancel()
            refreshJob = null
        }
        scope.cancel()
        iconCache.clear()
        _iconCacheVersion.value++
    }

    fun refreshApps() {
        synchronized(refreshLock) {
            refreshJob?.cancel()
            refreshJob = scope.launch {
                val loaded = loadInstalledApps()
                if (isActive) {
                    _apps.value = loaded
                }
            }
        }
    }

    private fun resolveUser(serial: Long): UserHandle? =
        userManager?.getUserForSerialNumber(serial)

    private fun loadInstalledApps(): List<AppInfo> {
        val la = launcherApps ?: return emptyList()
        val um = userManager ?: return emptyList()
        val myPackage = appContext.packageName
        val primaryUser = Process.myUserHandle()
        val profiles = runCatching { um.userProfiles }.getOrDefault(listOf(primaryUser))

        val result = ArrayList<AppInfo>(64)
        for (userHandle in profiles) {
            val serial = um.getSerialNumberForUser(userHandle)
            val isWork = userHandle != primaryUser
            val activities = runCatching { la.getActivityList(null, userHandle) }.getOrDefault(emptyList())
            for (info in activities) {
                val component = info.componentName
                if (component.packageName == myPackage) continue
                result.add(
                    AppInfo(
                        packageName = component.packageName,
                        activityName = component.className,
                        userSerial = serial,
                        label = info.label?.toString()?.trim().orEmpty().ifEmpty { component.packageName },
                        isWorkProfile = isWork
                    )
                )
            }
        }

        result.sortWith(compareBy<AppInfo> { it.label.lowercase() }.thenBy { it.packageName })
        return result
    }

    fun getCachedGlyphBitmap(appInfo: AppInfo, sizePx: Int, monochrome: Boolean = true): Bitmap? =
        iconCache.getCached(appInfo.key, sizePx, monochrome)

    suspend fun loadGlyphBitmap(appInfo: AppInfo, sizePx: Int, monochrome: Boolean = true): Bitmap? =
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            val la = launcherApps ?: return@withContext null
            val userHandle = resolveUser(appInfo.userSerial) ?: return@withContext null
            iconCache.getOrLoad(appInfo.key, sizePx, monochrome) {
                val intent = Intent(Intent.ACTION_MAIN).apply {
                    component = ComponentName(appInfo.packageName, appInfo.activityName)
                }
                runCatching {
                    la.resolveActivity(intent, userHandle)?.getIcon(0)
                }.getOrNull()
            }
        }

    fun launchApp(appInfo: AppInfo): Boolean {
        val la = launcherApps ?: return false
        val userHandle = resolveUser(appInfo.userSerial) ?: return false
        val component = ComponentName(appInfo.packageName, appInfo.activityName)
        return runCatching {
            la.startMainActivity(component, userHandle, null, null)
            true
        }.getOrDefault(false)
    }

    fun getAppShortcuts(appInfo: AppInfo): List<AppShortcutItem> {
        val la = launcherApps ?: return emptyList()
        val userHandle = resolveUser(appInfo.userSerial) ?: return emptyList()
        val query = LauncherApps.ShortcutQuery().apply {
            setPackage(appInfo.packageName)
            setQueryFlags(
                LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
            )
        }
        return runCatching {
            la.getShortcuts(query, userHandle).orEmpty().mapNotNull { shortcut ->
                if (!shortcut.isEnabled) return@mapNotNull null
                val label = (shortcut.shortLabel ?: shortcut.longLabel)?.toString()?.trim()
                if (label.isNullOrEmpty()) null else AppShortcutItem(
                    id = shortcut.id,
                    packageName = shortcut.getPackage(),
                    shortLabel = label,
                    userSerial = appInfo.userSerial
                )
            }
        }.getOrDefault(emptyList())
    }

    fun launchShortcut(packageName: String, shortcutId: String, userSerial: Long): Boolean {
        val la = launcherApps ?: return false
        val userHandle = resolveUser(userSerial) ?: return false
        return runCatching {
            la.startShortcut(packageName, shortcutId, null, null, userHandle)
            true
        }.getOrDefault(false)
    }

    fun openAppInfo(appInfo: AppInfo) {
        val userHandle = resolveUser(appInfo.userSerial) ?: return
        val la = launcherApps
        if (la != null) {
            val component = ComponentName(appInfo.packageName, appInfo.activityName)
            val started = runCatching {
                la.startAppDetailsActivity(component, userHandle, null, null)
                true
            }.getOrDefault(false)
            if (started) return
        }
        if (userHandle != Process.myUserHandle()) return
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", appInfo.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { appContext.startActivity(intent) }
    }

    fun requestUninstall(appInfo: AppInfo) {
        val userHandle = resolveUser(appInfo.userSerial) ?: return
        val intent = Intent(Intent.ACTION_DELETE).apply {
            data = Uri.fromParts("package", appInfo.packageName, null)
            putExtra(Intent.EXTRA_USER, userHandle)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { appContext.startActivity(intent) }
            .onFailure { openAppInfo(appInfo) }
    }

    fun onTrimMemory(level: Int) {
        iconCache.trimMemory(level)
    }
}
