package com.zeph.launcher.fitness

import com.zeph.launcher.data.AppInfo
import com.zeph.launcher.data.DisplayApp
import com.zeph.launcher.data.IconCache
import com.zeph.launcher.data.LauncherConstants
import com.zeph.launcher.domain.FuzzyMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Architectural, security, privacy, and performance fitness functions.
 * Prevents architectural drift, accidental permissions, ANR-prone coroutine patterns,
 * and budget regressions from human or AI edits.
 */
class ArchitectureFitnessTest {

    private fun locateAppDir(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return when {
            File(cwd, "src/main/AndroidManifest.xml").exists() -> cwd
            File(cwd, "app/src/main/AndroidManifest.xml").exists() -> File(cwd, "app")
            else -> error("Unable to locate app/ module directory from user.dir=${cwd.absolutePath}")
        }
    }

    @Test
    fun offlineFirstPrivacyFitnessManifestHasZeroNetworkOrSensitivePermissions() {
        val manifest = File(locateAppDir(), "src/main/AndroidManifest.xml").readText()

        val forbiddenPermissions = listOf(
            "android.permission.INTERNET",
            "android.permission.ACCESS_NETWORK_STATE",
            "android.permission.ACCESS_WIFI_STATE",
            "android.permission.READ_CONTACTS",
            "android.permission.READ_SMS",
            "android.permission.ACCESS_FINE_LOCATION",
            "android.permission.ACCESS_COARSE_LOCATION",
            "android.permission.CAMERA",
            "android.permission.RECORD_AUDIO"
        )
        for (perm in forbiddenPermissions) {
            assertFalse(
                "Offline-first privacy violation: forbidden permission '$perm' found in AndroidManifest.xml",
                manifest.contains(perm)
            )
        }
        assertTrue(
            "AndroidManifest.xml must explicitly disable cloud auto-backup (android:allowBackup=\"false\")",
            manifest.contains("android:allowBackup=\"false\"")
        )
    }

    @Test
    fun accessibilityServiceNeverRetrievesWindowContent() {
        val config = File(locateAppDir(), "src/main/res/xml/accessibility_service_config.xml").readText()
        assertTrue(
            "Accessibility config must explicitly set android:canRetrieveWindowContent=\"false\"",
            config.contains("android:canRetrieveWindowContent=\"false\"")
        )
        assertFalse(
            "Accessibility config must never request flagRetrieveInteractiveWindows",
            config.contains("flagRetrieveInteractiveWindows")
        )
    }

    @Test
    fun pureDomainAndGesturePackagesHaveZeroAndroidFrameworkImports() {
        val mainKotlin = File(locateAppDir(), "src/main/kotlin/com/zeph/launcher")
        val pureDirs = listOf(
            File(mainKotlin, "domain"),
            File(mainKotlin, "ui/gestures")
        )

        for (dir in pureDirs) {
            assertTrue("Expected directory to exist: ${dir.absolutePath}", dir.isDirectory)
            val ktFiles = dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
            assertTrue("Expected at least one Kotlin file in ${dir.name}", ktFiles.isNotEmpty())

            for (file in ktFiles) {
                val lines = file.readLines()
                val forbidden = lines.filter { line ->
                    val trimmed = line.trim()
                    trimmed.startsWith("import android.") || trimmed.startsWith("import androidx.")
                }
                assertTrue(
                    "Layer isolation violation in ${file.name}: pure package must not import Android/AndroidX: $forbidden",
                    forbidden.isEmpty()
                )
            }
        }
    }

    @Test
    fun productionCodeForbidsGlobalScopeAndBlockingRunBlocking() {
        val mainKotlin = File(locateAppDir(), "src/main/kotlin")
        val ktFiles = mainKotlin.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue(ktFiles.isNotEmpty())

        val violations = mutableListOf<String>()
        val globalScopeRegex = Regex("""\bGlobalScope\b""")
        val runBlockingRegex = Regex("""\brunBlocking\s*[({]""")

        for (file in ktFiles) {
            file.readLines().forEachIndexed { idx, line ->
                val trimmed = line.trim()
                if (trimmed.startsWith("//") || trimmed.startsWith("*")) return@forEachIndexed
                if (globalScopeRegex.containsMatchIn(trimmed)) {
                    violations.add("${file.name}:${idx + 1} uses GlobalScope")
                }
                if (runBlockingRegex.containsMatchIn(trimmed)) {
                    violations.add("${file.name}:${idx + 1} uses runBlocking")
                }
            }
        }

        assertTrue(
            "Concurrency/ANR fitness violation(s) found:\n${violations.joinToString("\n")}",
            violations.isEmpty()
        )
    }

    @Test
    fun memoryGestureAndSearchLatencyBudgetsRemainWithinSpec() {
        assertTrue(
            "IconCache budget must stay <= 4 MB (got ${IconCache.DEFAULT_MAX_BYTES})",
            IconCache.DEFAULT_MAX_BYTES <= 4 * 1024 * 1024
        )
        assertEquals("Max pinned apps budget must remain 7", 7, LauncherConstants.MAX_PINNED_APPS)
        assertEquals("One UI 9 edge dead zone must remain 24dp", 24f, LauncherConstants.EDGE_DEAD_ZONE_DP, 0.001f)

        val apps = (1..300).map { idx ->
            DisplayApp(
                info = AppInfo("com.bench.app$idx", "com.bench.app$idx.Main", 0L, "Benchmark App $idx"),
                displayName = "Benchmark App $idx",
                isPinned = false,
                isHidden = false,
                isPauseGated = false
            )
        } + DisplayApp(
            info = AppInfo("com.whatsapp", "com.whatsapp.Main", 0L, "WhatsApp"),
            displayName = "WhatsApp",
            isPinned = true,
            isHidden = false,
            isPauseGated = false
        )

        // Warm up JIT
        repeat(10) { FuzzyMatcher.filterAndRank(apps, "wa") }

        val startNs = System.nanoTime()
        val matches = FuzzyMatcher.filterAndRank(apps, "wa")
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0

        assertEquals("WhatsApp", matches.first().displayName)
        assertTrue("Search latency fitness budget (< 16ms for 301 apps) exceeded: ${elapsedMs}ms", elapsedMs < 16.0)
    }
}
