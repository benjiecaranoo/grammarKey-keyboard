package com.mcode.grammarkey.engine

/**
 * Tokenizer: splits text into word tokens (letters, digits, internal apostrophes)
 * and individual punctuation / whitespace characters.
 */
object Tokenizer {
    data class Tok(val text: String, val start: Int, val end: Int, val isWord: Boolean)

    private const val APOSTROPHE = '\''
    private const val RSQUOTE = '\u2019'

    fun tokenize(text: String): List<Tok> {
        val out = ArrayList<Tok>(text.length / 4 + 8)
        var i = 0
        val n = text.length
        while (i < n) {
            val c = text[i]
            if (c.isLetter()) {
                val s = i
                var j = i
                while (j < n) {
                    val ch = text[j]
                    if (ch.isLetter() || ch.isDigit() || ch == APOSTROPHE || ch == RSQUOTE) j++ else break
                }
                var e = j
                while (e > s && (text[e - 1] == APOSTROPHE || text[e - 1] == RSQUOTE)) e--
                if (e > s) out.add(Tok(text.substring(s, e), s, e, true))
                i = j
            } else if (c.isDigit()) {
                val s = i
                var j = i
                while (j < n && (text[j].isDigit() || text[j] == '.' || text[j] == '%')) j++
                out.add(Tok(text.substring(s, j), s, j, false))
                i = j
            } else {
                out.add(Tok(c.toString(), i, i + 1, false))
                i++
            }
        }
        return out
    }
}

internal fun applyCase(template: String, sample: String): String {
    if (sample.isEmpty() || template.isEmpty()) return template
    if (sample.length > 1 && sample.all { it.isUpperCase() }) return template.uppercase()
    if (sample[0].isUpperCase()) return template.replaceFirstChar { it.uppercaseChar() }
    return template
}

/** Replaces a matched span with one of a fixed set of rewrites. */
class TextRule(
    val id: String,
    val category: Category,
    val pattern: Regex,
    val message: String,
    val targetGroup: Int = 0,
    val replacements: List<String> = emptyList(),
    val severity: Int = 0
) {
    fun scan(text: String): List<Issue> {
        if (replacements.isEmpty()) return emptyList()
        val out = ArrayList<Issue>()
        for (m in pattern.findAll(text)) {
            val g = m.groups[targetGroup] ?: continue
            val fixes = replacements.map { applyCase(it, g.value) }.distinct()
            out.add(Issue(id, category, g.range.first, g.range.last + 1, message, fixes, severity))
        }
        return out
    }
}

/** Each misspelled word maps to its own correction. */
class WordRule(
    val id: String,
    val category: Category,
    val fixes: Map<String, String>,
    val message: String,
    val severity: Int = 0
) {
    private val regex: Regex = Regex(
        """\b(""" + fixes.keys.joinToString("|") { Regex.escape(it) } + """)\b""",
        RegexOption.IGNORE_CASE
    )

    fun scan(text: String): List<Issue> {
        val out = ArrayList<Issue>()
        for (m in regex.findAll(text)) {
            val g = m.groups[1] ?: continue
            val fix = fixes[g.value.lowercase()] ?: continue
            out.add(Issue(id, category, g.range.first, g.range.last + 1, message, listOf(fix), severity))
        }
        return out
    }
}

object GrammarRules {

    private val ICASE = RegexOption.IGNORE_CASE

    /** Contractions written without an apostrophe. */
    private val Contractions = mapOf(
        "dont" to "don't", "doesnt" to "doesn't", "didnt" to "didn't", "isnt" to "isn't",
        "arent" to "aren't", "wasnt" to "wasn't", "werent" to "weren't", "cant" to "can't",
        "couldnt" to "couldn't", "shouldnt" to "shouldn't", "wouldnt" to "wouldn't",
        "wont" to "won't", "havent" to "haven't", "hasnt" to "hasn't", "hadnt" to "hadn't",
        "youre" to "you're", "youve" to "you've", "youll" to "you'll", "theyre" to "they're",
        "theyve" to "they've", "theyll" to "they'll", "were" to "we're", "weve" to "we've",
        "im" to "I'm", "ive" to "I've", "ill" to "I'll", "id" to "I'd",
        "hes" to "he's", "shes" to "she's", "lets" to "let's",
        "whats" to "what's", "whos" to "who's", "aint" to "ain't",
        "shouldve" to "should've", "couldve" to "could've",
        "wouldve" to "would've", "mustve" to "must've", "yall" to "you all"
    )

