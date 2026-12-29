package com.gitalive.ui

import com.intellij.ide.util.PropertiesComponent
import com.intellij.openapi.util.text.StringUtil
import com.intellij.ui.TextFieldWithHistory
import com.intellij.ui.TextFieldWithStoredHistory
import com.intellij.ui.components.JBTextField
import javax.swing.JTextField
import javax.swing.plaf.basic.BasicComboBoxEditor

/**
 * Builds editable text fields with a persisted dropdown history menu.
 * The inner editor is a [JBTextField] so placeholder hints behave like other text inputs.
 */
object HistoryFields {

    object Keys {
        const val APP_APK = "adbTools.history.app.apk"
        const val APP_INSTALL_USER = "adbTools.history.app.install.user"
        const val INTENT_ACTION = "adbTools.history.intent.action"
        const val INTENT_DATA = "adbTools.history.intent.data"
        const val INTENT_MIME = "adbTools.history.intent.mime"
        const val INTENT_CATEGORY = "adbTools.history.intent.category"
        const val INTENT_COMPONENT = "adbTools.history.intent.component"
        const val INTENT_PACKAGE = "adbTools.history.intent.package"
        const val INTENT_FLAGS = "adbTools.history.intent.flags"
        const val INTENT_OPTIONS = "adbTools.history.intent.options"
        const val DEEPLINK_ACTION = "adbTools.history.deeplink.action"
        const val DEEPLINK_SCHEME = "adbTools.history.deeplink.scheme"
        const val DEEPLINK_HOST = "adbTools.history.deeplink.host"
        const val DEEPLINK_PATH = "adbTools.history.deeplink.path"
        const val DEEPLINK_OPTIONS = "adbTools.history.deeplink.options"
        /** Legacy single-field deeplink query history, retained so restored backups still cover it. */
        const val DEEPLINK_QUERY = "adbTools.history.deeplink.query"
        const val DEVICE_PUSH_FILE = "adbTools.history.device.push.file"
        const val CONNECT_IP = "adbTools.history.connect.ip"
        const val MONKEY_PACKAGE = "adbTools.history.monkey.package"
        const val MONKEY_COUNT = "adbTools.history.monkey.count"
        const val MONKEY_SEED = "adbTools.history.monkey.seed"
        const val MONKEY_THROTTLE = "adbTools.history.monkey.throttle"
        /** Legacy single-field monkey options history, retained so restored backups still cover it. */
        const val MONKEY_OPTIONS = "adbTools.history.monkey.options"
        const val INPUT_X = "adbTools.history.input.x"
        const val INPUT_Y = "adbTools.history.input.y"
        const val INPUT_X2 = "adbTools.history.input.x2"
        const val INPUT_Y2 = "adbTools.history.input.y2"
        const val INPUT_DURATION = "adbTools.history.input.duration"
        const val INPUT_KEYS = "adbTools.history.input.keys"
        const val INPUT_TEXT = "adbTools.history.input.text"
        const val INPUT_OPTIONS = "adbTools.history.input.options"
        const val WM_SIZE_WIDTH = "adbTools.history.wm.width"
        const val WM_SIZE_HEIGHT = "adbTools.history.wm.height"
        const val WM_DENSITY = "adbTools.history.wm.density"
        const val SETTING_KEY = "adbTools.history.setting.key"
        const val SETTING_VALUE = "adbTools.history.setting.value"
        const val SETTING_USER = "adbTools.history.setting.user"
        const val CONTENT_URI = "adbTools.history.content.uri"
        const val CONTENT_USER = "adbTools.history.content.user"
        const val CONTENT_PROJECTION = "adbTools.history.content.projection"
        const val CONTENT_WHERE = "adbTools.history.content.where"
        const val CONTENT_SORT = "adbTools.history.content.sort"
        const val CONTENT_METHOD = "adbTools.history.content.method"
        const val CONTENT_ARG = "adbTools.history.content.arg"
        const val PERMISSION_PACKAGE = "adbTools.history.permission.package"
        const val PERMISSION_PERMISSION = "adbTools.history.permission.permission"
        const val PERMISSION_USER = "adbTools.history.permission.user"
        const val PACKAGE_ACTION_USER = "adbTools.history.app.action.user"
        const val KEY_EVENT_DELAY = "adbTools.history.keyevent.delay"
        const val KEY_EVENT_DURATION = "adbTools.history.keyevent.duration"
        const val DISPLAY_ID = "adbTools.history.display.id"

        fun intentExtraKey(index: Int): String = "adbTools.history.intent.extraKey.$index"
        fun intentExtraValue(index: Int): String = "adbTools.history.intent.extraValue.$index"
        fun monkeyOptionValue(index: Int): String = "adbTools.history.monkey.optionValue.$index"
        fun inputOptionValue(index: Int): String = "adbTools.history.input.optionValue.$index"
        fun deeplinkQueryKey(index: Int): String = "adbTools.history.deeplink.queryKey.$index"
        fun deeplinkQueryValue(index: Int): String = "adbTools.history.deeplink.queryValue.$index"
        fun contentBindColumn(index: Int): String = "adbTools.history.content.bindColumn.$index"
        fun contentBindValue(index: Int): String = "adbTools.history.content.bindValue.$index"
    }

    private const val HISTORY_SIZE = 20
    private const val PROPERTY_SEPARATOR = "\n"
    private const val MAX_INDEXED_HISTORY_INDEX = 1000

