package com.gitalive.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.Font
import java.awt.image.BufferedImage

class ButtonOverflowTooltipTest {

    private val metrics = BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB)
        .createGraphics().getFontMetrics(Font("SansSerif", Font.PLAIN, 12))

    @Test
    fun detectsClippedTextUsingContentWidth() {
        val text = "Остановить принудительно"
        val textWidth = metrics.stringWidth(text)
        assertFalse(isButtonTextClipped(text, metrics, textWidth + 40, 8, 8))
        assertTrue(isButtonTextClipped(text, metrics, textWidth + 10, 8, 8))
        assertFalse(isButtonTextClipped(text, metrics, 16, 8, 8))
        assertFalse(isButtonTextClipped("", metrics, 10, 8, 8))
        assertFalse(isButtonTextClipped(null, metrics, 100, 8, 8))
    }
}
