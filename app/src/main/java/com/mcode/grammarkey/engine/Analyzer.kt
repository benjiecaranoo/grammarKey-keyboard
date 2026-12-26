package com.mcode.grammarkey.engine

data class Analysis(
    val text: String,
    val issues: List<Issue>,
    val sentenceStart: Int,
    val sentenceEnd: Int,
    val wordStart: Int,
    val wordEnd: Int,
    val lastWord: String,
    val readability: StyleRules.Readability
) {
    val hasIssues: Boolean get() = issues.isNotEmpty()
    fun issuesIn(from: Int, to: Int): List<Issue> =
        issues.filter { it.start < to && it.end > from }
}

class Analyzer(private val dict: Dictionary) {

    fun analyze(text: String, cursor: Int): Analysis {
        val tokens = Tokenizer.tokenize(text)
        val words = tokens.filter { it.isWord }
        val issues = ArrayList<Issue>()

        for (r in GrammarRules.rules) issues.addAll(r.scan(text))
        for (r in GrammarRules.wordRules) issues.addAll(r.scan(text))
        issues.addAll(GrammarRules.scanContextual(text, tokens))
        issues.addAll(StyleRules.passiveIssues(text))
        issues.addAll(spellingIssues(text, words, issues))

        val deduped = dedupe(issues).sortedBy { it.start }

        val range = sentenceRange(text, cursor)
        val lastWord = words.lastOrNull { it.end <= cursor && cursor - it.end < 3 }
        val readability = StyleRules.readability(text)

        return Analysis(
            text = text,
            issues = deduped,
            sentenceStart = range.first,
            sentenceEnd = range.second,
            wordStart = lastWord?.start ?: -1,
            wordEnd = lastWord?.end ?: -1,
            lastWord = lastWord?.text ?: "",
            readability = readability
        )
    }

    /** Words the dictionary does not recognise. */
    private fun spellingIssues(
        text: String,
        words: List<Tokenizer.Tok>,
        existing: List<Issue>
    ): List<Issue> {
        if (!dict.isReady) return emptyList()
        val out = ArrayList<Issue>()
        for (w in words) {
            val raw = w.text
            // Short words are almost always acronyms or typos the curated
            // misspelling map already covers, so leave them alone.
            if (raw.length < 4) continue
            if (raw.any { it.isDigit() }) continue
            if (raw.contains('@') || raw.contains('/')) continue
            if (raw.length <= 5 && raw.all { it.isUpperCase() }) continue
            if (existing.any { it.start < w.end && it.end > w.start }) continue

            val lower = raw.lowercase()
            if (dict.isKnown(lower)) continue

            val capitalized = raw.first().isUpperCase()
            if (capitalized && dict.isProperNoun(lower)) continue

            val suggestions = dict.suggest(lower)
            if (capitalized && suggestions.isEmpty()) continue

            val message = if (suggestions.isEmpty()) "Check spelling"
            else "Spelling: \"" + raw + "\""
            val severity = if (capitalized) 1 else 0
            out.add(Issue("spell", Category.SPELLING, w.start, w.end, message, suggestions, severity))
        }
        return out
    }

    private fun priority(issue: Issue): Int = when (issue.ruleId) {
        "confusable", "apostrophe", "misspelling" -> 0
        "redundant", "wordy", "subject_verb", "a_an", "double_word", "cap_i", "can_not" -> 1
        "space_before_punct", "repeat_bang", "repeat_question", "repeat_comma" -> 2
        "spell" -> 3
        "space_after", "comma_conjunction", "transition_comma" -> 4
        "cliche", "filler", "passive" -> 5
        else -> 6
    }

    /** Drops issues that overlap a higher-priority issue. */
    private fun dedupe(issues: List<Issue>): List<Issue> {
        val sorted = issues.sortedWith(
            compareBy({ priority(it) }, { -(it.end - it.start) }, { it.start })
        )
        val kept = ArrayList<Issue>(sorted.size)
        for (i in sorted) {
            var clash = false
            for (k in kept) {
                if (i.start < k.end && i.end > k.start) { clash = true; break }
                // zero-length insertions clash only when they sit inside the other span
                if (i.start == i.end && k.start == k.end && i.start == k.start) { clash = true; break }
            }
            if (!clash) kept.add(i)
        }
        return kept
    }

    private val abbreviations = setOf(
        "mr", "mrs", "ms", "dr", "prof", "sr", "jr", "st", "vs", "etc", "eg", "ie",
        "inc", "ltd", "co", "corp", "dept", "est", "fig", "al", "approx", "no", "vol", "u.s"
    )

    /** Character range of the sentence that contains the cursor. */
    fun sentenceRange(text: String, cursor: Int): Pair<Int, Int> {
        val c = cursor.coerceIn(0, text.length)
        var start = 0
        var i = 0
        while (i < text.length && i < c) {
            val ch = text[i]
            if (ch == '.' || ch == '!' || ch == '?') {
                var j = i + 1
                while (j < text.length && (text[j] == '"' || text[j] == '\'' || text[j] == ')' || text[j] == ']')) j++
                if (j >= text.length) { start = text.length; i = j; break }
                if (text[j].isWhitespace()) {
                    val prevWord = text.substring(0, i).split(Regex("\\s+")).lastOrNull()?.lowercase()
                    if (prevWord == null || prevWord !in abbreviations) {
                        var k = j
                        while (k < text.length && text[k].isWhitespace()) k++
                        start = k
                    }
                }
            }
            i++
        }
        var end = text.length
        var j2 = c
        while (j2 < text.length) {
            val ch = text[j2]
            if (ch == '.' || ch == '!' || ch == '?') {
                var k = j2 + 1
                while (k < text.length && (text[k] == '"' || text[k] == '\'' || text[k] == ')' || text[k] == ']')) k++
                val prevWord = text.substring(0, j2).split(Regex("\\s+")).lastOrNull()?.lowercase()
                val isAbbrev = prevWord != null && prevWord in abbreviations
                if (!isAbbrev && (k >= text.length || text[k].isWhitespace())) { end = j2 + 1; break }
            }
            j2++
        }
        return start to end
    }
}
