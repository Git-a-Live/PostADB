package com.gitalive.ui

import com.intellij.ui.TextFieldWithHistoryWithBrowseButton
import com.intellij.util.ui.UIUtil
import java.awt.datatransfer.DataFlavor
import java.io.File
import javax.swing.TransferHandler
import javax.swing.TransferHandler.TransferSupport

/**
 * Shared drag-and-drop support for local file path fields. Dropping a file writes its absolute
 * path into the field; [accept] filters candidates only when the drop completes.
 */
internal fun TextFieldWithHistoryWithBrowseButton.installLocalFileDrop(accept: (File) -> Boolean) {
    fun droppedFiles(support: TransferSupport): List<File>? {
        if (!support.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) return null
        return runCatching {
            support.transferable.getTransferData(DataFlavor.javaFileListFlavor) as? List<*>
        }.getOrNull()?.filterIsInstance<File>()
    }

    val textEditor = childComponent.textEditor
    val handler = object : TransferHandler() {
        // Only check the flavor here: some platforms refuse to materialize the file list
        // during drag-over. Validation happens strictly in importData.
        override fun canImport(support: TransferSupport): Boolean =
            support.isDataFlavorSupported(DataFlavor.javaFileListFlavor)

        override fun importData(support: TransferSupport): Boolean {
            val file = droppedFiles(support)?.firstOrNull(accept) ?: return false
            val path = file.absolutePath
            UIUtil.invokeLaterIfNeeded {
                text = path
                textEditor.caretPosition = path.length
            }
            return true
        }
    }
    // Attach to the inner text field and the surrounding composite so drops land anywhere on the control.
    textEditor.transferHandler = handler
    transferHandler = handler
}
