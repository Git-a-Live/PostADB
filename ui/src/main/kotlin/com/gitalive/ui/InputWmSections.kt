package com.gitalive.ui

import com.gitalive.FieldHints
import com.gitalive.GlobalLabels
import com.gitalive.MyMessageBundle
import com.gitalive.domain.InputCommandCodec
import com.gitalive.domain.InputFields
import com.gitalive.domain.InputGesture
import com.gitalive.domain.InputSource
import com.gitalive.domain.WmAction
import com.gitalive.domain.WmCommandCodec
import com.gitalive.domain.WmCommandType
import com.gitalive.domain.WmFields
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.ui.TextFieldWithStoredHistory
import com.intellij.util.ui.JBUI
import java.awt.GridBagConstraints
import java.awt.GridBagLayout
import javax.swing.DefaultComboBoxModel
import javax.swing.JComponent
import javax.swing.JPanel

internal class InputSection(project: Project) : CommandSection(project) {
    var onRun: ((InputFields) -> Unit)? = null
    var onCopy: ((InputFields) -> Unit)? = null
    var onHistory: (() -> Unit)? = null

    private val gestureCombo = ComboBox(DefaultComboBoxModel(gestureLabels())).applyWrapContentWidth()
    private val sourceCombo = ComboBox(DefaultComboBoxModel(sourceLabels())).applyWrapContentWidth()
    private val xField = HistoryFields.stored(HistoryFields.Keys.INPUT_X, FieldHints.INPUT_X, 8)
    private val yField = HistoryFields.stored(HistoryFields.Keys.INPUT_Y, FieldHints.INPUT_Y, 8)
    private val x2Field = HistoryFields.stored(HistoryFields.Keys.INPUT_X2, FieldHints.INPUT_X2, 8)
    private val y2Field = HistoryFields.stored(HistoryFields.Keys.INPUT_Y2, FieldHints.INPUT_Y2, 8)
    private val durationField = HistoryFields.stored(HistoryFields.Keys.INPUT_DURATION, FieldHints.INPUT_DURATION, 8)
    private val keyField = HistoryFields.stored(HistoryFields.Keys.INPUT_KEYS, FieldHints.INPUT_KEY)
    private val textField = HistoryFields.stored(HistoryFields.Keys.INPUT_TEXT, FieldHints.INPUT_TEXT)
    private val optionsField = HistoryFields.stored(HistoryFields.Keys.INPUT_OPTIONS, FieldHints.INPUT_OPTIONS)
    private val displayField = HistoryFields.stored(HistoryFields.Keys.DISPLAY_ID, MyMessageBundle.message("adb.input.displayHint"), 6)

    companion object {
        private val GESTURES = InputGesture.entries
        private val SOURCES = InputSource.entries

        private fun gestureLabelKey(gesture: InputGesture): String = when (gesture) {
            InputGesture.TAP -> "adb.input.gesture.tap"
            InputGesture.SWIPE -> "adb.input.gesture.swipe"
            InputGesture.DRAGANDDROP -> "adb.input.gesture.draganddrop"
            InputGesture.ROLL -> "adb.input.gesture.roll"
            InputGesture.MOTIONEVENT -> "adb.input.gesture.motionevent"
            InputGesture.KEYEVENT -> "adb.input.gesture.keyevent"
            InputGesture.KEYCOMBINATION -> "adb.input.gesture.keycombination"
            InputGesture.TEXT -> "adb.input.gesture.text"
        }

        private fun sourceLabelKey(source: InputSource): String = when (source) {
            InputSource.DEFAULT -> "adb.input.source.default"
            InputSource.TOUCHSCREEN -> "adb.input.source.touchscreen"
            InputSource.KEYBOARD -> "adb.input.source.keyboard"
            InputSource.DPAD -> "adb.input.source.dpad"
            InputSource.MOUSE -> "adb.input.source.mouse"
            InputSource.TOUCHPAD -> "adb.input.source.touchpad"
            InputSource.STYLUS -> "adb.input.source.stylus"
            InputSource.GAMEPAD -> "adb.input.source.gamepad"
            InputSource.JOYSTICK -> "adb.input.source.joystick"
            InputSource.TRACKBALL -> "adb.input.source.trackball"
        }

        private fun gestureLabels(): Array<String> =
            GESTURES.map { MyMessageBundle.message(gestureLabelKey(it)) }.toTypedArray()

        private fun sourceLabels(): Array<String> =
            SOURCES.map { MyMessageBundle.message(sourceLabelKey(it)) }.toTypedArray()
    }

