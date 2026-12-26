package com.mcode.grammarkey.engine

/**
 * Rule-based tone rewriting. Runs fully offline; when a cloud model is configured
 * the service prefers the AI result and falls back to this.
 */
object ToneRewriter {

    private fun replacePhrase(text: String, from: String, to: String): String {
        val pattern = phrasePattern(from)
        return pattern.replace(text) { m ->
            val sample = m.value
            val template = to
            when {
                to.isEmpty() -> ""
                sample.length > 1 && sample.all { it.isUpperCase() } -> template.uppercase()
                sample.first().isUpperCase() -> template.replaceFirstChar { it.uppercaseChar() }
                else -> template
            }
        }
    }

    private val contractionsToLong = listOf(
        "I'm" to "I am", "I've" to "I have", "I'll" to "I will", "I'd" to "I would",
        "you're" to "you are", "you've" to "you have", "you'll" to "you will",
        "you're" to "you are", "we're" to "we are", "we've" to "we have",
        "we'll" to "we will", "they're" to "they are", "they've" to "they have",
        "they'll" to "they will", "he's" to "he is", "she's" to "she is",
        "it's" to "it is", "that's" to "that is", "there's" to "there is",
        "what's" to "what is", "who's" to "who is", "here's" to "here is",
        "let's" to "let us", "isn't" to "is not", "aren't" to "are not",
        "wasn't" to "was not", "weren't" to "were not", "don't" to "do not",
        "doesn't" to "does not", "didn't" to "did not", "can't" to "cannot",
        "couldn't" to "could not", "shouldn't" to "should not",
        "wouldn't" to "would not", "won't" to "will not", "haven't" to "have not",
        "hasn't" to "has not", "hadn't" to "had not", "mustn't" to "must not",
        "mightn't" to "might not", "needn't" to "need not", "ain't" to "is not"
    )

    private val longToContractions = listOf(
        "I am" to "I'm", "I have" to "I've", "I will" to "I'll", "I would" to "I'd",
        "you are" to "you're", "you have" to "you've", "you will" to "you'll",
        "we are" to "we're", "we have" to "we've", "we will" to "we'll",
        "they are" to "they're", "they have" to "they've", "they will" to "they'll",
        "he is" to "he's", "she is" to "she's", "it is" to "it's",
        "that is" to "that's", "there is" to "there's", "what is" to "what's",
        "who is" to "who's", "let us" to "let's", "is not" to "isn't",
        "are not" to "aren't", "was not" to "wasn't", "were not" to "weren't",
        "do not" to "don't", "does not" to "doesn't", "did not" to "didn't",
        "cannot" to "can't", "could not" to "couldn't", "should not" to "shouldn't",
        "would not" to "wouldn't", "will not" to "won't", "have not" to "haven't",
        "has not" to "hasn't", "had not" to "hadn't", "must not" to "mustn't"
    )

    private val informalToFormal = listOf(
        "kids" to "children", "stuff" to "material", "a lot of" to "many",
        "lots of" to "many", "get" to "obtain", "got" to "obtained",
        "big" to "substantial", "awesome" to "excellent", "cool" to "impressive",
        "thanks" to "thank you", "gonna" to "going to", "wanna" to "want to",
        "gotta" to "have to", "plus" to "in addition", "but" to "however",
        "yeah" to "yes", "no big deal" to "not a problem", "hi" to "hello",
        "bye" to "goodbye", "totally" to "entirely", "pretty much" to "generally",
        "a bit" to "slightly", "huge" to "considerable", "super" to "very",
        "guys" to "everyone", "nope" to "no", "ok" to "acceptable",
        "okay" to "acceptable", "info" to "information", "email" to "email",
        "dude" to "friend", "buddy" to "friend", "awesome" to "excellent",
        "huge" to "considerable", "cheap" to "inexpensive", "check" to "confirm"
    )

    private val formalToInformal = listOf(
        "therefore" to "so", "obtain" to "get", "assist" to "help",
        "commence" to "start", "additionally" to "also", "however" to "but",
        "nevertheless" to "still", "furthermore" to "also", "in addition" to "plus",
        "individuals" to "people", "purchase" to "buy", "request" to "ask for",
        "require" to "need", "sufficient" to "enough", "approximately" to "about",
        "attempt" to "try", "contact" to "reach out to", "inform" to "tell",
        "demonstrate" to "show", "initiate" to "start", "finalize" to "finish"
    )

    private val hedges = listOf(
        "i think that", "i think", "i believe that", "i believe", "i feel like",
        "it seems that", "it seems", "i guess that", "i guess", "maybe",
        "perhaps", "possibly", "probably", "sort of", "kind of", "more or less",
        "i was wondering if", "just wondering if", "in my opinion",
        "i would say that", "if you ask me"
    )

    private val conciseCuts = listOf(
        "in order to" to "to", "due to the fact that" to "because",
        "at this point in time" to "now", "in the event that" to "if",
        "for the purpose of" to "to", "with regard to" to "about",
        "in spite of the fact that" to "although", "a large number of" to "many",
        "the majority of" to "most", "has the ability to" to "can",
        "it is important to note that" to "", "please note that" to "",
        "needless to say" to "", "at the end of the day" to "",
        "i would like to" to "I'd like to", "i would love to" to "I'd love to",
        "on a daily basis" to "daily", "in the near future" to "soon",
        "the truth of the matter is" to "", "when all is said and done" to "",
        "in this day and age" to "today", "for the sake of" to "for"
    )

    private val empathySoftens = listOf(
        "you should" to "you might want to", "you must" to "you may want to",
        "you need to" to "you may want to", "you have to" to "you may want to",
        "i disagree" to "i see it differently", "this is wrong" to "this may not be right",
        "that's wrong" to "that may not be right", "you failed" to "it didn't work out this time",
        "stupid" to "not ideal", "no problem" to "no worries",
        "you cannot" to "you may not be able to", "you can't" to "you may not be able to"
    )

    fun rewrite(text: String, tone: Tone): String {
        var out = text
        when (tone) {
            Tone.FORMAL -> {
                for ((k, v) in informalToFormal) out = replacePhrase(out, k, v)
                for ((k, v) in contractionsToLong) out = replacePhrase(out, k, v)
                out = out.replace("!", ".")
            }
            Tone.FRIENDLY -> {
                for ((k, v) in formalToInformal) out = replacePhrase(out, k, v)
                for ((k, v) in longToContractions) out = replacePhrase(out, k, v)
            }
            Tone.CONFIDENT -> {
                for (h in hedges) out = replacePhrase(out, h, "")
                out = out.replace("!", ".")
            }
            Tone.CONCISE -> {
                for ((k, v) in conciseCuts) out = replacePhrase(out, k, v)
                for (h in listOf("basically", "actually", "literally", "obviously",
                    "clearly", "really", "very", "quite", "just")) {
                    out = replacePhrase(out, h, "")
                }
            }
            Tone.EMPATHETIC -> {
                for ((k, v) in empathySoftens) out = replacePhrase(out, k, v)
            }
        }
        return tidy(out)
    }

    /** Collapses whitespace left behind by deletions. */
    fun tidy(text: String): String {
        var out = text.replace(Regex("[ \t]{2,}"), " ")
        out = out.replace(Regex(" +([,.;:!?])"), "$1")
        out = out.replace(Regex("([,.;:!?]) +"), "$1 ")
        out = out.replace(Regex("(?m)^[ \t]+"), "")
        out = out.replace(Regex("[ \t]{2,}"), " ")
        return out.trim()
    }
}
