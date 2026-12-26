package com.zeph.launcher.domain

import com.zeph.launcher.data.DisplayApp

/**
 * Ultra-fast fuzzy matcher for app search.
 * Designed to execute well under the 8.33ms 120Hz frame budget (< 1ms for 200+ apps).
 * Matches against custom display name, original label, initials/acronyms,
 * word-boundary prefixes, substrings, and ordered subsequences.
 */
object FuzzyMatcher {

    fun filterAndRank(apps: List<DisplayApp>, rawQuery: String): List<DisplayApp> {
        val query = rawQuery.trim().lowercase()
        if (query.isEmpty()) return apps

        val scored = ArrayList<Pair<Int, DisplayApp>>(apps.size)
        for (app in apps) {
            val origScore = if (app.displayName != app.info.label) scoreText(app.info.label, query) else 0
            val score = maxOf(
                scoreText(app.displayName, query),
                if (origScore > 0) (origScore - 10).coerceAtLeast(1) else 0
            )
            if (score > 0) {
                scored.add(score to app)
            }
        }

        scored.sortWith(
            compareByDescending<Pair<Int, DisplayApp>> { it.first }
                .thenBy { it.second.displayName.lowercase() }
        )
        return scored.map { it.second }
    }

    internal fun scoreText(candidate: String, queryLower: String): Int {
        if (candidate.isEmpty() || queryLower.isEmpty()) return 0
        val target = candidate.lowercase()

        // 1. Exact match
        if (target == queryLower) return 1000

        // 2. Direct prefix match
        if (target.startsWith(queryLower)) {
            return 850 - (target.length - queryLower.length).coerceAtMost(50)
        }

        // 3. Initials / acronym match (e.g., "wa" -> "WhatsApp", "gc" -> "Google Calendar")
        val initials = extractInitials(candidate)
        if (initials.isNotEmpty()) {
            if (initials == queryLower) return 780
            if (initials.startsWith(queryLower)) return 720
        }

        // 4. Word-boundary prefix match (e.g., "cal" -> "Google Calendar")
        val wordBoundaryIndex = findWordBoundaryPrefix(target, queryLower)
        if (wordBoundaryIndex >= 0) {
            return 650 - wordBoundaryIndex.coerceAtMost(40)
        }

        // 5. Contiguous substring match
        val subIndex = target.indexOf(queryLower)
        if (subIndex >= 0) {
            return 450 - subIndex.coerceAtMost(50)
        }

        // 6. Ordered subsequence match with gap penalty
        var qIdx = 0
        var firstMatch = -1
        var lastMatch = -1
        var consecutiveBonus = 0
        var prevMatch = -2

        for (i in target.indices) {
            if (target[i] == queryLower[qIdx]) {
                if (firstMatch == -1) firstMatch = i
                if (i == prevMatch + 1) consecutiveBonus += 15
                prevMatch = i
                lastMatch = i
                qIdx++
                if (qIdx == queryLower.length) break
            }
        }

        if (qIdx == queryLower.length) {
            val span = (lastMatch - firstMatch + 1) - queryLower.length
            return (250 + consecutiveBonus - span * 8 - firstMatch * 2).coerceAtLeast(10)
        }

        return 0
    }

    internal fun extractInitials(text: String): String {
        val sb = StringBuilder(6)
        var prevWasSpaceOrPunct = true
        for (i in text.indices) {
            val c = text[i]
            val isWordChar = c.isLetterOrDigit()
            if (!isWordChar) {
                prevWasSpaceOrPunct = true
            } else {
                val isCamelUpper = i > 0 && c.isUpperCase() && text[i - 1].isLowerCase()
                if (prevWasSpaceOrPunct || isCamelUpper) {
                    sb.append(c.lowercaseChar())
                }
                prevWasSpaceOrPunct = false
            }
        }
        return sb.toString()
    }

    private fun findWordBoundaryPrefix(targetLower: String, queryLower: String): Int {
        var idx = 0
        while (idx < targetLower.length) {
            val pos = targetLower.indexOf(queryLower, idx)
            if (pos < 0) return -1
            if (pos == 0 || !targetLower[pos - 1].isLetterOrDigit()) {
                return pos
            }
            idx = pos + 1
        }
        return -1
    }
}
