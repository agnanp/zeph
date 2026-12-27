package com.zeph.launcher.conformance

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.zeph.launcher.data.AppInfo
import com.zeph.launcher.data.DrawerBackgroundMode
import com.zeph.launcher.data.LauncherConstants
import com.zeph.launcher.data.LauncherPreferences
import com.zeph.launcher.data.NotificationPreview
import com.zeph.launcher.data.VisualMode
import com.zeph.launcher.ui.gestures.OneUiSafeGestures
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Contract & specification conformance tests for:
 * 1. Zeph Backup JSON Schema v1 (forward compatibility, defaults, enum fallbacks, alpha forcing)
 * 2. Samsung One UI 9 24dp edge-safe gesture specification across real device geometries
 * 3. Core data model contracts (work profile key isolation, notification preview summary, color presets)
 */
class SpecConformanceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun backupSchemaV1ForwardCompatibilityIgnoresUnknownFieldsAndFallsBackUnknownEnums() = runTest {
        val store = PreferenceDataStoreFactory.create(
            produceFile = { tempFolder.newFile("conformance_v1.preferences_pb") }
        )
        val prefs = LauncherPreferences(store)

        val futureV1Payload = """
            {
              "schema": "zeph-launcher-backup",
              "version": 1,
              "visualMode": "FUTURE_HOLOGRAM_MODE",
              "drawerBackgroundMode": "FUTURE_BLUR_MODE",
              "drawerCustomColorArgb": 1122867,
              "unknownFutureFeatureFlag": true,
              "unknownFutureNestedObject": { "a": [1, 2, 3] },
              "pinnedKeys": ["com.a/.Main/0", "com.b/.Main/10"]
            }
        """.trimIndent()

        assertTrue(prefs.importBackupJson(futureV1Payload).isSuccess)

