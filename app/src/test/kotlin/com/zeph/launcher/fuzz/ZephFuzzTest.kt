package com.zeph.launcher.fuzz

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.zeph.launcher.data.AppInfo
import com.zeph.launcher.data.DisplayApp
import com.zeph.launcher.data.LauncherConstants
import com.zeph.launcher.data.LauncherPreferences
import com.zeph.launcher.data.ParsedShortcutTarget
import com.zeph.launcher.data.VisualMode
import com.zeph.launcher.domain.FuzzyMatcher
import com.zeph.launcher.ui.DrawerRow
import com.zeph.launcher.ui.buildDrawerRows
import com.zeph.launcher.ui.gestures.OneUiSafeGestures
import com.zeph.launcher.ui.sectionLetterFor
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.random.Random

/**
 * Deterministic property-based fuzz tests covering Zeph's pure domain logic,
 * parsers, gesture geometry, drawer row builder, and backup importer.
 * Every property runs with fixed seeds and reports the exact seed + iteration on failure.
 */
class ZephFuzzTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val unicodeAlphabet = listOf(
        "a", "z", "A", "Z", "0", "9", " ", "\t", "\n", "|", "/", ":", ".", "-", "_",
        "é", "Ü", "ß", "ñ", "Ж", "한", "글", "あ", "中", "العربية",
        "🔥", "🚀", "👨‍👩‍👧‍👦", "\u200B", "\u0000"
    )

    private fun randomUnicodeString(rng: Random, maxLen: Int = 32): String {
        val len = rng.nextInt(0, maxLen + 1)
        val sb = StringBuilder(len)
        repeat(len) {
            sb.append(unicodeAlphabet[rng.nextInt(unicodeAlphabet.size)])
        }
        return sb.toString()
    }

    private fun randomDisplayApps(rng: Random, count: Int): List<DisplayApp> =
        (0 until count).map { idx ->
            val label = randomUnicodeString(rng, maxLen = 28)
            val custom = if (rng.nextBoolean()) label else randomUnicodeString(rng, maxLen = 28)
            DisplayApp(
                info = AppInfo(
                    packageName = "com.fuzz.pkg$idx",
                    activityName = "com.fuzz.pkg$idx.Main$idx",
                    userSerial = if (rng.nextBoolean()) 0L else 10L,
                    label = label,
                    isWorkProfile = rng.nextBoolean()
                ),
                displayName = custom,
                isPinned = rng.nextBoolean(),
                isHidden = false,
                isPauseGated = rng.nextBoolean()
            )
        }

    @Test
    fun fuzzFuzzyMatcherNeverCrashesAndPreservesRankingInvariants() {
        val seed = 0x5EED_F022L
        val rng = Random(seed)

        repeat(400) { iter ->
            val apps = randomDisplayApps(rng, rng.nextInt(0, 40))
            val query = randomUnicodeString(rng, maxLen = 16)

            val result1 = FuzzyMatcher.filterAndRank(apps, query)
            val result2 = FuzzyMatcher.filterAndRank(apps, query)

            // Determinism
            assertEquals("seed=$seed iter=$iter non-deterministic output", result1, result2)

            // Blank query returns exact input list
            if (query.trim().isEmpty()) {
                assertEquals("seed=$seed iter=$iter blank query must return input unchanged", apps, result1)
            } else {
                // Output is strictly a subset of input without duplicates
                val inputKeys = apps.map { it.key }.toSet()
                val outputKeys = result1.map { it.key }
                assertEquals("seed=$seed iter=$iter duplicate keys in output", outputKeys.size, outputKeys.toSet().size)
                assertTrue("seed=$seed iter=$iter output contains unknown app", inputKeys.containsAll(outputKeys))
                assertTrue("seed=$seed iter=$iter output larger than input", result1.size <= apps.size)
            }
        }
    }

    @Test
    fun fuzzFuzzyMatcherExactMatchAlwaysScoresMaximum() {
        val seed = 0x5EED_E4AC1L
        val rng = Random(seed)

        repeat(1_000) { iter ->
            val candidate = randomUnicodeString(rng, maxLen = 24)
            val trimmedLower = candidate.trim().lowercase()
            if (candidate.isNotEmpty()) {
                val exactScore = FuzzyMatcher.scoreText(candidate, candidate.lowercase())
                assertEquals("seed=$seed iter=$iter exact match must score 1000", 1000, exactScore)
            }
            if (trimmedLower.isEmpty()) {
                assertEquals("seed=$seed iter=$iter empty query must score 0", 0, FuzzyMatcher.scoreText(candidate, ""))
            }
            val otherQuery = randomUnicodeString(rng, maxLen = 12).lowercase()
            val score = FuzzyMatcher.scoreText(candidate, otherQuery)
            assertTrue("seed=$seed iter=$iter score out of bounds [0, 1000]: $score", score in 0..1000)
        }
    }

    @Test
    fun fuzzShortcutTargetParserNeverCrashesAndRoundTripsValidInputs() {
        val seed = 0x5EED_5C40L
        val rng = Random(seed)

        // Arbitrary malformed inputs never crash
        repeat(2_000) { iter ->
            val raw = when (rng.nextInt(3)) {
                0 -> randomUnicodeString(rng, maxLen = 48)
                1 -> "${LauncherConstants.SWIPE_TARGET_SHORTCUT_PREFIX}${randomUnicodeString(rng, maxLen = 40)}"
                else -> "${LauncherConstants.SWIPE_TARGET_APP_PREFIX}${randomUnicodeString(rng, maxLen = 40)}"
            }
            val parsed = LauncherConstants.parseShortcutTarget(raw)
            if (parsed != null) {
                assertTrue("seed=$seed iter=$iter blank package accepted", parsed.packageName.isNotBlank())
                assertTrue("seed=$seed iter=$iter blank shortcutId accepted", parsed.shortcutId.isNotBlank())
                assertTrue("seed=$seed iter=$iter negative serial accepted", parsed.userSerial >= 0L)
            }
        }

        // Valid inputs always round-trip cleanly (including shortcutIds containing pipes '|')
        repeat(1_000) { iter ->
            val pkg = "com.app${rng.nextInt(0, 999)}.pkg${rng.nextInt(0, 99)}"
            val shortcutId = buildString {
                append("id")
                append(randomUnicodeString(rng, maxLen = 20))
                if (rng.nextBoolean()) append("|nested|pipe")
            }.trim().ifEmpty { "id_fallback" }
            val serial = rng.nextLong(0L, Long.MAX_VALUE)

            val encoded = LauncherConstants.encodeShortcutTarget(pkg, shortcutId, serial)
            val parsed = LauncherConstants.parseShortcutTarget(encoded)
            assertEquals(
                "seed=$seed iter=$iter round-trip mismatch for encoded=$encoded",
                ParsedShortcutTarget(pkg, shortcutId, serial),
                parsed
            )
        }
    }

    @Test
    fun fuzzOneUiSafeGesturesHandlesExtremeFloatsAndObeysSymmetryAndDeadZones() {
        val seed = 0x5EED_6E57L
        val rng = Random(seed)
        val specialFloats = floatArrayOf(
            Float.NaN,
            Float.POSITIVE_INFINITY,
            Float.NEGATIVE_INFINITY,
            Float.MAX_VALUE,
            -Float.MAX_VALUE,
            0f,
            -0f,
            -1f,
            -100f
        )

        fun nextEdgeOrNormalFloat(): Float =
            if (rng.nextInt(5) == 0) specialFloats[rng.nextInt(specialFloats.size)]
            else (rng.nextFloat() * 4000f) - 500f

        repeat(2_000) { iter ->
            val x = nextEdgeOrNormalFloat()
            val width = nextEdgeOrNormalFloat()
            val density = nextEdgeOrNormalFloat()
            val dragX = nextEdgeOrNormalFloat()
            val dragY = nextEdgeOrNormalFloat()
            val pointers = rng.nextInt(-2, 6)

            val safe = OneUiSafeGestures.isWithinEdgeSafeZone(x, width, density)
            val dir = OneUiSafeGestures.classifyHomeSwipe(x, width, density, dragX, dragY, pointers)

            // Non-finite or non-positive screen/density must ALWAYS be rejected
            if (!x.isFinite() || !width.isFinite() || !density.isFinite() || width <= 0f || density <= 0f) {
                assertFalse("seed=$seed iter=$iter invalid float accepted as safe", safe)
                assertEquals("seed=$seed iter=$iter invalid float must yield NONE", OneUiSafeGestures.HomeSwipeDirection.NONE, dir)
            }

            // If touch is outside safe zone, gesture must ALWAYS be NONE
            if (!safe) {
                assertEquals("seed=$seed iter=$iter outside safe zone must yield NONE", OneUiSafeGestures.HomeSwipeDirection.NONE, dir)
            }
        }

        // Exact symmetry & 24dp dead-zone invariant across valid device geometries
        repeat(1_000) { iter ->
            val width = rng.nextFloat() * 2500f + 300f
            val density = rng.nextFloat() * 3.5f + 1.0f
            val deadZonePx = LauncherConstants.EDGE_DEAD_ZONE_DP * density
            val x = rng.nextFloat() * width

            val leftSafe = OneUiSafeGestures.isWithinEdgeSafeZone(x, width, density)
            val mirroredSafe = OneUiSafeGestures.isWithinEdgeSafeZone(width - x, width, density)
            assertEquals("seed=$seed iter=$iter symmetry violated at x=$x w=$width d=$density", leftSafe, mirroredSafe)

            if (x < deadZonePx - 0.01f || x > width - deadZonePx + 0.01f) {
                assertFalse("seed=$seed iter=$iter dead zone violated at x=$x w=$width d=$density", leftSafe)
            }
        }
    }

    @Test
    fun fuzzBuildDrawerRowsAlwaysProducesUniqueKeysAndValidSectionOrdering() {
        val seed = 0x5EED_D2A0L
        val rng = Random(seed)

        repeat(400) { iter ->
            val apps = randomDisplayApps(rng, rng.nextInt(0, 60))

            // Verify sectionLetterFor range
            for (app in apps) {
                val letter = sectionLetterFor(app.displayName)
                assertTrue(
                    "seed=$seed iter=$iter invalid section letter: $letter",
                    letter in 'A'..'Z' || letter == '#'
                )
            }

            for (showSections in listOf(false, true)) {
                val rows = buildDrawerRows(apps, showSections = showSections)

                // Strictly unique LazyColumn keys
                val keys = rows.map { it.stableKey }
                assertEquals(
                    "seed=$seed iter=$iter showSections=$showSections duplicate LazyColumn key detected",
                    keys.size,
                    keys.toSet().size
                )

                // Every input app appears exactly once
                val rowApps = rows.filterIsInstance<DrawerRow.AppRow>().map { it.app.key }
                assertEquals(
                    "seed=$seed iter=$iter app count mismatch",
                    apps.map { it.key }.toSet(),
                    rowApps.toSet()
                )
                assertEquals(apps.size, rowApps.size)

                val headers = rows.filterIsInstance<DrawerRow.SectionHeader>()
                if (!showSections) {
                    assertTrue("seed=$seed iter=$iter unexpected headers when disabled", headers.isEmpty())
                } else if (headers.isNotEmpty()) {
                    assertTrue("seed=$seed iter=$iter first header must have isFirst=true", headers.first().isFirst)
                    assertTrue("seed=$seed iter=$iter non-first header had isFirst=true", headers.drop(1).none { it.isFirst })
                    assertTrue("seed=$seed iter=$iter at most one '#' header allowed", headers.count { it.letter == '#' } <= 1)
                    if (headers.any { it.letter == '#' }) {
                        assertEquals("seed=$seed iter=$iter '#' header must be last", '#', headers.last().letter)
                    }
                    val alphaHeaders = headers.map { it.letter }.filter { it != '#' }
                    assertEquals("seed=$seed iter=$iter A-Z headers not sorted", alphaHeaders.sorted(), alphaHeaders)
                }
            }
        }
    }

    @Test
    fun fuzzImportBackupJsonRejectsMalformedPayloadsWithoutMutatingState() = runTest {
        val store = PreferenceDataStoreFactory.create(
            produceFile = { tempFolder.newFile("fuzz_backup.preferences_pb") }
        )
        val prefs = LauncherPreferences(store)
        prefs.setVisualMode(VisualMode.ORIGINAL_ICON)
        prefs.togglePin("com.keep/.Main/0")
        prefs.setCustomLabel("com.keep/.Main/0", "Keep")
        val baseline = prefs.settingsFlow.first()

        val seed = 0x5EED_BACEL
        val rng = Random(seed)
        val malformedPayloads = listOf(
            "",
            "   ",
            "null",
            "[]",
            "{}",
            """{"schema":null}""",
            """{"schema":"zeph-launcher-backup","version":0}""",
            """{"schema":"zeph-launcher-backup","version":-1}""",
            """{"schema":"zeph-launcher-backup","version":2}""",
            """{"schema":"zeph-launcher-backup","version":"one"}""",
            """{"schema":"zeph-launcher-backup","version":1,"pinnedKeys":"not-a-list"}""",
            """{"schema":"zeph-launcher-backup","version":1""",
            "{not valid json at all"
        )

        for (payload in malformedPayloads) {
            val result = prefs.importBackupJson(payload)
            assertTrue("Expected failure for malformed payload: $payload", result.isFailure)
        }

        repeat(200) { iter ->
            val junk = randomUnicodeString(rng, maxLen = 120)
            val result = prefs.importBackupJson(junk)
            assertTrue("seed=$seed iter=$iter random junk unexpectedly succeeded: $junk", result.isFailure)
        }

        // State must remain 100% untouched after all failed imports
        val after = prefs.settingsFlow.first()
        assertEquals(baseline.visualMode, after.visualMode)
        assertEquals(baseline.pinnedKeys, after.pinnedKeys)
        assertEquals(baseline.customLabels, after.customLabels)
        assertNull(LauncherConstants.parseShortcutTarget("shortcut:missing_serial|only_one_pipe"))
    }
}
