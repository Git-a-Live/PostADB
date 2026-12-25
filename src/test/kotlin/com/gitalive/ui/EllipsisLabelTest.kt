package com.gitalive.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EllipsisLabelTest {

    @Test
    fun clipsToCurrentWidthAndRestoresTextWhenWidthGrows() {
        val fullText = "adb shell " + "a".repeat(90)
        val label = EllipsisLabel(fullText, maxPreferredChars = 20)

        // Construction must not throw while the JLabel superclass calls getText().
        label.setSize(80, 24)
        val narrow = label.text
        assertTrue(narrow.endsWith("\u2026"))

        label.setSize(1800, 24)
        val wide = label.text
        assertTrue(wide.length > narrow.length)
        assertFalse(wide.endsWith("\u2026"))

        label.setSize(80, 24)
        val narrowAgain = label.text
        assertTrue(narrowAgain.endsWith("\u2026"))
        assertTrue(narrowAgain.length < wide.length)
    }

    @Test
    fun flattensLineBreaksAndKeepsFullTextAsTooltip() {
        val raw = "pm list packages\n| grep tencent"
        val label = EllipsisLabel(raw, maxPreferredChars = 40)
        label.setSize(1800, 24)

        assertEquals("pm list packages | grep tencent", label.text)
        assertEquals(raw, label.toolTipText)
    }
}