    /** Multi-word confusions. */
    private val PhraseFixes = mapOf(
        "your welcome" to "you're welcome", "your right" to "you're right",
        "your wrong" to "you're wrong", "your not" to "you're not",
        "your going to" to "you're going to", "your the" to "you're the",
        "your a" to "you're a", "your an" to "you're an", "your doing" to "you're doing",
        "your looking" to "you're looking",
        "their are" to "there are", "their is" to "there is", "their was" to "there was",
        "their will" to "there will", "their going" to "they're going",
        "their not" to "they're not", "their doing" to "they're doing",
        "their right" to "they're right", "there going to" to "they're going to",
        "there not" to "they're not", "there a" to "they're a", "there done" to "they're done",
        "whose the" to "who's the", "whose going" to "who's going", "whose your" to "who's your",
        "more then" to "more than", "less then" to "less than", "rather then" to "rather than",
        "other then" to "other than", "greater then" to "greater than",
        "better then" to "better than", "different then" to "different than",
        "had an affect" to "had an effect", "no affect" to "no effect",
        "the affect" to "the effect", "affect of" to "effect of", "affects of" to "effects of",
        "to much" to "too much", "to many" to "too many", "to little" to "too little",
        "to far" to "too far",
        "in principal" to "in principle", "the principal of" to "the principle of",
        "accept for" to "except for", "weather or not" to "whether or not",
        "could of" to "could have", "should of" to "should have", "would of" to "would have",
        "must of" to "must have", "might of" to "might have",
        "its going" to "it's going", "its not" to "it's not", "its a" to "it's a",
        "its an" to "it's an", "its the" to "it's the", "its really" to "it's really",
        "its getting" to "it's getting", "its raining" to "it's raining",
        "your done" to "you're done", "your sure" to "you're sure",
        "its own" to "its own", "it's color" to "its color", "it's size" to "its size",
        "it's name" to "its name", "it's value" to "its value", "it's purpose" to "its purpose",
        "it's design" to "its design", "it's contents" to "its contents",
        "it's team" to "its team", "it's role" to "its role"
    )

