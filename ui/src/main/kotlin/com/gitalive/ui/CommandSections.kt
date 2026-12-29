package com.gitalive.ui

import com.gitalive.FieldHints
import com.gitalive.MyMessageBundle
import com.gitalive.domain.ContentBind
import com.gitalive.domain.ContentCommand
import com.gitalive.domain.ContentCommandCodec
import com.gitalive.domain.ContentFields
import com.gitalive.domain.PermissionAction
import com.gitalive.domain.PermissionCommandCodec
import com.gitalive.domain.PermissionFields
import com.gitalive.services.AospPermissionCatalog
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.ui.popup.JBPopup
import com.intellij.openapi.ui.popup.PopupChooserBuilder
import com.intellij.ui.TextFieldWithStoredHistory
import com.intellij.ui.components.JBList
import com.intellij.util.Consumer
import com.intellij.util.Function
import com.intellij.util.ui.JBUI
import java.awt.Dimension
import java.awt.GridBagConstraints
import java.awt.GridBagLayout
import javax.swing.DefaultComboBoxModel
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JPanel

internal abstract class CommandSection(protected val project: Project) {
    protected var disposed: Boolean = false
    val component: JPanel = object : JPanel(GridBagLayout()) {
        override fun removeNotify() {
            this@CommandSection.disposed = true
            super.removeNotify()
        }
    }
    protected val body: JPanel = JPanel(GridBagLayout())
    private val rows = mutableListOf<RowEntry>()

    private class RowEntry(
        val label: JLabel,
        val field: JComponent,
        val visible: () -> Boolean,
    )

