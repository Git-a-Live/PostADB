package com.gitalive.ui

import com.intellij.ide.ui.laf.darcula.DarculaUIUtil
import com.intellij.ui.JBColor
import com.intellij.util.ui.JBUI
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Cursor
import java.awt.Dimension
import java.awt.Font
import java.awt.FontMetrics
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.GridBagConstraints
import java.awt.GridBagLayout
import java.awt.RenderingHints
import java.awt.geom.Line2D
import javax.swing.JComboBox
import javax.swing.JComponent
import javax.swing.JList
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.JButton
import javax.swing.JPanel
import javax.swing.UIManager
import javax.swing.border.EmptyBorder
import javax.swing.Icon
import javax.swing.SwingConstants

// AccentButton colors (Cancel-style: dark bg, gray border)
private val ACCENT_BG = JBColor(Color(0x3C3F41), Color(0x3C3F41))
private val ACCENT_HOVER = JBColor(Color(0x4C5052), Color(0x4C5052))
private val ACCENT_PRESSED = JBColor(Color(0x2D5F8A), Color(0x2D5F8A))
private val ACCENT_BORDER = JBColor(Color(0x6B6B6B), Color(0x6B6B6B))
private val ACCENT_TEXT = JBColor(Color(0xDFE1E5), Color(0xDFE1E5))
private val ACCENT_DISABLED_TEXT = JBColor(Color(0x7F838A), Color(0x7F838A))

// PrimaryButton colors (OK-style: blue fill, blue border)
private val PRIMARY_BG = JBColor(Color(0x3574F0), Color(0x3574F0))
private val PRIMARY_HOVER = JBColor(Color(0x458AF5), Color(0x458AF5))
private val PRIMARY_PRESSED = JBColor(Color(0x2560D0), Color(0x2560D0))
private val PRIMARY_BORDER = JBColor(Color(0x5D9FFF), Color(0x5D9FFF))
private val PRIMARY_TEXT = Color.WHITE

// DangerButton colors (destructive actions: red fill, red border)
private val DANGER_BG = JBColor(Color(0xC94F4F), Color(0xC94F4F))
private val DANGER_HOVER = JBColor(Color(0xD86262), Color(0xD86262))
private val DANGER_PRESSED = JBColor(Color(0xA84040), Color(0xA84040))
private val DANGER_BORDER = JBColor(Color(0xE37E7E), Color(0xE37E7E))

private const val RADIUS = 6

/** Returns true when [text] exceeds the button's current content width. */
internal fun isButtonTextClipped(
    text: String?,
    fontMetrics: FontMetrics,
    width: Int,
    leftInset: Int,
    rightInset: Int
): Boolean {
    if (text.isNullOrEmpty()) return false
    val available = width - leftInset - rightInset
    return available > 0 && fontMetrics.stringWidth(text) > available
}

/** Sizes the button to fit its label at the given height, optionally capping width to [maxChars] characters. */
fun JButton.applyWrapContentSize(height: Int, maxChars: Int? = null) {
    val metrics = getFontMetrics(font)
    val padding = JBUI.scale(20)
    val maxWidth = maxChars?.let { metrics.charWidth('W') * it + padding } ?: Int.MAX_VALUE
    val width = minOf(metrics.stringWidth(text) + padding, maxWidth)
    preferredSize = Dimension(width, height)
    minimumSize = Dimension(width, height)
}

/** Sizes a combo box to wrap its widest item (measured through its renderer), so labels are never clipped. */
fun <T> JComboBox<T>.applyWrapContentWidth(): JComboBox<T> = apply {
    val comboModel = model
    val probe = JList<T>()
    probe.font = font
    val cellRenderer = renderer
    val widths = (0 until comboModel.size).map { index ->
        val item = comboModel.getElementAt(index)
        val component = cellRenderer?.getListCellRendererComponent(probe, item, index, false, false)
        val insets = if (component is JComponent) component.insets else java.awt.Insets(0, 0, 0, 0)
        val width = component?.preferredSize?.width ?: getFontMetrics(font).stringWidth(item?.toString().orEmpty())
        width + insets.left + insets.right
    }
    val itemWidth = widths.maxOrNull() ?: 0
    val index = selectedIndex
    val currentWidth = if (index >= 0) widths.getOrElse(index) { 0 } else 0
    val chromeWidth = (preferredSize.width - currentWidth).coerceAtLeast(0)
    val width = itemWidth + chromeWidth
    preferredSize = Dimension(width, preferredSize.height)
    minimumSize = Dimension(width, minimumSize.height)
    maximumSize = Dimension(width, preferredSize.height)
}

