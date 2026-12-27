package com.zeph.launcher.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException
import java.time.LocalDate

private val Context.zephDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "zeph_launcher_prefs",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

class LauncherPreferences(
    private val dataStore: DataStore<Preferences>
) {
    constructor(context: Context) : this(context.applicationContext.zephDataStore)

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    val settingsFlow: Flow<LauncherSettings> = dataStore.data
        .catch { e ->
            if (e is IOException) emit(emptyPreferences()) else throw e
        }
        .map { prefs ->
        val today = LocalDate.now().toString()
        val storedDate = prefs[KEY_LAUNCH_COUNT_DATE] ?: today
        val rawCounts = decodeStringIntMap(prefs[KEY_DAILY_LAUNCH_COUNTS])
        val counts = if (storedDate == today) rawCounts else emptyMap()

        LauncherSettings(
            visualMode = prefs[KEY_VISUAL_MODE]?.let { runCatching { VisualMode.valueOf(it) }.getOrNull() }
                ?: VisualMode.TYPOGRAPHIC,
            trueBlackAmoled = prefs[KEY_TRUE_BLACK_AMOLED] ?: true,
            showWallpaper = prefs[KEY_SHOW_WALLPAPER] ?: false,
            drawerBackgroundMode = prefs[KEY_DRAWER_BG_MODE]
                ?.let { runCatching { DrawerBackgroundMode.valueOf(it) }.getOrNull() }
                ?: DrawerBackgroundMode.WALLPAPER_GRADIENT,
            drawerCustomColorArgb = prefs[KEY_DRAWER_CUSTOM_COLOR] ?: 0xFF0B1324L,
            autoLaunchSingleMatch = prefs[KEY_AUTO_LAUNCH_SINGLE] ?: true,
            pinnedKeys = decodeOrderedList(prefs[KEY_PINNED_APPS]),
            hiddenKeys = prefs[KEY_HIDDEN_APPS] ?: emptySet(),
            customLabels = decodeStringMap(prefs[KEY_CUSTOM_LABELS]),
            pauseGatePackages = prefs[KEY_PAUSE_GATE_PACKAGES] ?: emptySet(),
            swipeRightTargets = decodeStringMap(prefs[KEY_SWIPE_RIGHT_TARGETS]),
            dailyLaunchCounts = counts,
            launchCountDate = today
        )
    }

    suspend fun setVisualMode(mode: VisualMode) {
        dataStore.edit { it[KEY_VISUAL_MODE] = mode.name }
    }

    suspend fun setTrueBlackAmoled(enabled: Boolean) {
        dataStore.edit { it[KEY_TRUE_BLACK_AMOLED] = enabled }
    }

    suspend fun setShowWallpaper(enabled: Boolean) {
        dataStore.edit { it[KEY_SHOW_WALLPAPER] = enabled }
    }

    suspend fun setDrawerBackgroundMode(mode: DrawerBackgroundMode) {
        dataStore.edit { it[KEY_DRAWER_BG_MODE] = mode.name }
    }

    suspend fun setDrawerCustomColor(argb: Long) {
        dataStore.edit { it[KEY_DRAWER_CUSTOM_COLOR] = 0xFF000000L or (argb and 0x00FFFFFFL) }
    }

    suspend fun setAutoLaunchSingleMatch(enabled: Boolean) {
        dataStore.edit { it[KEY_AUTO_LAUNCH_SINGLE] = enabled }
    }

    suspend fun togglePin(appKey: String, installedKeys: Set<String>? = null) {
        dataStore.edit { prefs ->
            val current = decodeOrderedList(prefs[KEY_PINNED_APPS]).distinct().toMutableList()
            if (installedKeys != null) {
                current.retainAll(installedKeys)
            }
            if (current.contains(appKey)) {
                current.remove(appKey)
            } else if (current.size < LauncherConstants.MAX_PINNED_APPS) {
                current.add(appKey)
                val hidden = prefs[KEY_HIDDEN_APPS]
                if (hidden != null && appKey in hidden) {
                    prefs[KEY_HIDDEN_APPS] = hidden - appKey
                }
            }
            prefs[KEY_PINNED_APPS] = encodeOrderedList(current)
        }
    }

    suspend fun setPinnedKeysIfEmpty(keys: List<String>) {
        dataStore.edit { prefs ->
            if (!prefs.contains(KEY_PINNED_APPS) && keys.isNotEmpty()) {
                val hidden = prefs[KEY_HIDDEN_APPS] ?: emptySet()
                val sanitized = keys.distinct().filterNot { it in hidden }.take(LauncherConstants.MAX_PINNED_APPS)
                if (sanitized.isNotEmpty()) {
                    prefs[KEY_PINNED_APPS] = encodeOrderedList(sanitized)
                }
            }
        }
    }

    suspend fun setHidden(appKey: String, hidden: Boolean) {
        dataStore.edit { prefs ->
            val current = (prefs[KEY_HIDDEN_APPS] ?: emptySet()).toMutableSet()
            if (hidden) {
                current.add(appKey)
                val pinned = decodeOrderedList(prefs[KEY_PINNED_APPS]).filterNot { it == appKey }
                prefs[KEY_PINNED_APPS] = encodeOrderedList(pinned)
            } else {
                current.remove(appKey)
            }
            prefs[KEY_HIDDEN_APPS] = current
        }
    }

    suspend fun setCustomLabel(appKey: String, newLabel: String?) {
        dataStore.edit { prefs ->
            val current = decodeStringMap(prefs[KEY_CUSTOM_LABELS]).toMutableMap()
            val trimmed = newLabel?.trim().orEmpty()
            if (trimmed.isEmpty()) {
                current.remove(appKey)
            } else {
                current[appKey] = trimmed
            }
            prefs[KEY_CUSTOM_LABELS] = json.encodeToString(current)
        }
    }

    suspend fun togglePauseGate(packageName: String) {
        dataStore.edit { prefs ->
            val current = (prefs[KEY_PAUSE_GATE_PACKAGES] ?: emptySet()).toMutableSet()
            if (current.contains(packageName)) {
                current.remove(packageName)
            } else {
                current.add(packageName)
            }
            prefs[KEY_PAUSE_GATE_PACKAGES] = current
        }
    }

    suspend fun setSwipeRightTarget(appKey: String, target: String?) {
        dataStore.edit { prefs ->
            val current = decodeStringMap(prefs[KEY_SWIPE_RIGHT_TARGETS]).toMutableMap()
            if (target.isNullOrBlank() || !isValidSwipeTarget(target)) {
                current.remove(appKey)
            } else {
                current[appKey] = target
            }
            prefs[KEY_SWIPE_RIGHT_TARGETS] = json.encodeToString(current)
        }
    }

    suspend fun incrementDailyLaunchCount(packageName: String, today: String = LocalDate.now().toString()): Int {
        var updatedCount = 1
        dataStore.edit { prefs ->
            val storedDate = prefs[KEY_LAUNCH_COUNT_DATE]
            val current = if (storedDate == today) {
                decodeStringIntMap(prefs[KEY_DAILY_LAUNCH_COUNTS]).toMutableMap()
            } else {
                mutableMapOf()
            }
            updatedCount = (current[packageName] ?: 0) + 1
            current[packageName] = updatedCount
            prefs[KEY_LAUNCH_COUNT_DATE] = today
            prefs[KEY_DAILY_LAUNCH_COUNTS] = json.encodeToString(current)
        }
        return updatedCount
    }

    suspend fun exportBackupJson(): String {
        val current = settingsFlow.first()
        val backup = LauncherBackupData(
            schema = LauncherConstants.BACKUP_SCHEMA,
            version = LauncherConstants.BACKUP_VERSION,
            visualMode = current.visualMode.name,
            trueBlackAmoled = current.trueBlackAmoled,
            showWallpaper = current.showWallpaper,
            drawerBackgroundMode = current.drawerBackgroundMode.name,
            drawerCustomColorArgb = current.drawerCustomColorArgb,
            autoLaunchSingleMatch = current.autoLaunchSingleMatch,
            pinnedKeys = current.pinnedKeys,
            hiddenKeys = current.hiddenKeys.sorted(),
            customLabels = current.customLabels,
            pauseGatePackages = current.pauseGatePackages.sorted(),
            swipeRightTargets = current.swipeRightTargets
        )
        return json.encodeToString(backup)
    }

    suspend fun importBackupJson(rawJson: String): Result<Unit> = runCatching {
        val backup = json.decodeFromString<LauncherBackupData>(rawJson)
        require(backup.schema == LauncherConstants.BACKUP_SCHEMA) { "Not a Zeph backup file" }
        require(backup.version == LauncherConstants.BACKUP_VERSION) { "Unsupported backup version: ${backup.version}" }
        val visualMode = runCatching { VisualMode.valueOf(backup.visualMode) }.getOrDefault(VisualMode.TYPOGRAPHIC)
        val drawerBgMode = runCatching { DrawerBackgroundMode.valueOf(backup.drawerBackgroundMode) }
            .getOrDefault(DrawerBackgroundMode.WALLPAPER_GRADIENT)
        val sanitizedCustomLabels = backup.customLabels
            .mapValues { it.value.trim() }
            .filterValues { it.isNotEmpty() }
        val sanitizedSwipeTargets = backup.swipeRightTargets
            .filterValues { isValidSwipeTarget(it) }
        dataStore.edit { prefs ->
            prefs[KEY_VISUAL_MODE] = visualMode.name
            prefs[KEY_TRUE_BLACK_AMOLED] = backup.trueBlackAmoled
            prefs[KEY_SHOW_WALLPAPER] = backup.showWallpaper
            prefs[KEY_DRAWER_BG_MODE] = drawerBgMode.name
            prefs[KEY_DRAWER_CUSTOM_COLOR] = 0xFF000000L or (backup.drawerCustomColorArgb and 0x00FFFFFFL)
            prefs[KEY_AUTO_LAUNCH_SINGLE] = backup.autoLaunchSingleMatch
            val hiddenSet = backup.hiddenKeys.toSet()
            prefs[KEY_PINNED_APPS] = encodeOrderedList(
                backup.pinnedKeys.distinct().filterNot { it in hiddenSet }.take(LauncherConstants.MAX_PINNED_APPS)
            )
            prefs[KEY_HIDDEN_APPS] = hiddenSet
            prefs[KEY_CUSTOM_LABELS] = json.encodeToString(sanitizedCustomLabels)
            prefs[KEY_PAUSE_GATE_PACKAGES] = backup.pauseGatePackages.toSet()
            prefs[KEY_SWIPE_RIGHT_TARGETS] = json.encodeToString(sanitizedSwipeTargets)
        }
        Unit
    }.onFailure { if (it is CancellationException) throw it }

    private fun isValidSwipeTarget(target: String): Boolean {
        if (target.startsWith(LauncherConstants.SWIPE_TARGET_APP_PREFIX)) {
            return target.removePrefix(LauncherConstants.SWIPE_TARGET_APP_PREFIX).isNotBlank()
        }
        return LauncherConstants.parseShortcutTarget(target) != null
    }

    private fun decodeOrderedList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
    }

    private fun encodeOrderedList(list: List<String>): String = json.encodeToString(list)

    private fun decodeStringMap(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching { json.decodeFromString<Map<String, String>>(raw) }.getOrDefault(emptyMap())
    }

    private fun decodeStringIntMap(raw: String?): Map<String, Int> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching { json.decodeFromString<Map<String, Int>>(raw) }.getOrDefault(emptyMap())
    }

    companion object {
        private val KEY_VISUAL_MODE = stringPreferencesKey("visual_mode")
        private val KEY_TRUE_BLACK_AMOLED = booleanPreferencesKey("true_black_amoled")
        private val KEY_SHOW_WALLPAPER = booleanPreferencesKey("show_wallpaper")
        private val KEY_DRAWER_BG_MODE = stringPreferencesKey("drawer_background_mode")
        private val KEY_DRAWER_CUSTOM_COLOR = longPreferencesKey("drawer_custom_color_argb")
        private val KEY_AUTO_LAUNCH_SINGLE = booleanPreferencesKey("auto_launch_single")
        private val KEY_PINNED_APPS = stringPreferencesKey("pinned_apps_json")
        private val KEY_HIDDEN_APPS = stringSetPreferencesKey("hidden_apps")
        private val KEY_CUSTOM_LABELS = stringPreferencesKey("custom_labels_json")
        private val KEY_PAUSE_GATE_PACKAGES = stringSetPreferencesKey("pause_gate_packages")
        private val KEY_SWIPE_RIGHT_TARGETS = stringPreferencesKey("swipe_right_targets_json")
        private val KEY_DAILY_LAUNCH_COUNTS = stringPreferencesKey("daily_launch_counts_json")
        private val KEY_LAUNCH_COUNT_DATE = stringPreferencesKey("launch_count_date")
    }
}
