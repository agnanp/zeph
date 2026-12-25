package com.zeph.launcher.domain

import com.zeph.launcher.data.AppInfo
import com.zeph.launcher.data.DisplayApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FuzzyMatcherTest {

    private fun app(pkg: String, label: String, customLabel: String = label): DisplayApp =
        DisplayApp(
            info = AppInfo(pkg, "$pkg.Main", 0L, label),
            displayName = customLabel,
            isPinned = false,
            isHidden = false,
            isPauseGated = false
        )

    private val sampleApps = listOf(
        app("com.whatsapp", "WhatsApp"),
        app("com.google.android.calendar", "Google Calendar"),
        app("com.spotify.music", "Spotify"),
        app("com.sec.android.app.camera", "Camera"),
        app("com.google.android.gm", "Gmail", customLabel = "Mail"),
        app("com.samsung.android.messaging", "Messages")
    )

    @Test
    fun exactAndPrefixMatchesRankFirst() {
        val results = FuzzyMatcher.filterAndRank(sampleApps, "spot")
        assertEquals(1, results.size)
        assertEquals("Spotify", results.first().displayName)
    }

    @Test
    fun initialsMatchCamelCaseAndMultiWordNames() {
        val wa = FuzzyMatcher.filterAndRank(sampleApps, "wa")
        assertEquals("WhatsApp", wa.first().displayName)

        val gc = FuzzyMatcher.filterAndRank(sampleApps, "gc")
        assertEquals("Google Calendar", gc.first().displayName)
    }

    @Test
    fun matchesBothCustomAliasAndOriginalLabel() {
        val byAlias = FuzzyMatcher.filterAndRank(sampleApps, "mail")
        assertEquals("Mail", byAlias.first().displayName)

        val byOriginal = FuzzyMatcher.filterAndRank(sampleApps, "gmail")
        assertEquals("Mail", byOriginal.first().displayName)
    }

    @Test
    fun wordBoundaryPrefixMatchesSecondWord() {
        val results = FuzzyMatcher.filterAndRank(sampleApps, "cal")
        assertEquals(1, results.size)
        assertEquals("Google Calendar", results.first().displayName)
    }

    @Test
    fun searchLatencyStaysWellUnder16msFor250Apps() {
        val largeList = (1..250).map { idx ->
            app("com.example.app$idx", "Application Number $idx")
        } + app("com.whatsapp", "WhatsApp")

        val startNs = System.nanoTime()
        val matches = FuzzyMatcher.filterAndRank(largeList, "wa")
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0

        assertEquals("WhatsApp", matches.first().displayName)
        assertTrue("Expected < 16ms search latency, got ${elapsedMs}ms", elapsedMs < 16.0)
    }
}
