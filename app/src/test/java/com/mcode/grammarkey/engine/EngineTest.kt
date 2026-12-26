package com.mcode.grammarkey.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File

/**
 * JVM tests for the offline grammar engine. They run against the same word lists
 * that ship in the APK assets.
 */
class EngineTest {

    companion object {
        private lateinit var dict: Dictionary
        private lateinit var analyzer: Analyzer

        @BeforeClass
        @JvmStatic
        fun setUp() {
            val candidates = listOf(
                File("src/main/assets/dict"),
                File("app/src/main/assets/dict"),
                File("../app/src/main/assets/dict")
            )
            // The word list ships in parts, so look for any of them.
            val dir = candidates.firstOrNull { candidate ->
                candidate.listFiles { f -> f.isFile && f.name.startsWith("en_words") && f.name.endsWith(".txt") }?.isNotEmpty() == true
            } ?: throw IllegalStateException("dictionary assets not found")
            dict = Dictionary.loadFromDirectory(dir)
            analyzer = Analyzer(dict)
        }
    }

    private fun issues(text: String): List<Issue> = analyzer.analyze(text, text.length).issues

    private fun rule(text: String, ruleId: String): Issue? =
        issues(text).firstOrNull { it.ruleId == ruleId }

    private fun fix(text: String, ruleId: String): String? =
        rule(text, ruleId)?.replacements?.firstOrNull()

    @Test
    fun dictionaryLoads() {
        assertTrue(dict.isReady)
        assertTrue(dict.isKnown("hello"))
        assertTrue(dict.isKnown("running"))
        assertTrue(dict.isKnown("organizations"))
        assertFalse(dict.isKnown("beleive"))
    }

    @Test
    fun flagsMisspelling() {
        assertNotNull("expected a spelling rule for 'beleive'", rule("I beleive this works.", "misspelling"))
        assertEquals("believe", fix("I beleive this works.", "misspelling"))
    }

    @Test
    fun flagsCommonMisspellings() {
        assertEquals("a lot", fix("That is alot of work.", "misspelling"))
        assertEquals("separate", fix("Please seperate the files.", "misspelling"))
    }

    @Test
    fun flagsConfusedWords() {
        assertEquals("They're going", fix("Their going to the store.", "confusable"))
        assertEquals("could have", fix("He could of gone.", "confusable"))
        assertEquals("It's going", fix("Its going to rain.", "confusable"))
    }

    @Test
    fun flagsSubjectVerbAgreement() {
        assertEquals("has", fix("He have a book.", "subject_verb"))
        assertEquals("are", fix("They is ready.", "subject_verb"))
    }

    @Test
    fun flagsArticleAgreement() {
        assertEquals("an", fix("This is a apple.", "a_an"))
        assertEquals("a", fix("She is an teacher.", "a_an"))
        // "an hour" is correct English - the vowel-sound list must not flag it
        assertNull(fix("It takes an hour to wait.", "a_an"))
    }

    @Test
    fun flagsRepeatedWords() {
        assertNotNull(rule("I went to the the store.", "double_word"))
    }

    @Test
    fun flagsLowercaseI() {
        assertNotNull(rule("i think this is right.", "cap_i"))
        assertEquals("I", fix("i think this is right.", "cap_i"))
    }

    @Test
    fun flagsCapitalisation() {
        assertNotNull(rule("this is a new sentence.", "cap_sentence"))
    }

    @Test
    fun flagsWordyPhrasing() {
        assertEquals("To", fix("In order to succeed you must try.", "wordy"))
        assertEquals("because", fix("It failed due to the fact that it rained.", "wordy"))
    }

    @Test
    fun flagsRedundantPhrasing() {
        assertEquals("result", fix("The end result was good.", "redundant"))
    }

    @Test
    fun flagsSpaceBeforePunctuation() {
        assertNotNull(rule("Hello , world", "space_before_punct"))
    }

    @Test
    fun cleanTextHasNoHardIssues() {
        val samples = listOf(
            "The quick brown fox jumps over the lazy dog.",
            "We need to finalize the report before the meeting on Friday.",
            "She writes code every day and enjoys it.",
            "Please send me the file when you have a moment."
        )
        for (s in samples) {
            val hard = issues(s).filter {
                it.category == Category.SPELLING ||
                    it.category == Category.GRAMMAR ||
                    it.category == Category.PUNCTUATION
            }
            assertTrue("false positives in: " + s + " -> " + hard.map { it.message }, hard.isEmpty())
        }
    }

    @Test
    fun sentenceRangeIsDetected() {
        val text = "First sentence here. Second sentence here"
        val a = analyzer.analyze(text, text.length)
        assertTrue(a.sentenceStart > 0)
        assertTrue(a.sentenceEnd >= a.sentenceStart)
    }

    @Test
    fun spellSuggestionsAreRanked() {
        val s = dict.suggest("elphant")
        assertTrue("expected a suggestion, got " + s, s.contains("elephant"))
    }

    @Test
    fun formalToneExpandsContractions() {
        val out = ToneRewriter.rewrite("I'm not sure about this.", Tone.FORMAL)
        assertTrue(out, out.contains("I am not sure"))
    }

    @Test
    fun friendlyToneContracts() {
        val out = ToneRewriter.rewrite("I am not sure about this.", Tone.FRIENDLY)
        assertTrue(out, out.contains("I'm not sure"))
    }

    @Test
    fun conciseToneCutsFiller() {
        val out = ToneRewriter.rewrite("In order to win, you need to practice.", Tone.CONCISE)
        assertFalse(out, out.contains("in order to"))
        assertTrue(out, out.lowercase().startsWith("to win"))
    }

    @Test
    fun confidentToneRemovesHedging() {
        val out = ToneRewriter.rewrite("I think that we should maybe try it.", Tone.CONFIDENT)
        assertFalse(out, out.contains("I think"))
        assertFalse(out, out.contains("maybe"))
    }

    @Test
    fun readabilityIsComputed() {
        val simple = StyleRules.readability("The cat sat on the mat.")
        val complex = StyleRules.readability(
            "Notwithstanding the aforementioned considerations, the implementation of the " +
                "aforementioned methodology necessitates comprehensive documentation."
        )
        assertTrue(simple.ease > 80.0)
        assertTrue(complex.grade > simple.grade)
    }
}
