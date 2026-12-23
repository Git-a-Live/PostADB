package com.gitalive.ui

import com.gitalive.MyMessageBundle
import com.gitalive.model.KeyCodes
import com.gitalive.ui.view.RemoteView
import com.intellij.codeInsight.completion.CompletionResultSet
import com.intellij.codeInsight.completion.PlainPrefixMatcher
import com.intellij.codeInsight.lookup.LookupElementBuilder
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.ui.components.JBTextField
import com.intellij.ui.components.JBPanel
import com.intellij.util.TextFieldCompletionProvider
import com.intellij.util.textCompletion.TextFieldWithCompletion
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.GridBagConstraints
import java.awt.GridBagLayout
import java.awt.Insets
import javax.swing.DefaultComboBoxModel
import javax.swing.JPanel
import javax.swing.plaf.basic.BasicComboBoxEditor

/**
 * Remote control view: common key events with manual key event and text sending.
 */
class RemoteControlPanel(private val project: Project) : JBPanel<JBPanel<*>>(BorderLayout()), RemoteView {

    override var onKeyClick: ((Int) -> Unit)? = null
    override var onManualKeySend: ((String) -> Unit)? = null
    override var onTextSend: ((String) -> Unit)? = null
    override var onKeyCompletionQuery: ((String) -> List<String>)? = null

    private val content = ScrollableContentPanel()
    private val inputCombo = ComboBox<String>(DefaultComboBoxModel())
    private val keyField = TextFieldWithCompletion(
        project,
        object : TextFieldCompletionProvider(true) {
            override fun addCompletionVariants(
                text: String, offset: Int, prefix: String, result: CompletionResultSet
            ) {
                val query = text.trim()
                val allMatcher = result.withPrefixMatcher(PlainPrefixMatcher(""))
                onKeyCompletionQuery?.invoke(query).orEmpty()
                    .forEach { variant ->
                        allMatcher.addElement(
                            LookupElementBuilder.create(variant).withInsertHandler { context, item ->
                                val replacement = item.lookupString
                                val document = context.document
                                document.replaceString(0, document.textLength, replacement)
                                context.editor.caretModel.moveToOffset(replacement.length)
                                context.commitDocument()
                            }
                        )
                    }
            }

            override fun applyPrefixMatcher(
                result: CompletionResultSet, prefix: String
            ): CompletionResultSet = result.withPrefixMatcher(PlainPrefixMatcher(""))
        },
        "",
        true,
        true,
        false
    )

    private class HintComboBoxEditor : BasicComboBoxEditor() {
        override fun createEditorComponent(): JBTextField = JBTextField()
    }

    init {
        keyField.setPlaceholder(MyMessageBundle.message("adb.remote.keyHint"))
        val gbc = GridBagConstraints().apply {
            gridx = 0
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.insets(
                0,
                PanelStyle.SECTION_PADDING,
                PanelStyle.SECTION_GAP,
                PanelStyle.SECTION_PADDING
            )
        }
        content.add(createKeyEventsSection(), gbc.apply { gridy = 0 })
        content.add(createTextSection(), gbc.apply { gridy = 1 })
        add(createVerticalScroll(content), BorderLayout.CENTER)
    }

    override fun showHistory(records: List<String>) {
        val model = DefaultComboBoxModel<String>()
        records.forEach { model.addElement(it) }
        inputCombo.model = model
    }

    override fun clearTextInput() {
        inputCombo.editor.item = ""
    }

    private fun createKeyEventsSection(): JPanel {
        val section = JBPanel<JBPanel<*>>(GridBagLayout())
        section.border = PanelStyle.sectionBorder(MyMessageBundle.message("adb.remote.keyEvents"))

        val body = JBPanel<JBPanel<*>>(GridBagLayout())
        val bodyGbc = GridBagConstraints().apply {
            gridx = 0
            fill = GridBagConstraints.NONE
            anchor = GridBagConstraints.WEST
            insets = JBUI.insetsBottom(PanelStyle.BLOCK_GAP)
        }
        body.add(createDpad(), bodyGbc.apply { gridy = 0 })
        body.add(createSystemKeys(), bodyGbc.apply { gridy = 1; insets = JBUI.emptyInsets() })

        val gbc = GridBagConstraints().apply {
            gridx = 0
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.insets(
                PanelStyle.SECTION_PADDING,
                PanelStyle.SECTION_PADDING,
                PanelStyle.SECTION_PADDING,
                PanelStyle.SECTION_PADDING
            )
        }
        section.add(body, gbc.apply { gridy = 0 })
        section.add(createManualKeyRow(), gbc.apply { gridy = 1 })
        return section
    }