/** Shows the full button label on hover only when the current width clips it. */
fun JButton.installOverflowTooltip() {
    addMouseListener(object : MouseAdapter() {
        override fun mouseEntered(e: MouseEvent) {
            val value = text
            val insets = insets
            val clipped = value != null &&
                isButtonTextClipped(value, getFontMetrics(font), width, insets.left, insets.right)
            if (clipped) {
                toolTipText = value
            } else if (toolTipText == value) {
                toolTipText = null
            }
        }
    })
}

/**
 * Dark button with gray border, matching IntelliJ dialog Cancel style.
 * Used for remote control keys, device commands, quick links, etc.
 */
class AccentButton(text: String) : JButton(text) {
    init {
        foreground = ACCENT_TEXT
        isContentAreaFilled = false
        isFocusPainted = false
        isBorderPainted = false
        border = EmptyBorder(2, 8, 2, 8)
        cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        background = ACCENT_BG
        installOverflowTooltip()
        addMouseListener(object : MouseAdapter() {
            override fun mousePressed(e: MouseEvent) { background = ACCENT_PRESSED; repaint() }
            override fun mouseReleased(e: MouseEvent) { background = if (contains(e.point)) ACCENT_HOVER else ACCENT_BG; repaint() }
            override fun mouseEntered(e: MouseEvent) { background = ACCENT_HOVER; repaint() }
            override fun mouseExited(e: MouseEvent) { background = ACCENT_BG; repaint() }
        })
    }

    override fun paintComponent(g: Graphics) {
        val g2 = g.create() as Graphics2D
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g2.color = background
        g2.fillRoundRect(0, 0, width - 1, height - 1, RADIUS, RADIUS)
        g2.color = ACCENT_BORDER
        g2.drawRoundRect(0, 0, width - 1, height - 1, RADIUS, RADIUS)
        g2.dispose()
        super.paintComponent(g)
    }
}

enum class RowActionSymbol { ADD, REMOVE }

/**
 * Square add/remove button shared by editable row lists (Intent extras, deeplink query,
 * Monkey options, Content binds). Both symbols are painted as centred strokes with identical
 * arm length and stroke weight, so "+" and "−" stay aligned independently of LAF font metrics,
 * disabled text colours or UI scale, and the component always reports a fixed square size.
 */
