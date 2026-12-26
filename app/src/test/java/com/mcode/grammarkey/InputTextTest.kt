package com.mcode.grammarkey

import org.junit.Assert.assertEquals
import org.junit.Test

class InputTextTest {

    @Test
    fun emptyReplacementKeepsTheCursorAtTheDeletionPoint() {
        assertEquals(0, cursorOffsetAfterReplace(""))
    }

    @Test
    fun textReplacementPutsTheCursorAfterTheInsertedText() {
        assertEquals(5, cursorOffsetAfterReplace("hello"))
        assertEquals(1, cursorOffsetAfterReplace("a"))
        assertEquals(2, cursorOffsetAfterReplace(". "))
    }
}