        val restored = prefs.settingsFlow.first()
        // Unknown enums fall back safely to documented defaults
        assertEquals(VisualMode.TYPOGRAPHIC, restored.visualMode)
        assertEquals(DrawerBackgroundMode.WALLPAPER_GRADIENT, restored.drawerBackgroundMode)
        // Missing alpha bits (0x00112233 = 1122867) must be forced opaque (0xFF112233)
        assertEquals(0xFF112233L, restored.drawerCustomColorArgb)
        assertEquals(listOf("com.a/.Main/0", "com.b/.Main/10"), restored.pinnedKeys)
        // Omitted optional fields use documented defaults
        assertTrue(restored.trueBlackAmoled)
        assertFalse(restored.showWallpaper)
        assertTrue(restored.autoLaunchSingleMatch)
    }

    @Test
    fun backupSchemaV1MinimalPayloadRestoresCleanDefaults() = runTest {
        val store = PreferenceDataStoreFactory.create(
            produceFile = { tempFolder.newFile("conformance_min.preferences_pb") }
        )
        val prefs = LauncherPreferences(store)
        prefs.setVisualMode(VisualMode.ORIGINAL_ICON)
        prefs.togglePin("com.old/.Main/0")

        val minimalV1 = """{"schema":"zeph-launcher-backup","version":1}"""
        assertTrue(prefs.importBackupJson(minimalV1).isSuccess)

        val restored = prefs.settingsFlow.first()
        assertEquals(VisualMode.TYPOGRAPHIC, restored.visualMode)
        assertTrue(restored.pinnedKeys.isEmpty())
        assertTrue(restored.hiddenKeys.isEmpty())
        assertTrue(restored.customLabels.isEmpty())
        assertTrue(restored.pauseGatePackages.isEmpty())
        assertTrue(restored.swipeRightTargets.isEmpty())
    }

    @Test
    fun oneUi9EdgeSafeZoneConformsAcrossSamsungDeviceMatrix() {
        data class DeviceProfile(val name: String, val widthPx: Float, val density: Float)

        val devices = listOf(
            DeviceProfile("Galaxy A36 5G", 1080f, 2.625f),
            DeviceProfile("Galaxy S25 Ultra", 1440f, 3.5f),
            DeviceProfile("Galaxy Z Fold Cover", 904f, 2.625f),
            DeviceProfile("Galaxy Z Fold Inner", 1812f, 2.625f),
            DeviceProfile("Split-Screen Narrow", 360f, 2.625f),
            DeviceProfile("Compact 1x", 320f, 1.0f)
        )

        for (device in devices) {
            val deadZonePx = LauncherConstants.EDGE_DEAD_ZONE_DP * device.density
            val thresholdPx = 56f * device.density
            val center = device.widthPx / 2f

            // Just inside left/right 24dp dead zones must be blocked
            assertFalse("${device.name}: left dead zone leaked", OneUiSafeGestures.isWithinEdgeSafeZone(deadZonePx - 0.5f, device.widthPx, device.density))
            assertFalse("${device.name}: right dead zone leaked", OneUiSafeGestures.isWithinEdgeSafeZone(device.widthPx - deadZonePx + 0.5f, device.widthPx, device.density))

            // Exact boundary and center must be allowed
            assertTrue("${device.name}: left boundary rejected", OneUiSafeGestures.isWithinEdgeSafeZone(deadZonePx, device.widthPx, device.density))
            assertTrue("${device.name}: right boundary rejected", OneUiSafeGestures.isWithinEdgeSafeZone(device.widthPx - deadZonePx, device.widthPx, device.density))
            assertTrue("${device.name}: center rejected", OneUiSafeGestures.isWithinEdgeSafeZone(center, device.widthPx, device.density))

            // Vertical swipe exactly meeting 56dp threshold must trigger; below must be NONE
            assertEquals(
                "${device.name}: swipe up at threshold failed",
                OneUiSafeGestures.HomeSwipeDirection.UP,
                OneUiSafeGestures.classifyHomeSwipe(center, device.widthPx, device.density, 0f, -thresholdPx, 1)
            )
            assertEquals(
                "${device.name}: swipe up below threshold triggered",
                OneUiSafeGestures.HomeSwipeDirection.NONE,
                OneUiSafeGestures.classifyHomeSwipe(center, device.widthPx, device.density, 0f, -(thresholdPx - 0.5f), 1)
            )
            assertEquals(
                "${device.name}: two-finger swipe down failed",
                OneUiSafeGestures.HomeSwipeDirection.DOWN_TWO_FINGER,
                OneUiSafeGestures.classifyHomeSwipe(center, device.widthPx, device.density, 0f, thresholdPx, 2)
            )
        }
    }

    @Test
    fun appInfoKeyIsolatesPersonalAndWorkProfiles() {
        val personal = AppInfo("com.slack", "com.slack.Main", userSerial = 0L, label = "Slack", isWorkProfile = false)
        val work = AppInfo("com.slack", "com.slack.Main", userSerial = 10L, label = "Slack", isWorkProfile = true)

        assertEquals("com.slack/com.slack.Main/0", personal.key)
        assertEquals("com.slack/com.slack.Main/10", work.key)
        assertNotEquals(personal.key, work.key)
    }

    @Test
    fun notificationPreviewSummaryLineConformsToAllTitleTextCombinations() {
        val both = NotificationPreview("com.chat", "Alice", "Hey there", 100L)
        assertEquals("Alice: Hey there", both.summaryLine)

        val textOnly = NotificationPreview("com.chat", "   ", "Only body", 100L)
        assertEquals("Only body", textOnly.summaryLine)

        val titleOnly = NotificationPreview("com.chat", "Only title", "   ", 100L)
        assertEquals("Only title", titleOnly.summaryLine)

        val neither = NotificationPreview("com.chat", "", "", 100L)
        assertEquals("", neither.summaryLine)
    }

    @Test
    fun drawerColorPresetsAreOpaqueAndUniquelyNamed() {
        val presets = LauncherConstants.DRAWER_COLOR_PRESETS
        assertTrue("Expected at least 1 drawer color preset", presets.isNotEmpty())
        assertEquals(
            "Preset names must be unique",
            presets.size,
            presets.map { it.name }.toSet().size
        )
        for (preset in presets) {
            assertTrue("Preset name must be non-blank", preset.name.isNotBlank())
            assertEquals(
                "Preset ${preset.name} must have opaque 0xFF alpha",
                0xFFL,
                (preset.argb ushr 24) and 0xFFL
            )
        }
    }
}
