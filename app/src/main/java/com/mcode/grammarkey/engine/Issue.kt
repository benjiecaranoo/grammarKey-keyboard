package com.mcode.grammarkey.engine

enum class Category(val label: String, val colorKey: String) {
    SPELLING("Spelling", "spelling"),
    GRAMMAR("Grammar", "grammar"),
    PUNCTUATION("Punctuation", "grammar"),
    STYLE("Style", "style"),
    CLARITY("Clarity", "style")
}

data class Issue(
    val ruleId: String,
    val category: Category,
    val start: Int,
    val end: Int,
    val message: String,
    val replacements: List<String>,
    val severity: Int = 0
) {
    val length: Int get() = (end - start).coerceAtLeast(0)
}

enum class Tone(val id: String, val label: String, val aiPrompt: String) {
    FORMAL("formal", "Formal", "Rewrite the text in a formal, professional tone."),
    FRIENDLY("friendly", "Friendly", "Rewrite the text in a warm, friendly tone."),
    CONFIDENT("confident", "Confident", "Rewrite the text in a confident, assertive tone."),
    CONCISE("concise", "Concise", "Rewrite the text to be concise, removing filler and redundancy."),
    EMPATHETIC("empathetic", "Empathetic", "Rewrite the text in an empathetic, understanding tone.")
}
