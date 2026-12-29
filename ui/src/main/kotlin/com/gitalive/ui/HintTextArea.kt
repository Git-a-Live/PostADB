package com.gitalive.ui

import java.awt.FontMetrics
import java.awt.Graphics
import java.awt.Graphics2D
import javax.swing.JTextArea
import javax.swing.UIManager

/**
 * Multi-line input area that paints [hintText] while empty, wrapped to the current width.
 */
internal class HintTextArea(rows: Int, columns: Int) : JTextArea(rows, columns) {

    var hintText: String? = null

    override fun paintComponent(g: Graphics) {
        super.paintComponent(g)
        val hint = hintText
        if (text.isNotEmpty() || hint.isNullOrEmpty()) return
        val left = insets.left + margin.left
        val availableWidth = width - insets.left - insets.right - margin.left - margin.right
        if (availableWidth <= 0) return
        val g2 = g.create() as Graphics2D
        try {
            g2.color = UIManager.getColor("Label.disabledForeground") ?: foreground
            g2.font = font
            val metrics = g2.fontMetrics
            var y = insets.top + margin.top + metrics.ascent
            for (line in wrapHintText(hint, metrics, availableWidth)) {
                g2.drawString(line, left, y)
                y += metrics.height
            }
        } finally {
            g2.dispose()
        }
    }
}

private fun wrapHintText(text: String, metrics: FontMetrics, maxWidth: Int): List<String> {
    val lines = mutableListOf<String>()
    val line = StringBuilder()
    for (ch in text) {
        if (ch == '\n') {
            lines += line.toString()
            line.setLength(0)
            continue
        }
        line.append(ch)
        if (line.length > 1 && metrics.stringWidth(line.toString()) > maxWidth) {
            val overflow = line.last()
            line.setLength(line.length - 1)
            lines += line.toString().trimEnd()
            line.setLength(0)
            if (!overflow.isWhitespace()) line.append(overflow)
        }
    }
    if (line.isNotEmpty()) lines += line.toString()
    return lines
}
