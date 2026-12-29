package com.gitalive.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.Dimension
import java.awt.image.BufferedImage
import kotlin.math.abs

class RowActionButtonsTest {

    @Test
    fun addAndRemoveButtonsShareFixedSquareSize() {
        val buttons = RowActionButtons("add", "remove", side = 28, onAdd = {}, onRemove = {})

        assertEquals(Dimension(28, 28), buttons.addButton.preferredSize)
        assertEquals(Dimension(28, 28), buttons.removeButton.preferredSize)
        assertEquals(buttons.addButton.minimumSize, buttons.removeButton.minimumSize)
        assertEquals(buttons.addButton.maximumSize, buttons.removeButton.maximumSize)

        // Returned sizes are independent copies, so layout code mutating one cannot shrink the pair.
        val mutated = buttons.addButton.preferredSize
        mutated.width = 99
        assertEquals(28, buttons.removeButton.preferredSize.width)
        assertEquals(28, buttons.addButton.preferredSize.width)
    }

    @Test
    fun removableToggleGatesRemoveButtonOnly() {
        var added = 0
        var removed = 0
        val buttons = RowActionButtons(
            "add", "remove", side = 28,
            onAdd = { added++ },
            onRemove = { removed++ }
        )

        assertTrue(buttons.addButton.isEnabled)
        assertFalse(buttons.removeButton.isEnabled)

        buttons.addButton.doClick(0)
        buttons.removeButton.doClick(0)
        assertEquals(1, added)
        assertEquals(0, removed)

        buttons.setRemovable(true)
        buttons.removeButton.doClick(0)
        assertEquals(1, removed)

        buttons.setRemovable(false)
        buttons.removeButton.doClick(0)
        assertEquals(1, removed)
    }

    @Test
    fun plusAndMinusSymbolsAreCentredIdentically() {
        for (side in listOf(28, 35)) {
            val buttons = RowActionButtons("add", "remove", side = side, onAdd = {}, onRemove = {})
            val plusCenter = symbolCenter(buttons.addButton, side)
            val minusCenter = symbolCenter(buttons.removeButton, side)
            val half = side / 2f

            assertTrue("ADD symbol is not centred for side=$side: $plusCenter", abs(plusCenter.first - half) <= 0.75f)
            assertTrue("ADD symbol is not centred for side=$side: $plusCenter", abs(plusCenter.second - half) <= 0.75f)
            assertTrue("REMOVE symbol is not centred for side=$side: $minusCenter", abs(minusCenter.first - half) <= 0.75f)
            assertTrue("REMOVE symbol is not centred for side=$side: $minusCenter", abs(minusCenter.second - half) <= 0.75f)
            assertEquals(plusCenter.first, minusCenter.first, 0.5f)
            assertEquals(plusCenter.second, minusCenter.second, 0.5f)
        }
    }

    private fun symbolCenter(button: RowActionButton, side: Int): Pair<Float, Float> {
        val image = BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB)
        val g = image.createGraphics()
        try {
            button.setSize(side, side)
            button.paint(g)
        } finally {
            g.dispose()
        }
        var sumX = 0f
        var sumY = 0f
        var weight = 0f
        for (y in 3 until side - 3) {
            for (x in 3 until side - 3) {
                val rgb = image.getRGB(x, y)
                val brightness = (((rgb shr 16) and 0xFF) + ((rgb shr 8) and 0xFF) + (rgb and 0xFF)) / 3
                if (brightness > 120) {
                    val pixelWeight = (brightness - 120).toFloat()
                    sumX += x * pixelWeight
                    sumY += y * pixelWeight
                    weight += pixelWeight
                }
            }
        }
        assertTrue("No symbol pixels painted for $button", weight > 0f)
        return (sumX / weight) to (sumY / weight)
    }
}