class RowActionButton(
    private val symbol: RowActionSymbol,
    tooltip: String,
    private val side: Int,
) : JButton() {
    private var hovered = false
    private var armed = false

    init {
        toolTipText = tooltip
        isContentAreaFilled = false
        isFocusPainted = false
        isBorderPainted = false
        isOpaque = false
        border = JBUI.Borders.empty()
        cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        addMouseListener(object : MouseAdapter() {
            override fun mouseEntered(e: MouseEvent) {
                if (isEnabled) {
                    hovered = true
                    repaint()
                }
            }

            override fun mouseExited(e: MouseEvent) {
                hovered = false
                armed = false
                repaint()
            }

            override fun mousePressed(e: MouseEvent) {
                if (isEnabled) {
                    armed = true
                    repaint()
                }
            }

            override fun mouseReleased(e: MouseEvent) {
                armed = false
                hovered = isEnabled && contains(e.point)
                repaint()
            }
        })
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        if (!enabled) {
            hovered = false
            armed = false
        }
        repaint()
    }

    override fun getPreferredSize(): Dimension = Dimension(side, side)

    override fun getMinimumSize(): Dimension = Dimension(side, side)

    override fun getMaximumSize(): Dimension = Dimension(side, side)

    override fun paintComponent(g: Graphics) {
        val g2 = g.create() as Graphics2D
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g2.color = when {
                !isEnabled -> ACCENT_BG
                armed -> ACCENT_PRESSED
                hovered -> ACCENT_HOVER
                else -> ACCENT_BG
            }
            g2.fillRoundRect(0, 0, width - 1, height - 1, RADIUS, RADIUS)
            g2.color = ACCENT_BORDER
            g2.drawRoundRect(0, 0, width - 1, height - 1, RADIUS, RADIUS)

            val arm = (minOf(width, height) * 0.14f).coerceAtLeast(2f)
            val centerX = width / 2f
            val centerY = height / 2f
            g2.color = if (isEnabled) ACCENT_TEXT else ACCENT_DISABLED_TEXT
            g2.stroke = BasicStroke(
                JBUI.scale(3) / 2f,
                BasicStroke.CAP_ROUND,
                BasicStroke.JOIN_ROUND
            )
            g2.draw(Line2D.Float(centerX - arm, centerY, centerX + arm, centerY))
            if (symbol == RowActionSymbol.ADD) {
                g2.draw(Line2D.Float(centerX, centerY - arm, centerX, centerY + arm))
            }
        } finally {
            g2.dispose()
        }
    }
}

/**
 * Enforced style for the "+" / "−" buttons under editable row lists: identical square
 * size, fixed gap and a shared enable state for the remove button.
 */
class RowActionButtons(
    addTooltip: String,
    removeTooltip: String,
    side: Int,
    onAdd: () -> Unit,
    onRemove: () -> Unit,
) {
    val addButton: RowActionButton = RowActionButton(RowActionSymbol.ADD, addTooltip, side).apply {
        addActionListener { onAdd() }
    }
    val removeButton: RowActionButton = RowActionButton(RowActionSymbol.REMOVE, removeTooltip, side).apply {
        addActionListener { onRemove() }
        isEnabled = false
    }
    val panel: JPanel = JPanel(GridBagLayout()).apply {
        isOpaque = false
        add(addButton, GridBagConstraints().apply {
            gridx = 0; gridy = 0
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.insetsRight(PanelStyle.BUTTON_GAP)
        })
        add(removeButton, GridBagConstraints().apply {
            gridx = 1; gridy = 0
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.emptyInsets()
        })
    }

    fun setRemovable(removable: Boolean) {
        removeButton.isEnabled = removable
    }

    companion object {
        /** Square side matching the control's visible height between its border insets. */
        fun sideFor(control: JComponent): Int {
            val controlHeight = control.preferredSize.height
            val fieldVisualInset = control.insets.left.coerceAtLeast(0)
            return (controlHeight - 2 * fieldVisualInset).coerceAtLeast(JBUI.scale(16))
        }
    }
}

/**
 * Blue filled button with blue border, bold text.
 * Used adjacent to input fields. Matches ComboBox height exactly.
 */
open class PrimaryButton(text: String, icon: Icon? = null) : JButton(text, icon) {
    protected open val normalBackground: Color get() = PRIMARY_BG
    protected open val hoverBackground: Color get() = PRIMARY_HOVER
    protected open val pressedBackground: Color get() = PRIMARY_PRESSED
    protected open val outlineColor: Color get() = PRIMARY_BORDER

    init {
        foreground = PRIMARY_TEXT
        font = font.deriveFont(Font.BOLD)
        isContentAreaFilled = false
        isFocusPainted = false
        isBorderPainted = false
        cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        background = normalBackground
        verticalTextPosition = SwingConstants.CENTER
        horizontalTextPosition = SwingConstants.RIGHT
        iconTextGap = JBUI.scale(6)
        installOverflowTooltip()
        addMouseListener(object : MouseAdapter() {
            override fun mousePressed(e: MouseEvent) { background = pressedBackground; repaint() }
            override fun mouseReleased(e: MouseEvent) { background = if (contains(e.point)) hoverBackground else normalBackground; repaint() }
            override fun mouseEntered(e: MouseEvent) { background = hoverBackground; repaint() }
            override fun mouseExited(e: MouseEvent) { background = normalBackground; repaint() }
        })
    }