    private fun createTextSection(): JPanel {
        val section = JBPanel<JBPanel<*>>(GridBagLayout())
        section.border = PanelStyle.sectionBorder(MyMessageBundle.message("adb.remote.textTitle"))

        val row = JBPanel<JBPanel<*>>(BorderLayout(JBUI.scale(6), 0))
        row.add(PanelStyle.leftLabel(MyMessageBundle.message("adb.text.label")), BorderLayout.WEST)

        val textEditor = HintComboBoxEditor()
        (textEditor.editorComponent as? JBTextField)?.emptyText?.text =
            MyMessageBundle.message("adb.remote.textHint")
        inputCombo.setEditor(textEditor)
        inputCombo.isEditable = true
        row.add(inputCombo, BorderLayout.CENTER)

        val sendBtn = PrimaryButton(MyMessageBundle.message("adb.text.send"))
        sendBtn.addActionListener { onTextSend?.invoke(inputCombo.editor.item?.toString() ?: "") }
        row.add(sendBtn, BorderLayout.EAST)

        section.add(row, GridBagConstraints().apply {
            gridx = 0
            gridy = 0
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.insets(
                PanelStyle.SECTION_PADDING,
                PanelStyle.SECTION_PADDING,
                PanelStyle.SECTION_PADDING,
                PanelStyle.SECTION_PADDING
            )
        })
        return section
    }

    private fun createDpad(): JPanel {
        val panel = JBPanel<JBPanel<*>>(GridBagLayout())
        val gbc = GridBagConstraints()
        addKey(panel, gbc, "▲", KeyCodes.DPAD_UP, 1, 0)
        addKey(panel, gbc, "◀", KeyCodes.DPAD_LEFT, 0, 1)
        addKey(panel, gbc, MyMessageBundle.message("adb.key.ok"), KeyCodes.DPAD_CENTER, 1, 1)
        addKey(panel, gbc, "▶", KeyCodes.DPAD_RIGHT, 2, 1)
        addKey(panel, gbc, "▼", KeyCodes.DPAD_DOWN, 1, 2)
        return panel
    }

    private fun createSystemKeys(): JPanel {
        val panel = JBPanel<JBPanel<*>>(GridBagLayout())
        val gbc = GridBagConstraints()
        addKey(panel, gbc, MyMessageBundle.message("adb.key.back"), KeyCodes.BACK, 0, 0)
        addKey(panel, gbc, MyMessageBundle.message("adb.key.home"), KeyCodes.HOME, 1, 0)
        addKey(panel, gbc, MyMessageBundle.message("adb.key.menu"), KeyCodes.MENU, 2, 0)
        addKey(panel, gbc, MyMessageBundle.message("adb.key.volDown"), KeyCodes.VOLUME_DOWN, 0, 1)
        addKey(panel, gbc, MyMessageBundle.message("adb.key.del"), KeyCodes.DEL, 1, 1)
        addKey(panel, gbc, MyMessageBundle.message("adb.key.volUp"), KeyCodes.VOLUME_UP, 2, 1)
        return panel
    }

    private fun createManualKeyRow(): JPanel {
        val row = JBPanel<JBPanel<*>>(BorderLayout(JBUI.scale(6), 0))
        row.add(PanelStyle.leftLabel(MyMessageBundle.message("adb.remote.keyLabel")), BorderLayout.WEST)
        val height = JBUI.CurrentTheme.ComboBox.minimumSize().height + JBUI.scale(6)
        keyField.preferredSize = Dimension(JBUI.scale(200), height)
        row.add(keyField, BorderLayout.CENTER)
        val sendBtn = PrimaryButton(MyMessageBundle.message("adb.remote.keySend"))
        sendBtn.addActionListener { onManualKeySend?.invoke(keyField.text) }
        row.add(sendBtn, BorderLayout.EAST)
        return row
    }

    private fun addKey(panel: JPanel, gbc: GridBagConstraints, label: String, keyCode: Int, x: Int, y: Int) {
        gbc.gridx = x
        gbc.gridy = y
        gbc.fill = GridBagConstraints.BOTH
        gbc.weightx = 0.0
        gbc.weighty = 1.0
        gbc.insets = JBUI.insets(
            PanelStyle.CONTROL_GAP,
            PanelStyle.CONTROL_GAP,
            PanelStyle.CONTROL_GAP,
            PanelStyle.CONTROL_GAP
        )
        val btn = AccentButton(label)
        btn.preferredSize = Dimension(JBUI.scale(72), JBUI.scale(32))
        btn.maximumSize = Dimension(JBUI.scale(72), JBUI.scale(32))
        btn.addActionListener { onKeyClick?.invoke(keyCode) }
        panel.add(btn, gbc)
    }
}
