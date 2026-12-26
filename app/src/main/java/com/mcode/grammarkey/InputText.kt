package com.mcode.grammarkey

/**
 * Where the cursor should land after the current selection is replaced with
 * [text].
 *
 * Android reads newCursorPosition relative to the inserted text: a positive
 * value is an offset from the start of the inserted text, a non-positive one
 * from its end. For an empty replacement the offset has to be 0 - passing 1
 * leaves the cursor one character to the right of the deleted one, so every
 * second backspace swallows the wrong character when deleting mid-word.
 */
internal fun cursorOffsetAfterReplace(text: String): Int = if (text.isEmpty()) 0 else text.length
