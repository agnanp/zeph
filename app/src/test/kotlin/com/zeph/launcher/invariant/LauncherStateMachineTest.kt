package com.zeph.launcher.invariant

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.zeph.launcher.data.DrawerBackgroundMode
import com.zeph.launcher.data.LauncherConstants
import com.zeph.launcher.data.LauncherPreferences
import com.zeph.launcher.data.LauncherSettings
import com.zeph.launcher.data.VisualMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.random.Random

/**
 * Model-based stateful verification (lightweight formal invariant checking) for
 * [LauncherPreferences]. Executes hundreds of randomized state transitions against
 * an independent mathematical reference model and asserts all global invariants
 * and exact model equivalence after EVERY single transition.
 */
class LauncherStateMachineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class ReferenceModel {
        var visualMode: VisualMode = VisualMode.TYPOGRAPHIC
        var trueBlackAmoled: Boolean = true
        var showWallpaper: Boolean = false
        var drawerBackgroundMode: DrawerBackgroundMode = DrawerBackgroundMode.WALLPAPER_GRADIENT
        var drawerCustomColorArgb: Long = 0xFF0B1324L
        var autoLaunchSingleMatch: Boolean = true
        val pinnedKeys: MutableList<String> = mutableListOf()
        val hiddenKeys: MutableSet<String> = mutableSetOf()
        val customLabels: MutableMap<String, String> = mutableMapOf()
        val pauseGatePackages: MutableSet<String> = mutableSetOf()
        val swipeRightTargets: MutableMap<String, String> = mutableMapOf()

        fun togglePin(appKey: String, installedKeys: Set<String>? = null) {
            if (installedKeys != null) {
                pinnedKeys.retainAll(installedKeys)
            }
            if (appKey in pinnedKeys) {
                pinnedKeys.remove(appKey)
            } else if (pinnedKeys.size < LauncherConstants.MAX_PINNED_APPS) {
                pinnedKeys.add(appKey)
                hiddenKeys.remove(appKey)
            }
        }

        fun setHidden(appKey: String, hidden: Boolean) {
            if (hidden) {
                hiddenKeys.add(appKey)
                pinnedKeys.remove(appKey)
            } else {
                hiddenKeys.remove(appKey)
            }
        }

        fun setCustomLabel(appKey: String, newLabel: String?) {
            val trimmed = newLabel?.trim().orEmpty()
            if (trimmed.isEmpty()) customLabels.remove(appKey) else customLabels[appKey] = trimmed
        }

        fun togglePauseGate(pkg: String) {
            if (!pauseGatePackages.remove(pkg)) pauseGatePackages.add(pkg)
        }

        fun setSwipeRightTarget(appKey: String, target: String?) {
            if (target.isNullOrBlank()) {
                swipeRightTargets.remove(appKey)
                return
            }
            val valid = (target.startsWith(LauncherConstants.SWIPE_TARGET_APP_PREFIX) &&
                target.removePrefix(LauncherConstants.SWIPE_TARGET_APP_PREFIX).isNotBlank()) ||
                LauncherConstants.parseShortcutTarget(target) != null
            if (!valid) swipeRightTargets.remove(appKey) else swipeRightTargets[appKey] = target
        }

