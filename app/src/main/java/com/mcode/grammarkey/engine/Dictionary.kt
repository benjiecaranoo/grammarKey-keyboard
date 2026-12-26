package com.mcode.grammarkey.engine

import android.content.Context
import java.io.BufferedReader
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import kotlin.math.min

/**
 * On-device English dictionary.
 *
 * - [known]       every accepted word (common words, rare words, proper nouns, contractions)
 * - [freqRank]    position in the frequency list, used to rank spelling suggestions
 * - [suggestPool] the frequent subset we generate edit-distance candidates from (keeps it fast)
 */
class Dictionary private constructor() {

    @Volatile var isReady = false
        private set

    private val known = HashSet<String>(220_000)
    private val freqRank = HashMap<String, Int>(24_000)
    private val suggestPool = ArrayList<String>(14_000)
    private val properNouns = HashSet<String>()

    @Synchronized
    fun load(context: Context, onDone: (() -> Unit)? = null) {
        if (isReady) { onDone?.invoke(); return }
        Thread {
            try {
                // The word list ships in parts, so the assets are listed rather
                // than opened by a fixed name.
                val names = runCatching { context.assets.list("dict")?.toList() }.getOrNull().orEmpty()
                val wordParts = names.filter { it.startsWith("en_words") && it.endsWith(".txt") }.sorted()
                val freqParts = names.filter { it.startsWith("en_freq") && it.endsWith(".txt") }.sorted()

                if (wordParts.isEmpty()) {
                    runCatching { context.assets.open("dict/en_words.txt").use { loadWords(it) } }
                } else {
                    for (part in wordParts) {
                        runCatching { context.assets.open("dict/" + part).use { loadWords(it) } }
                    }
                }

                var rank = 0
                if (freqParts.isEmpty()) {
                    runCatching { rank = loadFreq(context.assets.open("dict/en_freq.txt"), rank) }
                } else {
                    for (part in freqParts) {
                        rank = loadFreq(context.assets.open("dict/" + part), rank)
                    }
                }

                runCatching { context.assets.open("dict/en_proper.txt").use { loadProper(it) } }
                runCatching { context.assets.open("dict/en_acronyms.txt").use { loadWords(it) } }
            } catch (t: Throwable) {
                // fall through: the engine still runs, only spelling is skipped
            }
            isReady = true
            onDone?.invoke()
        }.start()
    }

    private fun loadWords(stream: InputStream) {
        BufferedReader(InputStreamReader(stream)).forEachLine { line ->
            val w = line.trim().lowercase()
            if (w.isNotEmpty() && w.length <= 24) known.add(w)
        }
    }

    /** Loads a frequency list, continuing the rank from [startRank]. Returns the next free rank. */
    private fun loadFreq(stream: InputStream, startRank: Int): Int {
        var rank = startRank
        BufferedReader(InputStreamReader(stream)).forEachLine { line ->
            val w = line.trim().lowercase()
            if (w.isNotEmpty()) {
                freqRank[w] = rank
                known.add(w)
                if (rank < 12_000) suggestPool.add(w)
                rank++
            }
        }
        return rank
    }

    private fun loadProper(stream: InputStream) {
        BufferedReader(InputStreamReader(stream)).forEachLine { line ->
            val w = line.trim().lowercase()
            if (w.isNotEmpty()) {
                known.add(w)
                properNouns.add(w)
            }
        }
    }

    fun isProperNoun(word: String): Boolean = properNouns.contains(word.lowercase())

    /** Accepts the word if the dictionary has it, or a regular inflection of it. */
    fun isKnown(word: String): Boolean {
        val w = word.lowercase()
        if (w in known) return true
        if (w.length < 3) return false
        for (v in inflect(w)) if (v in known) return true
        return false
    }

    /** True when the word looks like an inflected form of a known root (used to skip spelling). */
    fun isInflection(word: String): Boolean {
        val w = word.lowercase()
        if (w.length < 3) return false
        for (v in inflect(w)) if (v in known) return true
        return false
    }

    private fun inflect(w: String): List<String> {
        val out = ArrayList<String>(14)
        fun add(s: String) { if (s.length in 3..24) out.add(s) }
        add(w + "s"); add(w + "es"); add(w + "ed"); add(w + "d"); add(w + "ing")
        add(w + "er"); add(w + "est"); add(w + "ly"); add(w + "ment"); add(w + "ness")
        if (w.endsWith("e")) {
            add(w.dropLast(1) + "ing"); add(w.dropLast(1) + "ed")
            add(w.dropLast(1) + "er"); add(w.dropLast(1) + "est")
        }
        if (w.endsWith("y") && w.length > 3 && w[w.length - 2] !in "aeiou") {
            add(w.dropLast(1) + "ies"); add(w.dropLast(1) + "ied")
            add(w.dropLast(1) + "ier"); add(w.dropLast(1) + "iest")
        }
        if (w.endsWith("s") && w.length > 3) {
            add(w.dropLast(1)); add(w.dropLast(1) + "es"); add(w.dropLast(1) + "ing")
        }
        // run -> running, stop -> stopping
        if (w.length > 2 && w.last() !in "aeiouwxy" && w[w.length - 2] == w.last()) {
            add(w + w.last() + "ing"); add(w + w.last() + "ed"); add(w + w.last() + "er")
        }
        return out
    }