    private val Misspellings = mapOf(
        "alot" to "a lot", "aswell" to "as well", "incase" to "in case",
        "infact" to "in fact", "eachother" to "each other", "anymore" to "any more",
        "definately" to "definitely", "definate" to "definite", "seperate" to "separate",
        "seperately" to "separately", "occured" to "occurred", "occuring" to "occurring",
        "recieve" to "receive", "recieved" to "received", "beleive" to "believe",
        "acheive" to "achieve", "acheived" to "achieved", "arguement" to "argument",
        "buisness" to "business", "calender" to "calendar", "concious" to "conscious",
        "existance" to "existence", "goverment" to "government", "independant" to "independent",
        "neccessary" to "necessary", "necessarry" to "necessary", "occassion" to "occasion",
        "publically" to "publicly", "refered" to "referred", "refering" to "referring",
        "succesful" to "successful", "successfull" to "successful", "tommorow" to "tomorrow",
        "tommorrow" to "tomorrow", "untill" to "until", "wich" to "which",
        "writting" to "writing", "writen" to "written", "begining" to "beginning",
        "comming" to "coming", "runing" to "running", "stoping" to "stopping",
        "prefered" to "preferred", "embeded" to "embedded", "commited" to "committed",
        "targetting" to "targeting", "informations" to "information", "advices" to "advice",
        "equipments" to "equipment", "softwares" to "software", "peoples" to "people",
        "childrens" to "children", "lifes" to "lives", "criterias" to "criteria",
        "phenomenons" to "phenomena", "bactarias" to "bacteria", "mediums" to "media",
        "curriculums" to "curricula", "alumnis" to "alumni",
        "teh" to "the", "adn" to "and", "taht" to "that", "thier" to "their",
        "freind" to "friend", "grammer" to "grammar", "gramar" to "grammar",
        "spellling" to "spelling", "accomodate" to "accommodate",
        "accomodation" to "accommodation", "embarass" to "embarrass", "harrass" to "harass",
        "maintainance" to "maintenance", "occassionally" to "occasionally",
        "priviledge" to "privilege", "recomend" to "recommend",
        "recomendation" to "recommendation", "suprise" to "surprise",
        "tounge" to "tongue", "wierd" to "weird", "truely" to "truly",
        "collegue" to "colleague", "excellant" to "excellent", "excellance" to "excellence",
        "inteligent" to "intelligent", "neccessity" to "necessity",
        "noticable" to "noticeable", "posession" to "possession", "propoganda" to "propaganda",
        "rythm" to "rhythm", "similiar" to "similar", "sincerly" to "sincerely",
        "speach" to "speech", "stucture" to "structure", "treshold" to "threshold",
        "vaccuum" to "vacuum", "vegatarian" to "vegetarian", "wether" to "whether",
        "whereever" to "wherever", "comparision" to "comparison", "irregardless" to "regardless",
        "therefor" to "therefore", "becuase" to "because", "buisness" to "business",
        "completly" to "completely", "definitly" to "definitely", "enviroment" to "environment",
        "foriegn" to "foreign", "happend" to "happened", "independance" to "independence",
        "knowlege" to "knowledge", "liason" to "liaison", "libary" to "library",
        "managable" to "manageable", "occurrance" to "occurrence", "persistant" to "persistent",
        "preferrable" to "preferable", "responsability" to "responsibility",
        "strenght" to "strength", "supercede" to "supersede", "transfered" to "transferred",
        "unkown" to "unknown", "wich" to "which"
    )

    private val Redundancies = mapOf(
        "absolutely essential" to "essential", "completely eliminate" to "eliminate",
        "basic fundamentals" to "fundamentals", "close proximity" to "proximity",
        "end result" to "result", "final outcome" to "outcome", "free gift" to "gift",
        "future plans" to "plans", "past history" to "history",
        "personal opinion" to "opinion", "unexpected surprise" to "surprise",
        "added bonus" to "bonus", "advance planning" to "planning",
        "repeat again" to "repeat", "revert back" to "revert",
        "combine together" to "combine", "join together" to "join",
        "new innovation" to "innovation", "all of a sudden" to "suddenly",
        "amount of people" to "number of people",
        "the reason why is because" to "the reason is because",
        "each and every" to "each", "each others" to "each other",
        "more better" to "better", "most unique" to "unique", "very unique" to "unique",
        "most best" to "best", "more easier" to "easier",
        "more clearer" to "clearer", "most easiest" to "easiest",
        "can able to" to "can", "I am agree" to "I agree",
        "discuss about" to "discuss", "enter into" to "enter",
        "married with" to "married to", "comprised of" to "comprised",
        "comprised with" to "comprised of", "consist of" to "consists of",
        "in the amount of time" to "while",
        "for all intensive purposes" to "for all intents and purposes",
        "for the time being" to "currently",
        "due to the fact" to "because"
    )

    private val Wordiness = mapOf(
        "in order to" to "to", "due to the fact that" to "because",
        "at this point in time" to "now", "in the event that" to "if",
        "for the purpose of" to "to", "with regard to" to "about",
        "in spite of the fact that" to "although", "a large number of" to "many",
        "the majority of" to "most", "has the ability to" to "can",
        "it is important to note that" to "", "please note that" to "",
        "needless to say" to "", "at the end of the day" to "",
        "in this day and age" to "today", "for the sake of" to "for",
        "in the process of" to "currently", "with the exception of" to "except",
        "is able to" to "can", "are able to" to "can", "make sure that" to "ensure",
        "the truth of the matter is" to "", "when all is said and done" to "",
        "in the near future" to "soon", "on a daily basis" to "daily"
    )