        fun setDrawerCustomColor(argb: Long) {
            drawerCustomColorArgb = 0xFF000000L or (argb and 0x00FFFFFFL)
        }
    }

    private fun assertGlobalInvariants(state: LauncherSettings, context: String) {
        assertTrue(
            "$context: pinnedKeys exceeded MAX_PINNED_APPS (${state.pinnedKeys.size})",
            state.pinnedKeys.size <= LauncherConstants.MAX_PINNED_APPS
        )
        assertEquals(
            "$context: pinnedKeys contains duplicates: ${state.pinnedKeys}",
            state.pinnedKeys.size,
            state.pinnedKeys.toSet().size
        )
        assertTrue(
            "$context: pinnedKeys and hiddenKeys must be disjoint, overlap=${state.pinnedKeys.toSet().intersect(state.hiddenKeys)}",
            state.pinnedKeys.toSet().intersect(state.hiddenKeys).isEmpty()
        )
        assertTrue(
            "$context: customLabels must be non-blank and trimmed: ${state.customLabels}",
            state.customLabels.values.all { it.isNotBlank() && it == it.trim() }
        )
        assertEquals(
            "$context: drawerCustomColorArgb must always be opaque 0xFF",
            0xFFL,
            (state.drawerCustomColorArgb ushr 24) and 0xFFL
        )
        assertTrue(
            "$context: swipeRightTargets contains invalid wire value: ${state.swipeRightTargets}",
            state.swipeRightTargets.values.all { target ->
                (target.startsWith(LauncherConstants.SWIPE_TARGET_APP_PREFIX) &&
                    target.removePrefix(LauncherConstants.SWIPE_TARGET_APP_PREFIX).isNotBlank()) ||
                    LauncherConstants.parseShortcutTarget(target) != null
            }
        )
    }

    private fun assertMatchesModel(model: ReferenceModel, actual: LauncherSettings, context: String) {
        assertEquals("$context: visualMode mismatch", model.visualMode, actual.visualMode)
        assertEquals("$context: trueBlackAmoled mismatch", model.trueBlackAmoled, actual.trueBlackAmoled)
        assertEquals("$context: showWallpaper mismatch", model.showWallpaper, actual.showWallpaper)
        assertEquals("$context: drawerBackgroundMode mismatch", model.drawerBackgroundMode, actual.drawerBackgroundMode)
        assertEquals("$context: drawerCustomColorArgb mismatch", model.drawerCustomColorArgb, actual.drawerCustomColorArgb)
        assertEquals("$context: autoLaunchSingleMatch mismatch", model.autoLaunchSingleMatch, actual.autoLaunchSingleMatch)
        assertEquals("$context: pinnedKeys mismatch", model.pinnedKeys, actual.pinnedKeys)
        assertEquals("$context: hiddenKeys mismatch", model.hiddenKeys, actual.hiddenKeys)
        assertEquals("$context: customLabels mismatch", model.customLabels, actual.customLabels)
        assertEquals("$context: pauseGatePackages mismatch", model.pauseGatePackages, actual.pauseGatePackages)
        assertEquals("$context: swipeRightTargets mismatch", model.swipeRightTargets, actual.swipeRightTargets)
    }

    @Test
    fun statefulTransitionTracePreservesAllInvariantsAndModelEquivalence() = runTest {
        val universe = (1..12).map { "com.app$it/.Main/${if (it % 4 == 0) 10L else 0L}" }
        val packages = (1..12).map { "com.app$it" }
        val seeds = listOf(0x1001L, 0x2002L, 0x3003L)

        for (seed in seeds) {
            val rng = Random(seed)
            val store = PreferenceDataStoreFactory.create(
                produceFile = { tempFolder.newFile("state_machine_$seed.preferences_pb") }
            )
            val prefs = LauncherPreferences(store)
            val model = ReferenceModel()

            repeat(100) { step ->
                val ctx = "seed=$seed step=$step"
                val key = universe[rng.nextInt(universe.size)]
                val pkg = packages[rng.nextInt(packages.size)]

                when (rng.nextInt(13)) {
                    0 -> {
                        prefs.togglePin(key)
                        model.togglePin(key)
                    }
                    1 -> {
                        val installed = universe.filter { rng.nextBoolean() }.toSet() + key
                        prefs.togglePin(key, installedKeys = installed)
                        model.togglePin(key, installedKeys = installed)
                    }
                    2 -> {
                        val hide = rng.nextBoolean()
                        prefs.setHidden(key, hide)
                        model.setHidden(key, hide)
                    }
                    3 -> {
                        val label = listOf(null, "", "   ", "  Alias $step  ", "App$step")[rng.nextInt(5)]
                        prefs.setCustomLabel(key, label)
                        model.setCustomLabel(key, label)
                    }
                    4 -> {
                        prefs.togglePauseGate(pkg)
                        model.togglePauseGate(pkg)
                    }
                    5 -> {
                        val target = when (rng.nextInt(5)) {
                            0 -> null
                            1 -> ""
                            2 -> "${LauncherConstants.SWIPE_TARGET_APP_PREFIX}${universe[rng.nextInt(universe.size)]}"
                            3 -> LauncherConstants.encodeShortcutTarget(pkg, "chat|$step", rng.nextLong(0L, 20L))
                            else -> "malformed:garbage"
                        }
                        prefs.setSwipeRightTarget(key, target)
                        model.setSwipeRightTarget(key, target)
                    }
                    6 -> {
                        val mode = VisualMode.entries[rng.nextInt(VisualMode.entries.size)]
                        prefs.setVisualMode(mode)
                        model.visualMode = mode
                    }
                    7 -> {
                        val enabled = rng.nextBoolean()
                        prefs.setTrueBlackAmoled(enabled)
                        model.trueBlackAmoled = enabled
                    }
                    8 -> {
                        val enabled = rng.nextBoolean()
                        prefs.setShowWallpaper(enabled)
                        model.showWallpaper = enabled
                    }
                    9 -> {
                        val mode = DrawerBackgroundMode.entries[rng.nextInt(DrawerBackgroundMode.entries.size)]
                        prefs.setDrawerBackgroundMode(mode)
                        model.drawerBackgroundMode = mode
                    }
                    10 -> {
                        val rawColor = rng.nextLong()
                        prefs.setDrawerCustomColor(rawColor)
                        model.setDrawerCustomColor(rawColor)
                    }
                    11 -> {
                        val enabled = rng.nextBoolean()
                        prefs.setAutoLaunchSingleMatch(enabled)
                        model.autoLaunchSingleMatch = enabled
                    }
                    12 -> {
                        // Backup export -> re-import idempotence & invalid-import atomicity
                        val exported1 = prefs.exportBackupJson()
                        assertTrue("$ctx: valid export failed to re-import", prefs.importBackupJson(exported1).isSuccess)
                        val exported2 = prefs.exportBackupJson()
                        assertEquals("$ctx: backup export->import->export is not idempotent", exported1, exported2)
                        assertTrue("$ctx: invalid JSON must fail", prefs.importBackupJson("""{"schema":"bad","version":1}""").isFailure)
                    }
                }

                val actual = prefs.settingsFlow.first()
                assertGlobalInvariants(actual, ctx)
                assertMatchesModel(model, actual, ctx)
            }
        }
    }
}