    init {
        addRow("adb.input.gestureLabel", gestureCombo)
        addRow("adb.input.sourceLabel", sourceCombo)
        addRow("adb.input.displayLabel", displayField)
        addRow("adb.input.xLabel", xField) { isTapOrSwipe() }
        addRow("adb.input.yLabel", yField) { isTapOrSwipe() }
        addRow("adb.input.x2Label", x2Field) { isSwipe() }
        addRow("adb.input.y2Label", y2Field) { isSwipe() }
        addRow("adb.input.durationLabel", durationField) { isSwipe() }
        addRow("adb.input.keyLabel", keyField) { isKey() }
        addRow("adb.input.textLabel", textField) { isText() }
        addRow("adb.input.optionsLabel", optionsField)
        addActions(
            "adb.input.run", "adb.input.copy", "adb.input.history",
            onRun = { recordHistory(); onRun?.invoke(currentFields()) },
            onCopy = { recordHistory(); onCopy?.invoke(currentFields()) },
            onHistory = { onHistory?.invoke() }
        )
        gestureCombo.addActionListener { refreshVisibility() }
        refreshVisibility()
    }

    private fun currentGesture(): InputGesture =
        GESTURES.getOrElse(gestureCombo.selectedIndex) { InputGesture.TAP }

    private fun isTap(): Boolean = currentGesture() == InputGesture.TAP

    private fun isSwipe(): Boolean =
        currentGesture() == InputGesture.SWIPE || currentGesture() == InputGesture.DRAGANDDROP

    private fun isTapOrSwipe(): Boolean = isTap() || isSwipe()

    private fun isKey(): Boolean =
        currentGesture() == InputGesture.KEYEVENT || currentGesture() == InputGesture.KEYCOMBINATION ||
            currentGesture() == InputGesture.MOTIONEVENT

    private fun isText(): Boolean = currentGesture() == InputGesture.TEXT

    fun currentFields(): InputFields = InputFields(
        gesture = currentGesture(),
        source = SOURCES.getOrElse(sourceCombo.selectedIndex) { InputSource.DEFAULT },
        x = xField.text.trim(),
        y = yField.text.trim(),
        x2 = x2Field.text.trim(),
        y2 = y2Field.text.trim(),
        durationMs = durationField.text.trim(),
        keyEvents = keyField.text.trim(),
        text = textField.text.trim(),
        options = optionsField.text.trim(),
        displayId = displayField.text.trim(),
    )

    fun setFields(fields: InputFields) {
        gestureCombo.selectedIndex = GESTURES.indexOf(fields.gesture).coerceAtLeast(0)
        sourceCombo.selectedIndex = SOURCES.indexOf(fields.source).coerceAtLeast(0)
        xField.text = fields.x
        yField.text = fields.y
        x2Field.text = fields.x2
        y2Field.text = fields.y2
        durationField.text = fields.durationMs
        keyField.text = fields.keyEvents
        textField.text = fields.text
        optionsField.text = fields.options
        displayField.text = fields.displayId
        refreshVisibility()
    }

    fun showHistory(history: List<String>, onPick: (String) -> Unit) {
        showHistoryDialog("adb.input.historyTitle", "adb.input.historyEmpty", history, onPick)
    }

    fun recordHistory() {
        listOf(xField, yField, x2Field, y2Field, durationField, keyField, textField, optionsField, displayField)
            .forEach { HistoryFields.record(it) }
    }
}

internal class WmSection(project: Project) : CommandSection(project) {
    var onRun: ((WmFields) -> Unit)? = null
    var onCopy: ((WmFields) -> Unit)? = null
    var onHistory: (() -> Unit)? = null

    private val typeCombo = ComboBox(DefaultComboBoxModel(typeLabels())).applyWrapContentWidth()
    private val actionCombo = ComboBox(
        DefaultComboBoxModel(arrayOf(
            MyMessageBundle.message("adb.wm.action.set"),
            MyMessageBundle.message("adb.wm.action.reset")
        ))
    ).applyWrapContentWidth()
    private val widthField = HistoryFields.stored(HistoryFields.Keys.WM_SIZE_WIDTH, MyMessageBundle.message("adb.wm.widthHint"), 6)
    private val heightField = HistoryFields.stored(HistoryFields.Keys.WM_SIZE_HEIGHT, MyMessageBundle.message("adb.wm.heightHint"), 6)
    private val unitCombo = ComboBox(
        DefaultComboBoxModel(arrayOf(GlobalLabels.WM_UNIT_PX, GlobalLabels.WM_UNIT_DP))
    ).applyWrapContentWidth()
    private val densityField = HistoryFields.stored(HistoryFields.Keys.WM_DENSITY, MyMessageBundle.message("adb.wm.densityHint"), 6)
    private val scalingCombo = ComboBox(
        DefaultComboBoxModel(WmCommandCodec.SCALING_MODES.map { scalingLabel(it) }.toTypedArray())
    ).applyWrapContentWidth()
    private val displayField = HistoryFields.stored(HistoryFields.Keys.DISPLAY_ID, MyMessageBundle.message("adb.wm.displayHint"), 6)

