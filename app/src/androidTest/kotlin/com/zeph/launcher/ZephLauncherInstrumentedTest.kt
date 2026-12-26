package com.zeph.launcher

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.zeph.launcher.data.DrawerBackgroundMode
import com.zeph.launcher.data.LauncherPreferences
import com.zeph.launcher.data.VisualMode
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ZephLauncherInstrumentedTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Before
    fun setUp() {
        resetPreferencesToDefaults()
        composeRule.waitForIdle()
    }

    @After
    fun tearDown() {
        resetPreferencesToDefaults()
    }

    private fun resetPreferencesToDefaults() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = LauncherPreferences(context)
        runBlocking {
            prefs.setVisualMode(VisualMode.TYPOGRAPHIC)
            prefs.setTrueBlackAmoled(true)
            prefs.setShowWallpaper(false)
            prefs.setDrawerBackgroundMode(DrawerBackgroundMode.WALLPAPER_GRADIENT)
            prefs.setDrawerCustomColor(0xFF0B1324L)
            prefs.setAutoLaunchSingleMatch(true)
        }
    }

    @Test
    fun homeScreenDisplaysClockAndFullWidthSearchWithoutSettingsButton() {
        composeRule.onNodeWithTag("home_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("home_clock_header").assertIsDisplayed()
        composeRule.onNodeWithTag("home_search_trigger").assertIsDisplayed()
        composeRule.onNodeWithTag("home_settings_trigger").assertDoesNotExist()
    }

    @Test
    fun emptySpaceLongPressOpensSettingsAndReturnsHome() {
        composeRule.onNodeWithTag("home_empty_space").performTouchInput { longClick() }
        composeRule.onNodeWithTag("settings_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("settings_done_button").performClick()
        composeRule.onNodeWithTag("home_screen").assertIsDisplayed()
    }

    @Test
    fun searchTriggerOpensAppDrawerAndAcceptsFuzzyInput() {
        composeRule.onNodeWithTag("home_search_trigger").performClick()
        composeRule.onNodeWithTag("app_drawer_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer_settings_trigger").assertIsDisplayed()

        composeRule.onNodeWithTag("drawer_search_input").performTextInput("zzz_no_match")
        composeRule.onNodeWithTag("drawer_empty_state").assertIsDisplayed()

        // Clicking Clear resets query and restores the Settings gear button
        composeRule.onNodeWithTag("drawer_close_or_clear").performClick()
        composeRule.onNodeWithTag("drawer_settings_trigger").assertIsDisplayed()
    }

    @Test
    fun settingsScreenTogglesVisualModeAndReturnsHome() {
        composeRule.onNodeWithTag("home_search_trigger").performClick()
        composeRule.onNodeWithTag("drawer_settings_trigger").performClick()
        composeRule.onNodeWithTag("settings_screen").assertIsDisplayed()
        composeRule.onNodeWithText("Pure Typographic (text-only, fastest)").assertIsDisplayed()

        composeRule.onNodeWithTag("setting_visual_mode").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                composeRule.onNodeWithText("Minimal Glyph (text + monochrome icon)").assertIsDisplayed()
                true
            }.getOrDefault(false)
        }

        composeRule.onNodeWithTag("setting_visual_mode").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                composeRule.onNodeWithText("Original Icons (text + full-color app icon)").assertIsDisplayed()
                true
            }.getOrDefault(false)
        }

        // Toggle back to default Pure Typographic
        composeRule.onNodeWithTag("setting_visual_mode").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                composeRule.onNodeWithText("Pure Typographic (text-only, fastest)").assertIsDisplayed()
                true
            }.getOrDefault(false)
        }

        composeRule.onNodeWithTag("setting_show_wallpaper").assertIsDisplayed()
        composeRule.onNodeWithTag("setting_change_wallpaper").assertIsDisplayed()

        // Toggle Show System Wallpaper ON -> verify subtitle updates and Home renders cleanly
        composeRule.onNodeWithTag("setting_show_wallpaper").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                composeRule.onNodeWithText("Applies to Drawer and Settings while wallpaper is shown")
                    .assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        composeRule.onNodeWithTag("settings_done_button").performClick()
        composeRule.onNodeWithTag("home_screen").assertIsDisplayed()

        // Toggle back OFF so default state is restored
        composeRule.onNodeWithTag("home_search_trigger").performClick()
        composeRule.onNodeWithTag("drawer_settings_trigger").performClick()
        composeRule.onNodeWithTag("setting_show_wallpaper").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                composeRule.onNodeWithText("Pure black pixels with One UI Material You accent")
                    .assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        // Verify Drawer Background cycles through Wallpaper, Custom Color (with swatches), Solid Black, and back
        composeRule.onNodeWithTag("setting_drawer_background").assertIsDisplayed()
        composeRule.onNodeWithTag("setting_drawer_background").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                composeRule.onNodeWithText("System Wallpaper (live wallpaper + dark scrim)").assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        composeRule.onNodeWithTag("setting_drawer_background").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                composeRule.onNodeWithTag("drawer_color_Deep Forest").assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        composeRule.onNodeWithTag("drawer_color_Deep Forest").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                composeRule.onNodeWithText("Custom Color (Deep Forest)").assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        // Cycle back to default Wallpaper Gradient
        composeRule.onNodeWithTag("setting_drawer_background").performClick()
        composeRule.onNodeWithTag("setting_drawer_background").performClick()

        composeRule.onNodeWithTag("settings_done_button").performClick()
        composeRule.onNodeWithTag("home_screen").assertIsDisplayed()
    }
}