    private val Cliches = listOf(
        "think outside the box", "low-hanging fruit", "touch base", "move the needle",
        "paradigm shift", "synergy", "game changer", "best practice",
        "core competency", "going forward", "circle back", "deep dive",
        "value-add", "needle in a haystack", "bite the bullet", "push the envelope",
        "moving forward", "on the same page", "costs of doing business"
    )

    private val FillerWords = listOf(
        "basically", "actually", "literally", "obviously", "clearly",
        "kind of", "sort of"
    )

    /** Word boundary matcher for a fixed phrase. */
    private fun phraseRegex(phrase: String): Regex = phrasePattern(phrase)

    val rules: List<TextRule> by lazy {
        val list = ArrayList<TextRule>()

        list.add(TextRule(
            "space_before_punct", Category.PUNCTUATION,
            Regex("""([ \t]+)([,.;:!?%])"""), "Remove the space before the punctuation",
            1, listOf("")
        ))
        list.add(TextRule(
            "repeat_bang", Category.PUNCTUATION,
            Regex("""!{2,}"""), "Use a single exclamation mark", 0, listOf("!")
        ))
        list.add(TextRule(
            "repeat_question", Category.PUNCTUATION,
            Regex("""\?{2,}"""), "Use a single question mark", 0, listOf("?")
        ))
        list.add(TextRule(
            "repeat_comma", Category.PUNCTUATION,
            Regex("""\.{2,}"""), "Use a single period", 0, listOf(".")
        ))
        list.add(TextRule(
            "can_not", Category.GRAMMAR,
            Regex("""\bcan not\b""", ICASE), "Use \"cannot\"", 0, listOf("cannot")
        ))

        fun addPhrases(id: String, cat: Category, map: Map<String, String>, msg: String) {
            for ((k, v) in map) {
                list.add(TextRule(
                    id, cat, phraseRegex(k), msg + ": \"" + k + "\"", 0, listOf(v), 1
                ))
            }
        }
        addPhrases("confusable", Category.GRAMMAR, PhraseFixes, "Likely mix-up")
        addPhrases("redundant", Category.CLARITY, Redundancies, "Redundant phrase")
        addPhrases("wordy", Category.CLARITY, Wordiness, "Consider a more direct phrasing")
        for (c in Cliches) {
            list.add(TextRule(
                "cliche", Category.STYLE, phraseRegex(c),
                "Common phrase — consider rewording: \"" + c + "\"", 0, listOf(""), 1
            ))
        }
        list
    }

    val wordRules: List<WordRule> by lazy {
        listOf(
            WordRule("apostrophe", Category.GRAMMAR, Contractions, "Missing apostrophe"),
            WordRule("misspelling", Category.SPELLING, Misspellings, "Possible misspelling"),
        )
    }

    private val VowelSoundWords = setOf(
        "hour", "honest", "honestly", "honor", "honour", "honorable", "heir",
        "mba", "mba's", "mla", "nba", "nda", "faq", "rss", "html", "xml", "http", "https",
        "fbi", "nasa", "sms", "sos", "sql", "suv", "one", "once", "user", "users",
        "utility", "uniform", "unique", "european", "eulogy", "ubiquitous"
    )

    private val DoubledExceptions = setOf("had had", "that that", "who who")

    private val PluralVerbs = setOf("are", "were", "have", "do")
    private val SingularVerbs = setOf("is", "was", "has", "does")
    private val PluralSubjects = setOf("i", "we", "they", "you", "these", "those", "both", "many", "few")
    private val SingularSubjects = setOf(
        "he", "she", "it", "this", "everyone", "nobody", "someone", "anyone",
        "something", "everything"
    )

    private val Transitions = listOf(
        "However", "Therefore", "Moreover", "Furthermore", "Nevertheless",
        "Otherwise", "Additionally", "Similarly", "Consequently", "Meanwhile",
        "Instead", "Finally", "Next", "Also"
    )

