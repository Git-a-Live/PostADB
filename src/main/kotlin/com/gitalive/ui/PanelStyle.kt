package com.gitalive.ui

import com.intellij.ui.JBColor
import com.intellij.util.ui.JBUI
import java.awt.Component
import java.awt.Font
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import javax.swing.JLabel
import javax.swing.border.TitledBorder

/**
 * Application-wide spacing constants and section styling for ADBToolsWithGUI panels.
 * Getters keep them responsive to IDE font/DPI scaling at runtime.
 */
object PanelStyle {
    /** Vertical gap between functional sections/blocks. */
    val SECTION_GAP: Int get() = JBUI.scale(16)

    /** Uniform inset between a TitledBorder and the section's content (all sides). */
    val SECTION_PADDING: Int get() = JBUI.scale(4)

    /** Gap between adjacent controls inside a section (button cells, field rows). */
    val CONTROL_GAP: Int get() = JBUI.scale(2)

    /** Gap between adjacent buttons in an action row. */
    val BUTTON_GAP: Int get() = JBUI.scale(6)

    /** Vertical gap between stacked rows/elements inside a section (e.g. field row to hint/status). */
    val ROW_GAP: Int get() = JBUI.scale(6)

    /** Gap between stacked sub-blocks inside a single section. */
    val BLOCK_GAP: Int get() = JBUI.scale(12)

    /**
     * Extra left inset for labels sitting at the left edge of a section row, compensating
     * PrimaryButton's painted outline inset so left text and right button visuals align.
     */
    val LABEL_ALIGN_INSET: Int get() = PrimaryButton.outlineInsetPx()

    /** Creates a left-edge row label aligned visually with PrimaryButton's painted outline. */
    fun leftLabel(text: String): JLabel =
        JLabel(text).apply {
            border = JBUI.Borders.emptyLeft(LABEL_ALIGN_INSET)
        }

    /**
     * Section border frame with a larger bold title and higher-contrast label color
     * so block headings stay legible on the dark IDE theme. The title is painted centered
     * horizontally on the top border line.
     */
    fun sectionBorder(title: String): TitledBorder =
        CenteredTitledBorder(title).apply {
            val base = JBUI.Fonts.label()
            titleFont = base.deriveFont(Font.BOLD, base.size2D + 1f)
            titleColor = JBColor.namedColor("Label.foreground", 0x303030, 0xD5D8DC)
        }
}

/**
 * TitledBorder variant that draws the title horizontally centered along the top edge.
 * Insets stay inherited from TitledBorder, so section content geometry is unchanged.
 */
private class CenteredTitledBorder(title: String) : TitledBorder(title) {

    override fun paintBorder(c: Component, g: Graphics, x: Int, y: Int, width: Int, height: Int) {
        val g2 = g.create() as Graphics2D
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            val font = getFont(c)
            val fm = g2.getFontMetrics(font)
            val text = title ?: ""
            val textH = fm.height
            val lineY = y + textH / 2

            // Frame rectangle
            g2.color = JBColor.border()
            g2.drawRect(x, lineY, width - 1, y + height - 1 - lineY)

            if (text.isNotEmpty()) {
                val textW = fm.stringWidth(text)
                val tx = x + (width - textW) / 2
                val gap = JBUI.scale(6)
                // Clear the border line behind the centered title, then draw the title.
                g2.color = c.background
                g2.fillRect(tx - gap, y, textW + gap * 2, textH)
                g2.font = font
                g2.color = titleColor ?: c.foreground
                val baseline = lineY + (fm.ascent - fm.descent) / 2
                g2.drawString(text, tx, baseline)
            }
        } finally {
            g2.dispose()
        }
    }
}
