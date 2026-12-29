package com.gitalive.ui

import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBPanel
import com.intellij.util.ui.JBUI
import java.awt.Dimension
import java.awt.GridBagLayout
import java.awt.LayoutManager
import java.awt.Rectangle
import javax.swing.BorderFactory
import javax.swing.JComponent
import javax.swing.Scrollable
import javax.swing.SwingConstants

/**
 * GridBag content panel that stretches to the scroll viewport width while keeping its
 * preferred height, enabling vertical scrolling when the tool window is too short.
 */
class ScrollableContentPanel(layout: LayoutManager = GridBagLayout()) :
    JBPanel<ScrollableContentPanel>(layout), Scrollable {

    override fun getPreferredScrollableViewportSize(): Dimension = preferredSize

    override fun getScrollableUnitIncrement(visibleRect: Rectangle, orientation: Int, direction: Int): Int =
        JBUI.scale(16)

    override fun getScrollableBlockIncrement(visibleRect: Rectangle, orientation: Int, direction: Int): Int =
        if (orientation == SwingConstants.VERTICAL) visibleRect.height else visibleRect.width

    override fun getScrollableTracksViewportWidth(): Boolean = true

    override fun getScrollableTracksViewportHeight(): Boolean = false
}

/** Wraps panel content in a borderless vertical scroll pane consistent with all tool window tabs. */
fun createVerticalScroll(content: JComponent): JBScrollPane {
    val scroll = JBScrollPane(content)
    // Plain EmptyBorder (not a UIResource) so LAF updates cannot restore the default 5/8 scroll pane border.
    scroll.border = BorderFactory.createEmptyBorder()
    scroll.verticalScrollBar.unitIncrement = JBUI.scale(16)
    return scroll
}