    companion object {
        /**
         * Visual inset of the painted outline from component bounds (unselected baseline).
         * Shared with layouts that align adjacent labels to the button's visible edge.
         */
        fun outlineInsetPx(): Int =
            (JBUI.scale(3) - DarculaUIUtil.LW.get() / 2).coerceAtLeast(0)

        /** Height matching Darcula ComboBox/TextField controls: minimumSize.height + 3px inset on both sides. */
        fun controlHeight(): Int =
            JBUI.CurrentTheme.ComboBox.minimumSize().height + JBUI.scale(6)
    }

    // Darcula border insets are 3; the unselected stroke is centred, so its outer edge is 3 - LW/2 from the component bounds.
    private fun outlineInset(): Int = outlineInsetPx()

    override fun updateUI() {
        super.updateUI()
        val inset = outlineInset()
        border = EmptyBorder(inset, JBUI.scale(10), inset, JBUI.scale(10))
    }

    /** For a button with an icon this returns the icon plus gap; otherwise it falls back to the label width. */
    private fun buttonWidth(): Int {
        val ic = icon
        val labelWidth = getFontMetrics(font).stringWidth(text)
        if (ic == null) return labelWidth + JBUI.scale(24)
        return ic.iconWidth + iconTextGap + labelWidth + JBUI.scale(24)
    }

    override fun getPreferredSize(): Dimension = Dimension(buttonWidth(), controlHeight())

    override fun getMinimumSize(): Dimension = Dimension(buttonWidth(), controlHeight())

    // Keep the intrinsic width: layouts such as BoxLayout stretch children up to their maximum
    // width, which would make content-sized buttons such as Reboot/Shut Down span the whole row.
    override fun getMaximumSize(): Dimension = Dimension(buttonWidth(), controlHeight())

    override fun paintComponent(g: Graphics) {
        val inset = outlineInset()
        val g2 = g.create() as Graphics2D
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g2.color = background
        g2.fillRoundRect(inset, inset, width - 1 - inset * 2, height - 1 - inset * 2, RADIUS, RADIUS)
        g2.color = outlineColor
        g2.drawRoundRect(inset, inset, width - 1 - inset * 2, height - 1 - inset * 2, RADIUS, RADIUS)
        g2.dispose()
        if (icon == null) {
            super.paintComponent(g)
            return
        }
        // Paint icon + label centred by their combined visual box; BasicButtonUI anchors the label on
        // the font baseline, which sits low for CJK glyphs such as Reboot/Shut Down.
        paintContentCentered(g)
    }

    private fun paintContentCentered(g: Graphics) {
        val ic = icon ?: return
        val fm = getFontMetrics(font)
        val label = text.orEmpty()
        val labelWidth = fm.stringWidth(label)
        val iconWidth = ic.iconWidth
        val totalWidth = iconWidth + iconTextGap + labelWidth
        val contentLeft = outlineInset() + (width - outlineInset() * 2 - totalWidth) / 2
        ic.paintIcon(this, g, contentLeft, (height - ic.iconHeight) / 2)
        val g2 = g.create() as Graphics2D
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        // Icon-bearing buttons paint their label manually; disabled state uses the same
        // Button.disabledText colour as plain buttons (e.g. the ADB Disconnect button).
        g2.color = if (isEnabled) foreground else UIManager.getColor("Button.disabledText")
        g2.font = font
        val textX = contentLeft + iconWidth + iconTextGap
        val textY = (height - fm.height) / 2 + fm.ascent
        g2.drawString(label, textX, textY)
        g2.dispose()
    }
}

/**
 * Red filled button for destructive actions, matching PrimaryButton geometry and control height.
 */
class DangerButton(text: String, icon: Icon? = null) : PrimaryButton(text, icon) {
    override val normalBackground: Color get() = DANGER_BG
    override val hoverBackground: Color get() = DANGER_HOVER
    override val pressedBackground: Color get() = DANGER_PRESSED
    override val outlineColor: Color get() = DANGER_BORDER
}
