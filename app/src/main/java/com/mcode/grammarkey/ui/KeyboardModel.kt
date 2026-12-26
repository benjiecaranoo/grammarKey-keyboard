package com.mcode.grammarkey.ui

enum class KeyType { CHAR, SHIFT, BACKSPACE, SPACE, ENTER, SYMBOLS, LETTERS }

data class KeyDef(
    val label: String,
    val type: KeyType,
    val output: String = "",
    val weight: Float = 1f,
    val accent: Boolean = false
)

enum class ShiftState { OFF, ON, LOCKED }
enum class KeyboardPage { LETTERS, SYMBOLS }

object KeyboardModel {

    private fun ch(c: Char, w: Float = 1f) = KeyDef(c.toString(), KeyType.CHAR, c.toString(), w)

    /** Optional row of digits, shown when the user turns it on. */
    val DIGITS: List<List<KeyDef>> = listOf(
        listOf(
            ch('1'), ch('2'), ch('3'), ch('4'), ch('5'),
            ch('6'), ch('7'), ch('8'), ch('9'), ch('0')
        )
    )

    val LETTERS: List<List<KeyDef>> = listOf(
        listOf(ch('q'), ch('w'), ch('e'), ch('r'), ch('t'), ch('y'), ch('u'), ch('i'), ch('o'), ch('p')),
        listOf(ch('a'), ch('s'), ch('d'), ch('f'), ch('g'), ch('h'), ch('j'), ch('k'), ch('l')),
        listOf(
            KeyDef("SHIFT", KeyType.SHIFT, weight = 1.45f),
            ch('z'), ch('x'), ch('c'), ch('v'), ch('b'), ch('n'), ch('m'),
            KeyDef("BACK", KeyType.BACKSPACE, weight = 1.45f)
        ),
        listOf(
            KeyDef("?123", KeyType.SYMBOLS, weight = 1.35f),
            KeyDef(",", KeyType.CHAR, ",", 0.6f),
            KeyDef("", KeyType.SPACE, " ", 4.8f),
            KeyDef(".", KeyType.CHAR, ".", 0.6f),
            KeyDef("ENTER", KeyType.ENTER, weight = 1.75f, accent = true)
        )
    )

    val SYMBOLS: List<List<KeyDef>> = listOf(
        listOf(
            ch('1'), ch('2'), ch('3'), ch('4'), ch('5'),
            ch('6'), ch('7'), ch('8'), ch('9'), ch('0')
        ),
        listOf(
            ch('@'), ch('#'), ch('\$'), ch('%'), ch('&'),
            ch('*'), ch('-'), ch('_'), ch('('), ch(')')
        ),
        listOf(
            KeyDef("ABC", KeyType.LETTERS, weight = 1.45f),
            ch('!'), ch('?'), ch(','), ch('.'), ch('\''), ch('"'), ch(':'), ch(';'),
            KeyDef("BACK", KeyType.BACKSPACE, weight = 1.45f)
        ),
        listOf(
            KeyDef("?123", KeyType.SYMBOLS, weight = 1.35f),
            KeyDef(",", KeyType.CHAR, ",", 0.6f),
            KeyDef("", KeyType.SPACE, " ", 4.8f),
            KeyDef("/", KeyType.CHAR, "/", 0.6f),
            KeyDef("ENTER", KeyType.ENTER, weight = 1.75f, accent = true)
        )
    )

    /**
     * Long-press variants for the accented characters a full keyboard should offer.
     */
    val ACCENTS: Map<Char, String> = mapOf(
        'a' to "àáâãäå",
        'c' to "çćĉ",
        'd' to "ďđ",
        'e' to "èéêëēė",
        'g' to "ğĝ",
        'h' to "ĥ",
        'i' to "ìíîïĩī",
        'j' to "ĵ",
        'k' to "ķ",
        'l' to "ĺļł",
        'n' to "ñńņ",
        'o' to "òóôõöø",
        'r' to "ŕř",
        's' to "śšş",
        't' to "ťţ",
        'u' to "ùúûüũū",
        'w' to "ŵ",
        'y' to "ýÿŷ",
        'z' to "źżž"
    )
}
