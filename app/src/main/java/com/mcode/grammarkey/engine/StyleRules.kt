package com.mcode.grammarkey.engine

/** Readability metrics and style-level checks (passive voice, hedging). */
object StyleRules {

    data class Readability(
        val sentences: Int,
        val words: Int,
        val syllables: Int,
        val ease: Double,
        val grade: Double
    )

    private val irregularParticiples = setOf(
        "written", "spoken", "taken", "given", "seen", "done", "made", "found",
        "thought", "brought", "built", "held", "kept", "left", "lost", "paid",
        "sent", "sold", "told", "shown", "known", "chosen", "driven", "fallen",
        "forgotten", "hidden", "risen", "shaken", "stolen", "worn", "broken",
        "grown", "thrown", "beaten", "born", "bought", "caught", "dealt", "drawn",
        "drunk", "eaten", "felt", "fought", "gone", "heard", "lent", "meant",
        "met", "put", "read", "ridden", "rung", "said", "set", "sewn", "shot",
        "shut", "sung", "sunk", "sat", "slept", "spent", "spread", "stood",
        "struck", "taught", "torn", "won", "wound", "built", "ground", "bound"
    )

    private val passiveRegex = Regex(
        """\b(am|is|are|was|were|be|been|being|get|got|gets|getting)\s+(\w+ed)\b""",
        RegexOption.IGNORE_CASE
    )

    fun passiveIssues(text: String): List<Issue> {
        val out = ArrayList<Issue>()
        for (m in passiveRegex.findAll(text)) {
            val participle = m.groupValues[2].lowercase()
            if (participle.endsWith("ed") && participle.length > 5) {
                // avoid false positives on adverbs like "supposed", "red"
                if (participle.endsWith("tted") || participle.endsWith("nned") ||
                    participle.endsWith("rred") || participle.endsWith("ssed")) continue
            }
            out.add(Issue("passive", Category.STYLE, m.range.first, m.range.last + 1,
                "Passive voice — consider the active voice", emptyList(), 1))
        }
        val alt = irregularParticiples.joinToString("|") { Regex.escape(it) }
        val irregularRegex = Regex(
            "(?<![A-Za-z])(am|is|are|was|were|be|been|being) +(" + alt + ")(?![A-Za-z])",
            RegexOption.IGNORE_CASE
        )
        for (m in irregularRegex.findAll(text)) {
            out.add(Issue("passive", Category.STYLE, m.range.first, m.range.last + 1,
                "Passive voice — consider the active voice", emptyList(), 1))
        }
        return out
    }

    private fun countSyllables(word: String): Int {
        var w = word.lowercase().replace(Regex("[^a-z]"), "")
        if (w.isEmpty()) return 0
        if (w.length <= 3) return 1
        w = w.replace(Regex("(?:[^laeiouy]es|[^laeiouy]e)$"), "")
        w = w.replace(Regex("^y"), "")
        val groups = Regex("[aeiouy]{1,2}").findAll(w).count()
        return if (groups <= 0) 1 else groups
    }

    fun readability(text: String): Readability {
        val clean = text.trim()
        if (clean.isEmpty()) return Readability(0, 0, 0, 100.0, 0.0)
        val sentences = maxOf(1, clean.split(Regex("(?<=[.!?]) +")).count { it.isNotBlank() })
        val words = clean.split(Regex(" +")).filter { it.any { ch -> ch.isLetter() } }
        val syllables = words.sumOf { countSyllables(it) }
        val w = maxOf(1, words.size)
        val ease = 206.835 - 1.015 * (w.toDouble() / sentences) - 84.6 * (syllables.toDouble() / w)
        val grade = 0.39 * (w.toDouble() / sentences) + 11.8 * (syllables.toDouble() / w) - 15.59
        return Readability(sentences, words.size, syllables, ease, grade)
    }
}
