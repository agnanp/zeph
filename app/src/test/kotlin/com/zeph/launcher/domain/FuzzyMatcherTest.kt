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
    fun matchesSubstringsAndOrderedSubsequences() {
        val substringResults = FuzzyMatcher.filterAndRank(sampleApps, "tify")
        assertEquals(1, substringResults.size)
        assertEquals("Spotify", substringResults.first().displayName)

        val subseqMessages = FuzzyMatcher.filterAndRank(sampleApps, "msgs")
        assertEquals("Messages", subseqMessages.first().displayName)

        val subseqSpotify = FuzzyMatcher.filterAndRank(sampleApps, "spfy")
        assertEquals("Spotify", subseqSpotify.first().displayName)
    }

    @Test
    fun renamedLongLabelAppStillMatchesWideSubsequenceOnOriginalLabel() {
        val renamed = app(
            pkg = "com.google.android.apps.wellbeing",
            label = "Digital Wellbeing and parental controls",
            customLabel = "Focus"
        )
        val results = FuzzyMatcher.filterAndRank(sampleApps + renamed, "ds")
        assertTrue(
            "Expected renamed app 'Focus' to still match query 'ds' via original label",
            results.any { it.info.packageName == renamed.info.packageName }
        )
    }

    @Test
    fun searchLatencyStaysWellUnder16msFor250Apps() {
        val largeList = (1..250).map { idx ->
            app("com.example.app$idx", "Application Number $idx")
        } + app("com.whatsapp", "WhatsApp")

        repeat(5) {
            FuzzyMatcher.filterAndRank(largeList, "wa")
        }

        val startNs = System.nanoTime()
        val matches = FuzzyMatcher.filterAndRank(largeList, "wa")
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0

        assertEquals("WhatsApp", matches.first().displayName)
        assertTrue("Expected < 16ms search latency, got ${elapsedMs}ms", elapsedMs < 16.0)
    }
}