    private val FIXED_KEYS = listOf(
        Keys.APP_APK,
        Keys.APP_INSTALL_USER,
        Keys.INTENT_ACTION,
        Keys.INTENT_DATA,
        Keys.INTENT_MIME,
        Keys.INTENT_CATEGORY,
        Keys.INTENT_COMPONENT,
        Keys.INTENT_PACKAGE,
        Keys.INTENT_FLAGS,
        Keys.INTENT_OPTIONS,
        Keys.DEEPLINK_ACTION,
        Keys.DEEPLINK_SCHEME,
        Keys.DEEPLINK_HOST,
        Keys.DEEPLINK_PATH,
        Keys.DEEPLINK_OPTIONS,
        Keys.DEEPLINK_QUERY,
        Keys.DEVICE_PUSH_FILE,
        Keys.CONNECT_IP,
        Keys.MONKEY_PACKAGE,
        Keys.MONKEY_COUNT,
        Keys.MONKEY_SEED,
        Keys.MONKEY_THROTTLE,
        Keys.MONKEY_OPTIONS,
        Keys.INPUT_X,
        Keys.INPUT_Y,
        Keys.INPUT_X2,
        Keys.INPUT_Y2,
        Keys.INPUT_DURATION,
        Keys.INPUT_KEYS,
        Keys.INPUT_TEXT,
        Keys.INPUT_OPTIONS,
        Keys.WM_SIZE_WIDTH,
        Keys.WM_SIZE_HEIGHT,
        Keys.WM_DENSITY,
        Keys.SETTING_KEY,
        Keys.SETTING_VALUE,
        Keys.SETTING_USER,
        Keys.CONTENT_URI,
        Keys.CONTENT_USER,
        Keys.CONTENT_PROJECTION,
        Keys.CONTENT_WHERE,
        Keys.CONTENT_SORT,
        Keys.CONTENT_METHOD,
        Keys.CONTENT_ARG,
        Keys.PERMISSION_PACKAGE,
        Keys.PERMISSION_PERMISSION,
        Keys.PERMISSION_USER,
        Keys.PACKAGE_ACTION_USER,
        Keys.KEY_EVENT_DELAY,
        Keys.KEY_EVENT_DURATION,
        Keys.DISPLAY_ID,
    )

    private val ALL_HISTORY_KEYS: List<String> by lazy {
        buildList {
            addAll(FIXED_KEYS)
            for (index in 0 until MAX_INDEXED_HISTORY_INDEX) {
                add(Keys.intentExtraKey(index))
                add(Keys.intentExtraValue(index))
                add(Keys.monkeyOptionValue(index))
                add(Keys.inputOptionValue(index))
                add(Keys.deeplinkQueryKey(index))
                add(Keys.deeplinkQueryValue(index))
                add(Keys.contentBindColumn(index))
                add(Keys.contentBindValue(index))
            }
        }
    }

    private class HintComboBoxEditor : BasicComboBoxEditor() {
        override fun createEditorComponent(): JTextField = JBTextField()
    }

    private fun applyEditor(field: TextFieldWithHistory, hint: String?, columns: Int) {
        val editor = HintComboBoxEditor()
        (editor.editorComponent as? JBTextField)?.apply {
            this.columns = columns
            if (hint != null) emptyText.text = hint
        }
        field.setEditor(editor)
        field.setHistorySize(HISTORY_SIZE)
    }

    fun stored(historyKey: String, hint: String? = null, columns: Int = 20): TextFieldWithStoredHistory =
        TextFieldWithStoredHistory(historyKey).also { field ->
            applyEditor(field, hint, columns)
        }

    /**
     * Configures an existing [TextFieldWithHistory] (e.g. the child of a browse button control)
     * to load/persist its history in [PropertiesComponent] under [historyKey].
     */
    fun configureStoredInPlace(
        field: TextFieldWithHistory,
        historyKey: String,
        hint: String? = null,
        columns: Int = 20,
    ) {
        val stored = PropertiesComponent.getInstance().getValue(historyKey)
        if (!stored.isNullOrEmpty()) {
            field.setHistory(stored.split(PROPERTY_SEPARATOR).filter { it.isNotEmpty() })
        }
        applyEditor(field, hint, columns)
    }

    fun record(field: TextFieldWithHistory, historyKey: String? = null) {
        if (field.text.isBlank()) return
        field.addCurrentTextToHistory()
        if (historyKey != null) {
            PropertiesComponent.getInstance().setValue(
                historyKey,
                StringUtil.join(field.history, PROPERTY_SEPARATOR)
            )
        }
    }

    /** Returns every field history key managed by the plugin, including indexed Intent Extra, Monkey option and Content bind keys. */
    fun allHistoryKeys(): List<String> = ALL_HISTORY_KEYS

    fun collectStoredHistory(): Map<String, String> {
        val properties = PropertiesComponent.getInstance()
        return ALL_HISTORY_KEYS.mapNotNull { key ->
            properties.getValue(key)?.let { key to it }
        }.toMap()
    }

    /** Replaces all plugin field histories with [history]; keys absent from it are cleared. */
    fun restoreStoredHistory(history: Map<String, String>) {
        val properties = PropertiesComponent.getInstance()
        ALL_HISTORY_KEYS.forEach { key ->
            val value = history[key]
            if (value != null) {
                properties.setValue(key, value)
            } else if (properties.getValue(key) != null) {
                properties.unsetValue(key)
            }
        }
    }
}
