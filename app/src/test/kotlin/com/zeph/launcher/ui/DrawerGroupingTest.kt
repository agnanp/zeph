package com.zeph.launcher.ui

import com.zeph.launcher.data.AppInfo
import com.zeph.launcher.data.DisplayApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawerGroupingTest {

    private fun app(pkg: String, label: String): DisplayApp =
        DisplayApp(
            info = AppInfo(pkg, "$pkg.Main", 0L, label),
            displayName = label,
            isPinned = false,
            isHidden = false,
            isPauseGated = false
        )

    @Test
    fun sectionLetterForClassifiesAsciiAndNonAsciiBuckets() {
        assertEquals('A', sectionLetterFor("Alpha"))
        assertEquals('C', sectionLetterFor("  camera"))
        assertEquals('#', sectionLetterFor("1Password"))
        assertEquals('#', sectionLetterFor("Über"))
        assertEquals('#', sectionLetterFor("카카오톡"))
        assertEquals('#', sectionLetterFor("🔥 Flame"))
        assertEquals('#', sectionLetterFor("   "))
    }

    @Test
    fun buildDrawerRowsEmitsUniqueKeysAndSingleHashHeaderForMixedApps() {
        // Deliberately unsorted mix of digits, Latin, accented, non-ASCII, and emoji names
        val mixedApps = listOf(
            app("com.agilebits.onepassword", "1Password"),
            app("com.sec.android.app.camera", "Camera"),
            app("com.example.uber", "Über"),
            app("com.kakao.talk", "카카오톡"),
            app("com.example.alpha", "Alpha"),
            app("com.example.emoji", "🔥 Flame")
        )

        val rows = buildDrawerRows(mixedApps, showSections = true)

        val keys = rows.map { it.stableKey }
        assertEquals(
            "Every DrawerRow must have a strictly unique stableKey, got: $keys",
            keys.size,
            keys.toSet().size
        )

        val headers = rows.filterIsInstance<DrawerRow.SectionHeader>()
        assertEquals(listOf('A', 'C', '#'), headers.map { it.letter })
        assertEquals(1, headers.count { it.letter == '#' })
        assertTrue(headers.first().isFirst)
        assertTrue(headers.drop(1).none { it.isFirst })

        val hashHeaderIndex = rows.indexOfFirst { it is DrawerRow.SectionHeader && it.letter == '#' }
        val hashApps = rows.drop(hashHeaderIndex + 1)
            .filterIsInstance<DrawerRow.AppRow>()
            .map { it.app.displayName }
        assertEquals(4, hashApps.size)
        assertTrue(hashApps.containsAll(listOf("1Password", "Über", "카카오톡", "🔥 Flame")))
    }

    @Test
    fun buildDrawerRowsPreservesOrderWithoutHeadersWhenSectionsDisabled() {
        val ranked = listOf(
            app("com.kakao.talk", "카카오톡"),
            app("com.sec.android.app.camera", "Camera"),
            app("com.agilebits.onepassword", "1Password")
        )

        val rows = buildDrawerRows(ranked, showSections = false)

        assertFalse(rows.any { it is DrawerRow.SectionHeader })
        assertEquals(
            listOf("카카오톡", "Camera", "1Password"),
            rows.filterIsInstance<DrawerRow.AppRow>().map { it.app.displayName }
        )
    }
}