    /**
     * Candidate corrections for a misspelling, best first.
     * Edit distance 1 and 2 against the frequent word pool, ranked by distance then frequency.
     */
    fun suggest(word: String, limit: Int = 3): List<String> {
        val w = word.lowercase()
        if (w.isEmpty() || w in known) return emptyList()
        if (w.length > 22) return emptyList()

        val hits = HashMap<String, Int>()   // candidate -> distance
        for (cand in suggestPool) {
            if (kotlin.math.abs(cand.length - w.length) > 2) continue
            if (cand.length > 3 && w.length > 3 &&
                cand[0] != w[0] && cand[1] != w[1] && cand[0] != w[1]) {
                // keep - cheap transposition guard, not a hard filter
            }
            val d = boundedEditDistance(w, cand, 2)
            if (d in 1..2) {
                val prev = hits[cand]
                if (prev == null || prev > d) hits[cand] = d
            }
        }
        if (hits.isEmpty()) return emptyList()
        return hits.entries
            .sortedWith(compareBy({ it.value }, { freqRank[it.key] ?: 999_999 }, { it.key }))
            .take(limit)
            .map { it.key }
    }

    /** Edit distance with early exit once the limit is exceeded. */
    private fun boundedEditDistance(a: String, b: String, limit: Int): Int {
        val n = a.length; val m = b.length
        if (kotlin.math.abs(n - m) > limit) return limit + 1
        var prev = IntArray(m + 1) { it }
        var cur = IntArray(m + 1)
        for (i in 1..n) {
            cur[0] = i
            var rowMin = cur[0]
            for (j in 1..m) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = min(min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
                if (cur[j] < rowMin) rowMin = cur[j]
            }
            if (rowMin > limit) return limit + 1
            val tmp = prev; prev = cur; cur = tmp
        }
        return prev[m]
    }

    companion object {
        @Volatile private var instance: Dictionary? = null

        /** Loads a dictionary from plain files - used by the JVM unit tests. */
        fun loadFromDirectory(dir: File): Dictionary {
            val d = Dictionary()
            try {
                // Accepts both the single-file layout and the split one.
                val parts = dir.listFiles { f -> f.isFile && f.name.startsWith("en_words") && f.name.endsWith(".txt") }
                    ?.map { it.name }?.sorted().orEmpty()
                if (parts.isEmpty()) {
                    d.loadWords(File(dir, "en_words.txt").inputStream())
                } else {
                    for (part in parts) d.loadWords(File(dir, part).inputStream())
                }

                val freqParts = dir.listFiles { f -> f.isFile && f.name.startsWith("en_freq") && f.name.endsWith(".txt") }
                    ?.map { it.name }?.sorted().orEmpty()
                var rank = 0
                if (freqParts.isEmpty()) {
                    rank = d.loadFreq(File(dir, "en_freq.txt").inputStream(), rank)
                } else {
                    for (part in freqParts) rank = d.loadFreq(File(dir, part).inputStream(), rank)
                }

                d.loadProper(File(dir, "en_proper.txt").inputStream())
                try {
                    d.loadWords(File(dir, "en_acronyms.txt").inputStream())
                } catch (t: Throwable) { }
            } catch (t: Throwable) {
                // partial dictionary is still usable
            }
            for (w in EXTRA) d.known.add(w)
            d.isReady = true
            return d
        }

        fun get(context: Context): Dictionary {
            instance?.let { return it }
            synchronized(this) {
                instance?.let { return it }
                val d = Dictionary()
                instance = d
                d.load(context.applicationContext)
                return d
            }
        }

        private val EXTRA = listOf(
            "don't", "doesn't", "didn't", "isn't", "aren't", "wasn't", "weren't", "can't",
            "couldn't", "shouldn't", "wouldn't", "won't", "haven't", "hasn't", "hadn't",
            "you're", "you've", "you'll", "they're", "they've", "they'll", "we're", "we've",
            "we'll", "i'm", "i've", "i'll", "i'd", "it's", "that's", "there's", "here's",
            "he's", "she's", "what's", "who's", "let's", "i'm", "isn't", "aren't",
            "aint", "wanna", "gonna", "gotta", "lemme", "gimme", "dunno", "cuz", "coz",
            "alot", "alright", "aswell", "incase", "infact", "eachother", "anymore"
        )
    }
}
