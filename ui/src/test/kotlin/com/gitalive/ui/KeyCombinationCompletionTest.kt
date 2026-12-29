package com.gitalive.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class KeyCombinationCompletionTest {

    @Test
    fun replacesTrailingTokenWhenAppendingKeyCode() {
        assertEquals("KEYCODE_A" to 9, replaceTrailingKeyToken("KEY", 3, "KEYCODE_A"))
        assertEquals(
            "KEYCODE_CTRL_LEFT KEYCODE_A" to 27,
            replaceTrailingKeyToken("KEYCODE_CTRL_LEFT A", 19, "KEYCODE_A")
        )
        assertEquals(
            "KEYCODE_CTRL_LEFT KEYCODE_A" to 27,
            replaceTrailingKeyToken("KEYCODE_CTRL_LEFT ", 18, "KEYCODE_A")
        )
    }

    @Test
    fun replacesTokenInTheMiddleOfKeySequence() {
        assertEquals(
            "KEYCODE_CTRL_LEFT KEYCODE_A KEYCODE_B" to 27,
            replaceTrailingKeyToken("KEYCODE_CTRL_LEFT A KEYCODE_B", 19, "KEYCODE_A")
        )
    }

    @Test
    fun trailingTokenStartTreatsAnyWhitespaceAsSeparator() {
        assertEquals(0, trailingKeyTokenStart("KEY", 3))
        assertEquals(10, trailingKeyTokenStart("KEYCODE_A KEY", 13))
        assertEquals(10, trailingKeyTokenStart("KEYCODE_A\tKEY", 13))
        assertEquals(0, trailingKeyTokenStart("KEYCODE_A\tKEY", 2))
        assertEquals("KEYCODE_A\tKEYCODE_B" to 19, replaceTrailingKeyToken("KEYCODE_A\tKEY", 13, "KEYCODE_B"))
    }

    @Test
    fun combinationQueryUsesTokenBeforeCaretForAnyWhitespace() {
        assertEquals("KEY", keyCombinationQuery("KEY", 3))
        assertEquals("KEYCODE_A", keyCombinationQuery("KEYCODE_A KEYCODE_B", 9))
        assertEquals("KEYCODE_A", keyCombinationQuery("KEYCODE_AB", 9))
        assertEquals("KE", keyCombinationQuery("KEYCODE_A\tKE", 12))
        assertEquals("", keyCombinationQuery("KEYCODE_A ", 10))
        assertEquals("KEY", keyCombinationQuery("AB KEY", 6))
    }
}
