package com.mcode.grammarkey.engine

/**
 * Builds a word-boundary regex for a phrase.
 *
 * Kotlin's [Regex.escape] wraps the literal in \Q...\E, so the whitespace
 * between words has to be spliced in between the escaped words rather than
 * into one escaped blob.
 */
internal fun phrasePattern(phrase: String, ignoreCase: Boolean = true): Regex {
    val words = phrase.split(" ", "\t", "\n").filter { it.isNotEmpty() }
    if (words.isEmpty()) return Regex("(?!)")
    val body = words.joinToString("\\s+") { Regex.escape(it) }
    val flags = if (ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet()
    return Regex("\\b" + body + "\\b", flags)
}
