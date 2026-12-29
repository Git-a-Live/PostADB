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
}
