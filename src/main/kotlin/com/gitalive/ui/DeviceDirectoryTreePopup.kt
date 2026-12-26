package com.gitalive.ui

import com.gitalive.MyMessageBundle
import com.gitalive.domain.DeviceDirectoryListing
import com.gitalive.domain.DeviceDirectoryListingParser
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.popup.JBPopup
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.openapi.ui.popup.JBPopupListener
import com.intellij.openapi.ui.popup.LightweightWindowEvent
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.treeStructure.Tree
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.UIUtil
import java.awt.Component
import java.awt.Dimension
import java.awt.event.ActionEvent
import java.awt.event.KeyEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.AbstractAction
import javax.swing.JTree
import javax.swing.KeyStroke
import javax.swing.event.TreeExpansionEvent
import javax.swing.event.TreeWillExpandListener
import javax.swing.tree.DefaultMutableTreeNode
import javax.swing.tree.DefaultTreeCellRenderer
import javax.swing.tree.DefaultTreeModel
import javax.swing.tree.TreePath

/**
 * Popup tree picker for device directories. Children are loaded lazily through [loadChildren];
 * results arriving after the popup was closed are discarded.
 */
internal class DeviceDirectoryTreePopup(
    private val project: Project,
    private val loadChildren: (String, (DeviceDirectoryListing) -> Unit) -> Unit,
    private val cancelPendingLoads: () -> Unit,
    private val onPick: (String) -> Unit,
) {
    private class DirectoryNode(
        val remotePath: String?,
        val label: String,
        val isDirectory: Boolean,
    ) : DefaultMutableTreeNode(label) {
        var loading = false
        var loaded = false
        var loadSequence = 0L

        // Folders keep their expand handle even when empty or unreadable, matching Device Explorer.
        override fun isLeaf(): Boolean = !isDirectory
    }

    private val root = DirectoryNode(
        DeviceDirectoryListingParser.ROOT,
        DeviceDirectoryListingParser.ROOT,
        isDirectory = true
    )
    private val model = DefaultTreeModel(root)
    private val tree = Tree(model).apply {
        isRootVisible = true
        showsRootHandles = true
        cellRenderer = object : DefaultTreeCellRenderer() {
            override fun getTreeCellRendererComponent(
                tree: JTree,
                value: Any?,
                selected: Boolean,
                expanded: Boolean,
                leaf: Boolean,
                row: Int,
                hasFocus: Boolean,
            ): Component {
                super.getTreeCellRendererComponent(
                    tree, value, selected, expanded, leaf, row, hasFocus
                )
                val node = value as? DirectoryNode
                text = node?.label ?: value?.toString()
                if (selected) {
                    background = UIUtil.getTreeSelectionBackground(hasFocus)
                    foreground = UIUtil.getTreeSelectionForeground(hasFocus)
                } else {
                    // DefaultTreeCellRenderer paints backgroundNonSelectionColor (falling back to
                    // background); clear both so the popup background shows through uniform rows.
                    backgroundNonSelectionColor = null
                    background = null
                    if (node != null && !node.isDirectory) foreground = JBColor.GRAY
                }
                if (node != null && !node.isDirectory) {
                    icon = null
                }
                return this
            }
        }
    }
    private var popup: JBPopup? = null
    private var closed = false

    init {
        tree.addTreeWillExpandListener(object : TreeWillExpandListener {
            override fun treeWillExpand(event: TreeExpansionEvent) {
                val node = event.path.lastPathComponent as? DirectoryNode ?: return
                if (node.isDirectory && !node.loaded && !node.loading) {
                    requestChildren(node)
                }
            }

            override fun treeWillCollapse(event: TreeExpansionEvent) = Unit
        })
        tree.addTreeSelectionListener { event ->
            val node = event.path?.lastPathComponent as? DirectoryNode ?: return@addTreeSelectionListener
            val path = node.remotePath ?: return@addTreeSelectionListener
            if (node.isDirectory) onPick(path)
        }
        tree.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                if (e.clickCount == 2) confirmSelection()
            }
        })
        tree.inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "adbToolsConfirmDirectory")
        tree.actionMap.put("adbToolsConfirmDirectory", object : AbstractAction() {
            override fun actionPerformed(e: ActionEvent?) = confirmSelection()
        })
        tree.inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "adbToolsCancelDirectory")
        tree.actionMap.put("adbToolsCancelDirectory", object : AbstractAction() {
            override fun actionPerformed(e: ActionEvent?) {
                popup?.cancel()
            }
        })
    }

    fun showUnderneathOf(anchor: Component) {
        val scrollPane = JBScrollPane(tree).apply {
            preferredSize = Dimension(JBUI.scale(360), JBUI.scale(420))
            border = JBUI.Borders.empty()
        }
        val created = JBPopupFactory.getInstance()
            .createComponentPopupBuilder(scrollPane, tree)
            .setTitle(MyMessageBundle.message("adb.device.pushDirTreeTitle"))
            .setResizable(true)
            .setMovable(true)
            .setRequestFocus(true)
            .setCancelOnClickOutside(true)
            .setCancelKeyEnabled(true)
            .setDimensionServiceKey(project, "PostADB.deviceDirectoryTree", true)
            .setMinSize(Dimension(JBUI.scale(280), JBUI.scale(260)))
            .createPopup()
        created.addListener(object : JBPopupListener {
            override fun onClosed(event: LightweightWindowEvent) {
                closed = true
                cancelPendingLoads()
                if (popup === created) popup = null
            }
        })
        popup = created
        requestChildren(root)
        tree.expandPath(TreePath(root))
        created.showUnderneathOf(anchor)
    }

    fun cancel() {
        popup?.cancel()
    }

    private fun confirmSelection() {
        val node = tree.selectionPath?.lastPathComponent as? DirectoryNode ?: return
        val path = node.remotePath ?: return
        if (!node.isDirectory) return
        onPick(path)
        popup?.closeOk(null)
    }

    private fun requestChildren(node: DirectoryNode) {
        val path = node.remotePath ?: return
        node.loading = true
        val sequence = ++node.loadSequence
        replaceChildren(node, listOf(placeholder(MyMessageBundle.message("adb.device.pushDirLoading"))))
        loadChildren(path) { listing ->
            if (closed) return@loadChildren
            // Ignore a callback superseded by a newer load for the same node.
            if (node.loadSequence != sequence) return@loadChildren
            node.loading = false
            node.loaded = true
            val children = if (listing.error != null) {
                emptyList()
            } else {
                listing.directories.map { name ->
                    DirectoryNode(
                        DeviceDirectoryListingParser.childPath(path, name),
                        name,
                        isDirectory = true
                    )
                }
            }
            replaceChildren(node, children)
            tree.expandPath(TreePath(node.path))
        }
    }

    private fun replaceChildren(node: DirectoryNode, children: List<DirectoryNode>) {
        node.removeAllChildren()
        children.forEach { child ->
            if (child.isDirectory && child.childCount == 0) {
                child.add(placeholder(MyMessageBundle.message("adb.device.pushDirLoading")))
            }
            node.add(child)
        }
        model.nodeStructureChanged(node)
    }

    private fun placeholder(text: String): DirectoryNode =
        DirectoryNode(remotePath = null, label = text, isDirectory = false)
}