    init {
        component.add(body, GridBagConstraints().apply {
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
    }

    protected fun addRow(
        labelKey: String,
        field: JComponent,
        centerLabelVertically: Boolean = false,
        fieldBottomInset: Int = PanelStyle.SECTION_PADDING,
        visible: () -> Boolean = { true }
    ) {
        val y = rows.size
        val label = PanelStyle.leftLabel(MyMessageBundle.message(labelKey))
        val labelTop = if (centerLabelVertically) {
            ((PrimaryButton.controlHeight() - label.preferredSize.height) / 2).coerceAtLeast(0)
        } else {
            PanelStyle.CONTROL_GAP
        }
        body.add(label, GridBagConstraints().apply {
            gridx = 0; gridy = y; gridwidth = 1
            anchor = if (centerLabelVertically) GridBagConstraints.NORTHWEST else GridBagConstraints.WEST
            insets = JBUI.insets(
                labelTop,
                0,
                if (centerLabelVertically) 0 else PanelStyle.SECTION_PADDING,
                PanelStyle.CONTROL_GAP
            )
        })
        body.add(field, GridBagConstraints().apply {
            gridx = 1; gridy = y; gridwidth = 1
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.insets(
                PanelStyle.CONTROL_GAP,
                PanelStyle.CONTROL_GAP,
                fieldBottomInset,
                0
            )
        })
        rows += RowEntry(label, field, visible)
    }

    /**
     * Adds a row holding variable-height editors (e.g. add/remove rows).
     * The label is top-aligned with the first editor.
     */
    protected fun addListRow(
        labelKey: String,
        panel: JComponent,
        visible: () -> Boolean,
    ) {
        val y = rows.size
        val label = PanelStyle.leftLabel(MyMessageBundle.message(labelKey))
        val labelTop = ((PrimaryButton.controlHeight() - label.preferredSize.height) / 2).coerceAtLeast(0)
        body.add(label, GridBagConstraints().apply {
            gridx = 0; gridy = y; gridwidth = 1
            anchor = GridBagConstraints.NORTHWEST
            insets = JBUI.insets(labelTop, 0, 0, PanelStyle.CONTROL_GAP)
        })
        body.add(panel, GridBagConstraints().apply {
            gridx = 1; gridy = y; gridwidth = 1
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
            insets = JBUI.insets(PanelStyle.CONTROL_GAP, PanelStyle.CONTROL_GAP, PanelStyle.SECTION_PADDING, 0)
        })
        rows += RowEntry(label, panel, visible)
    }

    protected fun refreshVisibility() {
        rows.forEach { entry ->
            val show = entry.visible()
            entry.label.isVisible = show
            entry.field.isVisible = show
        }
        body.revalidate()
        body.repaint()
    }

    protected fun accentControlHeight(): Int =
        (PrimaryButton.controlHeight() - 2 * PrimaryButton.outlineInsetPx())
            .coerceAtLeast(JBUI.scale(16))

    protected fun addActions(
        runLabelKey: String,
        copyLabelKey: String,
        historyLabelKey: String,
        onRun: () -> Unit,
        onCopy: () -> Unit,
        onHistory: () -> Unit,
    ) {
        val runBtn = PrimaryButton(MyMessageBundle.message(runLabelKey))
        runBtn.addActionListener { onRun() }
        val accentHeight = accentControlHeight()
        val copyBtn = AccentButton(MyMessageBundle.message(copyLabelKey)).apply {
            applyWrapContentSize(accentHeight)
            addActionListener { onCopy() }
        }
        val historyBtn = AccentButton(MyMessageBundle.message(historyLabelKey)).apply {
            applyWrapContentSize(accentHeight)
            addActionListener { onHistory() }
        }
        val buttonGap = PanelStyle.BUTTON_GAP
        val accentToPrimaryGap = (buttonGap - PrimaryButton.outlineInsetPx())
            .coerceAtLeast(PanelStyle.CONTROL_GAP)
        val actions = JPanel(GridBagLayout())
        actions.add(copyBtn, GridBagConstraints().apply {
            gridx = 0; gridy = 0
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.insetsRight(buttonGap)
        })
        actions.add(historyBtn, GridBagConstraints().apply {
            gridx = 1; gridy = 0
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.insetsRight(accentToPrimaryGap)
        })
        actions.add(runBtn, GridBagConstraints().apply {
            gridx = 2; gridy = 0
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.emptyInsets()
        })
        body.add(actions, GridBagConstraints().apply {
            gridx = 1; gridy = rows.size
            fill = GridBagConstraints.NONE
            anchor = GridBagConstraints.EAST
            weightx = 1.0
            insets = JBUI.insets(
                PanelStyle.CONTROL_GAP,
                PanelStyle.CONTROL_GAP,
                PanelStyle.CONTROL_GAP,
                0
            )
        })
    }

    protected fun showHistoryDialog(titleKey: String, emptyKey: String, history: List<String>, onPick: (String) -> Unit) {
        CommandHistoryDialog(
            project,
            MyMessageBundle.message(titleKey),
            MyMessageBundle.message(emptyKey),
            history,
            onPick
        ).show()
    }
}

internal class ContentSection(project: Project) : CommandSection(project) {
    var onRun: ((ContentFields) -> Unit)? = null
    var onCopy: ((ContentFields) -> Unit)? = null
    var onHistory: (() -> Unit)? = null

    private val commandCombo = ComboBox(
        DefaultComboBoxModel(ContentCommand.entries.map { command ->
            "${MyMessageBundle.message(ContentCommandCodec.commandLabelKey(command))}：${command.subcommand}"
        }.toTypedArray())
    )
    private val uriField = HistoryFields.stored(HistoryFields.Keys.CONTENT_URI, FieldHints.CONTENT_URI)
    private val userField = HistoryFields.stored(HistoryFields.Keys.CONTENT_USER, MyMessageBundle.message("adb.content.userHint"), 6)
    private val projectionField = HistoryFields.stored(
        HistoryFields.Keys.CONTENT_PROJECTION, FieldHints.CONTENT_PROJECTION
    )
    private val whereField = HistoryFields.stored(HistoryFields.Keys.CONTENT_WHERE, FieldHints.CONTENT_WHERE)
    private val sortField = HistoryFields.stored(HistoryFields.Keys.CONTENT_SORT, FieldHints.CONTENT_SORT)
    private val methodField = HistoryFields.stored(HistoryFields.Keys.CONTENT_METHOD, FieldHints.CONTENT_METHOD)
    private val argField = HistoryFields.stored(HistoryFields.Keys.CONTENT_ARG, FieldHints.CONTENT_ARG)
    private val bindRowsPanel = JPanel(GridBagLayout())
    private val binds = mutableListOf<BindRow>()

    private class BindRow(
        val columnField: TextFieldWithStoredHistory,
        val typeCombo: ComboBox<String>,
        val valueField: TextFieldWithStoredHistory,
    )

    init {
        addRow("adb.content.commandLabel", commandCombo)
        addRow("adb.content.uriLabel", uriField)
        addRow("adb.content.userLabel", userField) { currentCommand() != ContentCommand.CALL }
        addRow("adb.content.projectionLabel", projectionField) { currentCommand() == ContentCommand.QUERY }
        addRow("adb.content.whereLabel", whereField) { currentCommand() in setOf(ContentCommand.QUERY, ContentCommand.UPDATE, ContentCommand.DELETE) }
        addRow("adb.content.sortLabel", sortField) { currentCommand() == ContentCommand.QUERY }
        addRow("adb.content.methodLabel", methodField) { currentCommand() == ContentCommand.CALL }
        addRow("adb.content.argLabel", argField) { currentCommand() == ContentCommand.CALL }
        addRow(
            "adb.content.bindLabel",
            bindRowsPanel,
            centerLabelVertically = true,
            fieldBottomInset = 0
        )
        addActions(
            "adb.content.run", "adb.content.copy", "adb.content.history",
            onRun = { recordHistory(); onRun?.invoke(currentFields()) },
            onCopy = { recordHistory(); onCopy?.invoke(currentFields()) },
            onHistory = { onHistory?.invoke() }
        )
        commandCombo.addActionListener { refreshVisibility() }
        addBindRow(ContentBind())
        refreshVisibility()
    }

    private fun currentCommand(): ContentCommand =
        ContentCommandCodec.commandFromLabel(commandCombo.selectedItem?.toString().orEmpty())

    fun currentFields(): ContentFields = ContentFields(
        command = currentCommand(),
        uri = uriField.text.trim(),
        user = userField.text.trim(),
        projection = projectionField.text.trim(),
        where = whereField.text.trim(),
        sort = sortField.text.trim(),
        method = methodField.text.trim(),
        arg = argField.text.trim(),
        binds = binds.map { row ->
            ContentBind(
                row.columnField.text.trim(),
                ContentCommandCodec.bindTypeFromLabel(row.typeCombo.selectedItem?.toString().orEmpty()),
                row.valueField.text.trim()
            )
        },
    )

    fun setFields(fields: ContentFields) {
        commandCombo.selectedIndex = ContentCommand.entries.indexOf(fields.command).coerceAtLeast(0)
        uriField.text = fields.uri
        userField.text = fields.user
        projectionField.text = fields.projection
        whereField.text = fields.where
        sortField.text = fields.sort
        methodField.text = fields.method
        argField.text = fields.arg
        binds.clear()
        fields.binds.ifEmpty { listOf(ContentBind()) }
            .forEachIndexed { index, bind -> addBindRow(bind, index) }
        refreshVisibility()
    }

    fun showHistory(history: List<String>, onPick: (String) -> Unit) {
        showHistoryDialog("adb.content.historyTitle", "adb.content.historyEmpty", history, onPick)
    }

    fun recordHistory() {
        HistoryFields.record(uriField)
        HistoryFields.record(userField)
        HistoryFields.record(projectionField)
        HistoryFields.record(whereField)
        HistoryFields.record(sortField)
        HistoryFields.record(methodField)
        HistoryFields.record(argField)
        binds.forEach { row ->
            HistoryFields.record(row.columnField)
            HistoryFields.record(row.valueField)
        }
    }

    private fun contentBindTypeLabel(type: String): String {
        val key = ContentCommandCodec.bindTypeLabelKey(type) ?: return type
        return "${MyMessageBundle.message(key)}：$type"
    }

    private fun addBindRow(bind: ContentBind = ContentBind(), index: Int = binds.size) {
        val columnField = HistoryFields.stored(
            HistoryFields.Keys.contentBindColumn(index), MyMessageBundle.message("adb.content.columnHint"), 10
        ).apply { text = bind.column }
        val types = ContentCommandCodec.BIND_TYPES.map { contentBindTypeLabel(it) }
        val type = bind.type.trim().ifEmpty { ContentCommandCodec.DEFAULT_BIND_TYPE }
        val typeCombo: ComboBox<String> = ComboBox<String>(DefaultComboBoxModel(types.toTypedArray())).apply {
            selectedItem = types.firstOrNull { it.endsWith("：$type") } ?: types.first()
        }
        typeCombo.applyWrapContentWidth()
        val valueField = HistoryFields.stored(
            HistoryFields.Keys.contentBindValue(index), MyMessageBundle.message("adb.content.valueHint"), 8
        ).apply { text = bind.value }
        binds += BindRow(columnField, typeCombo, valueField)
        rebuildBindRows()
    }

    private fun removeLastBindRow() {
        if (binds.size <= 1) return
        binds.removeAt(binds.lastIndex)
        rebuildBindRows()
    }

    private fun rebuildBindRows() {
        bindRowsPanel.removeAll()
        binds.forEachIndexed { index, row ->
            bindRowsPanel.add(row.columnField, GridBagConstraints().apply {
                gridx = 0; gridy = index
                fill = GridBagConstraints.HORIZONTAL
                weightx = 1.0
                insets = JBUI.insets(0, 0, PanelStyle.ROW_GAP, PanelStyle.CONTROL_GAP)
            })
            bindRowsPanel.add(row.typeCombo, GridBagConstraints().apply {
                gridx = 1; gridy = index
                fill = GridBagConstraints.NONE
                weightx = 0.0
                insets = JBUI.insets(0, 0, PanelStyle.ROW_GAP, PanelStyle.CONTROL_GAP)
            })
            bindRowsPanel.add(row.valueField, GridBagConstraints().apply {
                gridx = 2; gridy = index
                fill = GridBagConstraints.HORIZONTAL
                weightx = 1.0
                insets = JBUI.insetsBottom(PanelStyle.ROW_GAP)
            })
        }
        val buttons = RowActionButtons(
            addTooltip = MyMessageBundle.message("adb.content.addBindTooltip"),
            removeTooltip = MyMessageBundle.message("adb.content.removeBindTooltip"),
            side = RowActionButtons.sideFor(binds.first().columnField),
            onAdd = { addBindRow() },
            onRemove = { removeLastBindRow() },
        ).apply { setRemovable(binds.size > 1) }
        val outlineInset = PrimaryButton.outlineInsetPx()
        val fieldVisualInset = binds.first().columnField.insets.left.coerceAtLeast(0)
        val visibleRowGap = PanelStyle.ROW_GAP + 2 * fieldVisualInset
        bindRowsPanel.add(buttons.panel, GridBagConstraints().apply {
            gridx = 0; gridy = binds.size
            anchor = GridBagConstraints.WEST
            fill = GridBagConstraints.NONE
            weightx = 0.0
            insets = JBUI.insets(
                fieldVisualInset,
                fieldVisualInset,
                (visibleRowGap - outlineInset).coerceAtLeast(0),
                0
            )
        })
        bindRowsPanel.revalidate()
        bindRowsPanel.repaint()
    }
}

internal class PermissionSection(project: Project) : CommandSection(project) {
    var onRun: ((PermissionFields) -> Unit)? = null
    var onCopy: ((PermissionFields) -> Unit)? = null
    var onHistory: (() -> Unit)? = null

    private val permissionActions = PermissionAction.entries
    private val actionCombo = ComboBox(
        DefaultComboBoxModel(permissionActions.map { action ->
            "${MyMessageBundle.message(PermissionCommandCodec.actionLabelKey(action))}：${action.subcommand}"
        }.toTypedArray())
    )
    private val packageField = HistoryFields.stored(
        HistoryFields.Keys.PERMISSION_PACKAGE, FieldHints.PERMISSION_PACKAGE
    )
    private val permissionField = HistoryFields.stored(
        HistoryFields.Keys.PERMISSION_PERMISSION, FieldHints.PERMISSION_PERMISSION
    )
    private val userField = HistoryFields.stored(
        HistoryFields.Keys.PERMISSION_USER, MyMessageBundle.message("adb.permission.userHint"), 6
    )
    private var permissions: List<String> = emptyList()
    private val presetsButton = AccentButton(MyMessageBundle.message("adb.permission.presets")).apply {
        applyWrapContentSize(accentControlHeight())
        isEnabled = false
        addActionListener { createPresetsPopup().showUnderneathOf(this) }
    }

    init {
        val packageUserRow = JPanel(GridBagLayout()).apply {
            add(packageField, GridBagConstraints().apply {
                gridx = 0; gridy = 0
                fill = GridBagConstraints.HORIZONTAL
                weightx = 1.0
                insets = JBUI.emptyInsets()
            })
            add(PanelStyle.leftLabel(MyMessageBundle.message("adb.permission.userLabel")), GridBagConstraints().apply {
                gridx = 1; gridy = 0
                anchor = GridBagConstraints.WEST
                insets = JBUI.insets(0, PanelStyle.BUTTON_GAP, 0, PanelStyle.CONTROL_GAP)
            })
            add(userField, GridBagConstraints().apply {
                gridx = 2; gridy = 0
                fill = GridBagConstraints.NONE
                weightx = 0.0
                insets = JBUI.emptyInsets()
            })
        }
        val permissionRow = JPanel(GridBagLayout()).apply {
            add(permissionField, GridBagConstraints().apply {
                gridx = 0; gridy = 0
                fill = GridBagConstraints.HORIZONTAL
                weightx = 1.0
                insets = JBUI.emptyInsets()
            })
            add(presetsButton, GridBagConstraints().apply {
                gridx = 1; gridy = 0
                fill = GridBagConstraints.NONE
                weightx = 0.0
                // AccentButton paints to its bounds while fields/PrimaryButton paint inset strokes;
                // keep the same visual right edge as the other rows in the section.
                insets = JBUI.insets(
                    0,
                    PanelStyle.BUTTON_GAP + PrimaryButton.outlineInsetPx(),
                    0,
                    PrimaryButton.outlineInsetPx()
                )
            })
        }
        addRow("adb.permission.actionLabel", actionCombo)
        addRow("adb.permission.packageLabel", packageUserRow)
        addRow("adb.permission.permissionLabel", permissionRow)
        addActions(
            "adb.permission.run", "adb.permission.copy", "adb.permission.history",
            onRun = { recordHistory(); onRun?.invoke(currentFields()) },
            onCopy = { recordHistory(); onCopy?.invoke(currentFields()) },
            onHistory = { onHistory?.invoke() }
        )
        loadPermissionsAsync()
        refreshVisibility()
    }

    private fun loadPermissionsAsync() {
        val application = ApplicationManager.getApplication()
        val modalityState = ModalityState.current()
        application.executeOnPooledThread {
            val local = AospPermissionCatalog.loadLocal(project)
            application.invokeLater({
                if (disposed) return@invokeLater
                if (local.isNotEmpty()) {
                    permissions = local
                    presetsButton.isEnabled = true
                } else {
                    AospPermissionCatalog.fetchRemoteAsync(modalityState) { loaded ->
                        if (disposed) return@fetchRemoteAsync
                        permissions = loaded
                        presetsButton.isEnabled = loaded.isNotEmpty()
                    }
                }
            }, modalityState)
        }
    }

    private fun createPresetsPopup(): JBPopup {
        val builder = PopupChooserBuilder(JBList(permissions))
            .setFilteringEnabled(Function { item: Any -> item.toString() })
            .setFilterAlwaysVisible(true)
            .setRequestFocus(true)
            .setCancelOnClickOutside(true)
            .setCancelKeyEnabled(true)
        builder.setItemChosenCallback(Consumer { value: String -> permissionField.text = value })
        return builder.createPopup()
    }

    fun currentFields(): PermissionFields = PermissionFields(
        action = PermissionCommandCodec.actionFromLabel(actionCombo.selectedItem?.toString().orEmpty()),
        packageName = packageField.text.trim(),
        permission = permissionField.text.trim(),
        user = userField.text.trim(),
    )

    fun setFields(fields: PermissionFields) {
        actionCombo.selectedIndex = permissionActions.indexOf(fields.action).coerceAtLeast(0)
        packageField.text = fields.packageName
        permissionField.text = fields.permission
        userField.text = fields.user
    }

    fun showHistory(history: List<String>, onPick: (String) -> Unit) {
        showHistoryDialog("adb.permission.historyTitle", "adb.permission.historyEmpty", history, onPick)
    }

    fun recordHistory() {
        HistoryFields.record(packageField)
        HistoryFields.record(permissionField)
        HistoryFields.record(userField)
    }
}