    companion object {
        private val TYPES = WmCommandType.entries

        private fun typeLabelKey(type: WmCommandType): String = when (type) {
            WmCommandType.SIZE -> "adb.wm.type.size"
            WmCommandType.DENSITY -> "adb.wm.type.density"
            WmCommandType.SCALING -> "adb.wm.type.scaling"
            WmCommandType.DISMISS_KEYGUARD -> "adb.wm.type.dismissKeyguard"
        }

        private fun typeLabels(): Array<String> =
            TYPES.map { MyMessageBundle.message(typeLabelKey(it)) }.toTypedArray()
    }

    init {
        addRow("adb.wm.typeLabel", typeCombo)
        addRow("adb.wm.actionLabel", actionCombo) { currentType() != WmCommandType.DISMISS_KEYGUARD }
        addRow("adb.wm.displayLabel", displayField) { supportsDisplay() }
        addRow("adb.wm.sizeLabel", horizontalRow(widthField, heightField, unitCombo)) {
            currentType() == WmCommandType.SIZE && currentAction() == WmAction.SET
        }
        addRow("adb.wm.densityLabel", densityField) {
            currentType() == WmCommandType.DENSITY && currentAction() == WmAction.SET
        }
        addRow("adb.wm.scalingLabel", scalingCombo) { currentType() == WmCommandType.SCALING }
        addActions(
            "adb.wm.run", "adb.wm.copy", "adb.wm.history",
            onRun = { recordHistory(); onRun?.invoke(currentFields()) },
            onCopy = { recordHistory(); onCopy?.invoke(currentFields()) },
            onHistory = { onHistory?.invoke() }
        )
        typeCombo.addActionListener { refreshVisibility() }
        actionCombo.addActionListener { refreshVisibility() }
        refreshVisibility()
    }

    private fun scalingLabel(mode: String): String {
        val key = WmCommandCodec.scalingLabelKey(mode) ?: return mode
        return "${MyMessageBundle.message(key)}：$mode"
    }

    private fun horizontalRow(vararg children: JComponent): JPanel =
        JPanel(GridBagLayout()).apply {
            children.forEachIndexed { index, child ->
                add(child, GridBagConstraints().apply {
                    gridx = index; gridy = 0
                    fill = if (child is TextFieldWithStoredHistory) GridBagConstraints.HORIZONTAL else GridBagConstraints.NONE
                    weightx = if (child is TextFieldWithStoredHistory) 1.0 else 0.0
                    insets = JBUI.insets(0, 0, 0, PanelStyle.CONTROL_GAP)
                })
            }
        }

    private fun currentType(): WmCommandType = TYPES.getOrElse(typeCombo.selectedIndex) { WmCommandType.SIZE }

    private fun currentAction(): WmAction =
        if (actionCombo.selectedIndex == 1) WmAction.RESET else WmAction.SET

    private fun supportsDisplay(): Boolean =
        currentType() == WmCommandType.SIZE ||
            currentType() == WmCommandType.DENSITY ||
            currentType() == WmCommandType.SCALING

    private fun scalingMode(): String =
        WmCommandCodec.scalingFromLabel(scalingCombo.selectedItem?.toString().orEmpty())

    fun currentFields(): WmFields = WmFields(
        type = currentType(),
        action = currentAction(),
        width = widthField.text.trim(),
        height = heightField.text.trim(),
        dp = unitCombo.selectedIndex == 1,
        density = densityField.text.trim(),
        scaling = scalingMode(),
        displayId = displayField.text.trim(),
    )

    fun setFields(fields: WmFields) {
        typeCombo.selectedIndex = TYPES.indexOf(fields.type).coerceAtLeast(0)
        actionCombo.selectedIndex = if (fields.action == WmAction.RESET) 1 else 0
        widthField.text = fields.width
        heightField.text = fields.height
        unitCombo.selectedIndex = if (fields.dp) 1 else 0
        densityField.text = fields.density
        if (fields.scaling.isNotEmpty()) {
            scalingCombo.selectedIndex = WmCommandCodec.SCALING_MODES.indexOf(fields.scaling).coerceAtLeast(0)
        }
        displayField.text = fields.displayId
        refreshVisibility()
    }

    fun showHistory(history: List<String>, onPick: (String) -> Unit) {
        showHistoryDialog("adb.wm.historyTitle", "adb.wm.historyEmpty", history, onPick)
    }

    fun recordHistory() {
        listOf(widthField, heightField, densityField, displayField)
            .forEach { HistoryFields.record(it) }
    }
}