    private val Abbreviations = setOf(
        "mr", "mrs", "ms", "dr", "prof", "sr", "jr", "st", "vs", "etc", "eg", "ie",
        "inc", "ltd", "co", "corp", "dept", "est", "fig", "al", "approx", "no", "vol"
    )

    /** Checks that need token context rather than a plain regex. */
    fun scanContextual(text: String, tokens: List<Tokenizer.Tok>): List<Issue> {
        val out = ArrayList<Issue>()
        val words = tokens.filter { it.isWord }

        // 1. Repeated words ("the the")
        for (i in 0 until words.size - 1) {
            val a = words[i]; val b = words[i + 1]
            if (a.text.lowercase() != b.text.lowercase()) continue
            val between = text.substring(a.end, b.start)
            if (between.any { !it.isWhitespace() }) continue
            val phrase = a.text.lowercase() + " " + b.text.lowercase()
            if (phrase in DoubledExceptions) continue
            out.add(Issue("double_word", Category.GRAMMAR, a.start, b.end,
                "Repeated word", listOf(a.text)))
        }

        // 2. a / an
        for (i in 0 until words.size - 1) {
            val a = words[i]; val b = words[i + 1]
            val lower = a.text.lowercase()
            if (lower != "a" && lower != "an") continue
            val nextWord = b.text
            if (nextWord.isEmpty()) continue
            val vowelSound = startsWithVowelSound(nextWord)
            val consonantSound = !vowelSound && nextWord.first().lowercaseChar() !in "aeiou"
            if (lower == "a" && vowelSound) {
                out.add(Issue("a_an", Category.GRAMMAR, a.start, a.end,
                    "Use \"an\" before a vowel sound", listOf("an")))
            } else if (lower == "an" && consonantSound) {
                out.add(Issue("a_an", Category.GRAMMAR, a.start, a.end,
                    "Use \"a\" before a consonant sound", listOf("a")))
            }
        }

        // 3. Subject-verb agreement
        for (i in 0 until words.size - 1) {
            val s = words[i]; val v = words[i + 1]
            val subj = s.text.lowercase()
            val verb = v.text.lowercase()
            if (verb !in PluralVerbs && verb !in SingularVerbs) continue
            when {
                subj in SingularSubjects && verb in PluralVerbs -> {
                    val fix = when (verb) {
                        "are" -> "is"; "were" -> "was"; "have" -> "has"; "do" -> "does"; else -> null
                    }
                    if (fix != null) out.add(Issue("subject_verb", Category.GRAMMAR, v.start, v.end,
                        "\"" + subj + "\" is singular — use \"" + fix + "\"", listOf(fix)))
                }
                subj in PluralSubjects && verb in SingularVerbs -> {
                    val fix = when (verb) {
                        "is" -> "are"; "was" -> "were"; "has" -> "have"; "does" -> "do"; else -> null
                    }
                    if (fix != null) out.add(Issue("subject_verb", Category.GRAMMAR, v.start, v.end,
                        "\"" + subj + "\" is plural — use \"" + fix + "\"", listOf(fix)))
                }
            }
        }

        // 4. Capitalisation
        for (w in words) {
            val lower = w.text.lowercase()
            if (lower == "i" || lower.startsWith("i'")) {
                out.add(Issue("cap_i", Category.GRAMMAR, w.start, w.end,
                    "The pronoun \"I\" is always capitalized",
                    listOf(applyCase("I", w.text))))
            }
        }
        for (s in sentenceStarts(text)) {
            val w = words.firstOrNull { it.start >= s && it.end <= s + 12 } ?: continue
            if (w.text.first().isUpperCase()) continue
            val lower = w.text.lowercase()
            if (lower in Abbreviations || lower == "i") continue
            out.add(Issue("cap_sentence", Category.GRAMMAR, w.start, w.end,
                "Start the sentence with a capital letter",
                listOf(w.text.replaceFirstChar { it.uppercaseChar() }), 1))
        }

        // 5. Missing space after a sentence or after a comma
        for (i in 0 until tokens.size - 1) {
            val t = tokens[i]; val n = tokens[i + 1]
            if (t.text != "." && t.text != "?" && t.text != "!" && t.text != "," &&
                t.text != ";" && t.text != ":") continue
            if (!n.isWord) continue
            if (t.end != n.start) continue
            val prevWord = words.lastOrNull { it.end <= t.start }
            if (prevWord != null && prevWord.text.lowercase() in Abbreviations) continue
            if (prevWord != null && prevWord.text.any { it.isDigit() }) continue
            if (text.regionMatches(t.end, "//", 0, 2, ignoreCase = true)) continue
            if (text.take(t.end).contains("http")) continue
            if (n.text.first().isUpperCase() && t.text == ".") continue
            val label = if (t.text == "." || t.text == "?" || t.text == "!") "sentence" else "punctuation"
            out.add(Issue("space_after", Category.PUNCTUATION, t.end, t.end,
                "Add a space after the " + label, listOf(" "), 1))
        }

        // 6. Comma before a coordinating conjunction joining clauses
        for (i in 0 until words.size - 1) {
            val c = words[i]
            if (c.text.lowercase() !in setOf("and", "but", "or")) continue
            if (i == 0) continue
            if (c.start > 0 && text[c.start - 1] == ',') continue
            val next = words.getOrNull(i + 1) ?: continue
            val subj = next.text.lowercase()
            val isSubject = subj in SingularSubjects || subj in PluralSubjects ||
                subj == "the" || subj == "a" || subj == "an"
            if (!isSubject) continue
            val after = words.getOrNull(i + 2) ?: continue
            val verb = after.text.lowercase()
            if (verb !in PluralVerbs && verb !in SingularVerbs &&
                verb !in setOf("can", "will", "would", "should", "could", "may", "might")) continue
            out.add(Issue("comma_conjunction", Category.PUNCTUATION, c.start, c.start,
                "Consider a comma before \"" + c.text + "\"", listOf(", "), 1))
        }

        // 7. Filler words (style note, no automatic fix)
        for (w in words) {
            val lower = w.text.lowercase()
            if (lower in FillerWords) {
                out.add(Issue("filler", Category.STYLE, w.start, w.end,
                    "Filler word — consider removing", emptyList(), 1))
            }
        }

        // 8. Transition word should be followed by a comma
        for (t in Transitions) {
            val re = Regex("""\b""" + Regex.escape(t) + """\b(?![,;:])""", ICASE)
            for (m in re.findAll(text)) {
                val after = m.range.last + 1
                if (after >= text.length) continue
                if (!text[after].isWhitespace()) continue
                out.add(Issue("transition_comma", Category.PUNCTUATION, m.range.first, m.range.last + 1,
                    "Use a comma after \"" + t + "\"", listOf(t + ","), 1))
            }
        }

        return out
    }

    private fun startsWithVowelSound(word: String): Boolean {
        val w = word.lowercase()
        if (w in VowelSoundWords) return true
        val first = w.firstOrNull() ?: return false
        if (first !in "aeiou") return false
        if (first == 'u' && w.length > 1 && w[1] !in "aeio") return false
        if (first == 'e' && w.length > 1 && w[1] == 'u') return true
        return true
    }

    /** Offsets where a sentence starts (after . ! ? plus whitespace). */
    fun sentenceStarts(text: String): List<Int> {
        val out = ArrayList<Int>()
        if (text.isNotEmpty() && !text[0].isWhitespace()) out.add(0)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '.' || c == '!' || c == '?') {
                var j = i + 1
                while (j < text.length && (text[j] == '"' || text[j] == '\'' || text[j] == ')' || text[j] == ']')) j++
                if (j < text.length && text[j].isWhitespace()) {
                    var k = j
                    while (k < text.length && text[k].isWhitespace()) k++
                    if (k > j && k < text.length) out.add(k)
                }
                i = j
            } else i++
        }
        return out
    }
}
