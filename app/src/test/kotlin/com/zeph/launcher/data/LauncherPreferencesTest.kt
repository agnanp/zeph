package com.zeph.launcher.data

import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class LauncherPreferencesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun createPrefs(name: String): LauncherPreferences {
        val store = PreferenceDataStoreFactory.create(
            produceFile = { tempFolder.newFile("$name.preferences_pb") }
        )
        return LauncherPreferences(store)
    }

    @Test
    fun pinEnforcesMaxSevenAndHideUnpinsApp() = runTest {
        val prefs = createPrefs("pins")
        for (i in 1..8) {
            prefs.togglePin("com.app$i/.Main/0")
        }

        val afterPins = prefs.settingsFlow.first()
        assertEquals(LauncherConstants.MAX_PINNED_APPS, afterPins.pinnedKeys.size)
        assertFalse(afterPins.pinnedKeys.contains("com.app8/.Main/0"))

        prefs.setHidden("com.app1/.Main/0", true)
        val afterHide = prefs.settingsFlow.first()
        assertTrue(afterHide.hiddenKeys.contains("com.app1/.Main/0"))
        assertFalse(afterHide.pinnedKeys.contains("com.app1/.Main/0"))
    }

    @Test
    fun dailyLaunchCounterResetsOnNewDate() = runTest {
        val prefs = createPrefs("daily")
        assertEquals(1, prefs.incrementDailyLaunchCount("com.social.app", today = "2026-12-24"))
        assertEquals(2, prefs.incrementDailyLaunchCount("com.social.app", today = "2026-12-24"))
        // Next calendar day resets count back to 1
        assertEquals(1, prefs.incrementDailyLaunchCount("com.social.app", today = "2026-12-25"))
    }

    @Test
    fun backupExportImportRoundTripsAndRejectsUnrelatedJson() = runTest {
        val source = createPrefs("backup_src")
        source.setVisualMode(VisualMode.MINIMAL_GLYPH)
        source.setTrueBlackAmoled(false)
        source.setShowWallpaper(true)
        source.setDrawerBackgroundMode(DrawerBackgroundMode.CUSTOM_COLOR)
        source.setDrawerCustomColor(0xFF0A1A14L)
        source.setAutoLaunchSingleMatch(false)
        source.togglePin("com.whatsapp/.Main/0")
        source.setCustomLabel("com.whatsapp/.Main/0", "WA")
        source.setHidden("com.bloat/.Main/0", true)
        source.togglePauseGate("com.instagram.android")
        val shortcutTarget = LauncherConstants.encodeShortcutTarget("com.whatsapp", "chat|123|abc", 0L)
        source.setSwipeRightTarget("com.whatsapp/.Main/0", shortcutTarget)

        val exported = source.exportBackupJson()

        val target = createPrefs("backup_dst")
        assertTrue(target.importBackupJson(exported).isSuccess)

        val restored = target.settingsFlow.first()
        assertEquals(VisualMode.MINIMAL_GLYPH, restored.visualMode)
        assertFalse(restored.trueBlackAmoled)
        assertTrue(restored.showWallpaper)
        assertEquals(DrawerBackgroundMode.CUSTOM_COLOR, restored.drawerBackgroundMode)
        assertEquals(0xFF0A1A14L, restored.drawerCustomColorArgb)
        assertFalse(restored.autoLaunchSingleMatch)
        assertEquals(listOf("com.whatsapp/.Main/0"), restored.pinnedKeys)
        assertEquals("WA", restored.customLabels["com.whatsapp/.Main/0"])
        assertEquals(setOf("com.bloat/.Main/0"), restored.hiddenKeys)
        assertEquals(setOf("com.instagram.android"), restored.pauseGatePackages)
        assertEquals(shortcutTarget, restored.swipeRightTargets["com.whatsapp/.Main/0"])

        // Unrelated JSON objects must fail and NOT wipe restored settings
        assertTrue(target.importBackupJson("{}").isFailure)
        assertTrue(target.importBackupJson("""{"foo":"bar"}""").isFailure)
        assertTrue(target.importBackupJson("""{"schema":"other","version":1}""").isFailure)
        assertTrue(target.importBackupJson("""{"schema":"zeph-launcher-backup","version":99}""").isFailure)

        val afterInvalid = target.settingsFlow.first()
        assertEquals(listOf("com.whatsapp/.Main/0"), afterInvalid.pinnedKeys)
        assertEquals("WA", afterInvalid.customLabels["com.whatsapp/.Main/0"])
    }

    @Test
    fun shortcutTargetParsingHandlesPipeCharactersInShortcutId() {
        val encoded = LauncherConstants.encodeShortcutTarget("com.chat.app", "thread|user|42", 10L)
        val parsed = LauncherConstants.parseShortcutTarget(encoded)
        assertNotNull(parsed)
        assertEquals("com.chat.app", parsed!!.packageName)
        assertEquals("thread|user|42", parsed.shortcutId)
        assertEquals(10L, parsed.userSerial)

        assertNull(LauncherConstants.parseShortcutTarget("app:com.chat.app/.Main/0"))
        assertNull(LauncherConstants.parseShortcutTarget("shortcut:bad"))
        assertNull(LauncherConstants.parseShortcutTarget("shortcut:   |   |-1"))
        assertNull(LauncherConstants.parseShortcutTarget("shortcut:   |id|0"))
        assertNull(LauncherConstants.parseShortcutTarget("shortcut:com.app|   |0"))
        assertNull(LauncherConstants.parseShortcutTarget("shortcut:com.app|id|-1"))
    }

    @Test
    fun togglePinPrunesUninstalledKeysToFreePinSlots() = runTest {
        val prefs = createPrefs("pins_prune")
        for (i in 1..LauncherConstants.MAX_PINNED_APPS) {
            prefs.togglePin("com.app$i/.Main/0")
        }

        // Simulate app2 and app4 being uninstalled; app8 is newly installed and should now fit.
        val installedKeys = setOf(
            "com.app1/.Main/0",
            "com.app3/.Main/0",
            "com.app5/.Main/0",
            "com.app6/.Main/0",
            "com.app7/.Main/0",
            "com.app8/.Main/0"
        )
        prefs.togglePin("com.app8/.Main/0", installedKeys = installedKeys)

        val updated = prefs.settingsFlow.first()
        assertEquals(
            listOf(
                "com.app1/.Main/0",
                "com.app3/.Main/0",
                "com.app5/.Main/0",
                "com.app6/.Main/0",
                "com.app7/.Main/0",
                "com.app8/.Main/0"
            ),
            updated.pinnedKeys
        )
    }

    @Test
    fun importBackupJsonDeduplicatesPinnedKeysAndStripsHiddenKeys() = runTest {
        val prefs = createPrefs("backup_sanitize")
        val backupJson = """
            {
              "schema": "${LauncherConstants.BACKUP_SCHEMA}",
              "version": ${LauncherConstants.BACKUP_VERSION},
              "pinnedKeys": [
                "com.app1/.Main/0",
                "com.hidden/.Main/0",
                "com.app1/.Main/0",
                "com.app2/.Main/0",
                "com.app2/.Main/0",
                "com.app3/.Main/0",
                "com.app4/.Main/0",
                "com.app5/.Main/0",
                "com.app6/.Main/0",
                "com.app7/.Main/0",
                "com.app8/.Main/0"
              ],
              "hiddenKeys": [
                "com.hidden/.Main/0",
                "com.other.hidden/.Main/0"
              ]
            }
        """.trimIndent()

        assertTrue(prefs.importBackupJson(backupJson).isSuccess)

        val restored = prefs.settingsFlow.first()
        assertEquals(
            listOf(
                "com.app1/.Main/0",
                "com.app2/.Main/0",
                "com.app3/.Main/0",
                "com.app4/.Main/0",
                "com.app5/.Main/0",
                "com.app6/.Main/0",
                "com.app7/.Main/0"
            ),
            restored.pinnedKeys
        )
        assertFalse(restored.pinnedKeys.contains("com.hidden/.Main/0"))
        assertEquals(
            setOf("com.hidden/.Main/0", "com.other.hidden/.Main/0"),
            restored.hiddenKeys
        )
    }

    @Test
    fun corruptedPreferencesFileAndIoExceptionRecoverCleanly() = runTest {
        val corruptedFile = tempFolder.newFile("corrupted.preferences_pb").apply {
            writeBytes(byteArrayOf(0xFF.toByte(), 0x00, 0xFE.toByte(), 0x42, 0x13, 0x37))
        }
        val store = PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            produceFile = { corruptedFile }
        )
        val prefs = LauncherPreferences(store)

        val recovered = prefs.settingsFlow.first()
        assertEquals(VisualMode.TYPOGRAPHIC, recovered.visualMode)
        assertTrue(recovered.pinnedKeys.isEmpty())

        prefs.setVisualMode(VisualMode.MINIMAL_GLYPH)
        assertEquals(VisualMode.MINIMAL_GLYPH, prefs.settingsFlow.first().visualMode)

        val failingStore = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flow { throw IOException("simulated read failure") }
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
                throw IOException("simulated write failure")
        }
        val fallback = LauncherPreferences(failingStore).settingsFlow.first()
        assertEquals(VisualMode.TYPOGRAPHIC, fallback.visualMode)
        assertTrue(fallback.pinnedKeys.isEmpty())
    }

    @Test
    fun importBackupJsonSanitizesCustomLabelsAndSwipeRightTargets() = runTest {
        val prefs = createPrefs("backup_sanitize_maps")
        val validShortcut = LauncherConstants.encodeShortcutTarget("com.whatsapp", "chat|42", 0L)
        val backupJson = """
            {
              "schema": "${LauncherConstants.BACKUP_SCHEMA}",
              "version": ${LauncherConstants.BACKUP_VERSION},
              "customLabels": {
                "com.app1/.Main/0": "  Trimmed Name  ",
                "com.app2/.Main/0": "   ",
                "com.app3/.Main/0": ""
              },
              "swipeRightTargets": {
                "com.app1/.Main/0": "app:com.app2/.Main/0",
                "com.app2/.Main/0": "$validShortcut",
                "com.app3/.Main/0": "app:",
                "com.app4/.Main/0": "app:   ",
                "com.app5/.Main/0": "shortcut:malformed",
                "com.app6/.Main/0": "unknown:foo",
                "com.app7/.Main/0": "",
                "com.app8/.Main/0": "shortcut:   |   |-1",
                "com.app9/.Main/0": "shortcut:com.app|id|-1"
              }
            }
        """.trimIndent()

        assertTrue(prefs.importBackupJson(backupJson).isSuccess)

        val restored = prefs.settingsFlow.first()
        assertEquals(mapOf("com.app1/.Main/0" to "Trimmed Name"), restored.customLabels)
        assertEquals(
            mapOf(
                "com.app1/.Main/0" to "app:com.app2/.Main/0",
                "com.app2/.Main/0" to validShortcut
            ),
            restored.swipeRightTargets
        )
    }
}
