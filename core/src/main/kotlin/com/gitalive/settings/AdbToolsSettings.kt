package com.gitalive.settings

import com.gitalive.ExternalLanguageRegistry
import com.gitalive.model.CustomCommand
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.service
import java.util.Locale

/**
 * Application-level persisted settings and command history for PostADB.
 */
@State(name = "AdbToolsSettings", storages = [Storage("adbToolsSettings.xml")])
@Service(Service.Level.APP)
class AdbToolsSettings : PersistentStateComponent<AdbToolsSettings.State> {

    companion object {
        const val DEFAULT_MAX_HISTORY = 10
        const val MIN_HISTORY = 1
        const val MAX_HISTORY = 30
        const val MAX_PACKAGE_HISTORY = 20
        const val MAX_MODULE_COMMAND_HISTORY = 20
        const val MAX_CUSTOM_COMMANDS = 100

        const val LANGUAGE_AUTO = "auto"
        const val LANGUAGE_EN = "en"
        const val LANGUAGE_ZH = "zh"
        const val LANGUAGE_FR = "fr"
        const val LANGUAGE_RU = "ru"
        private val SUPPORTED_LANGUAGES = setOf(
            LANGUAGE_AUTO, LANGUAGE_EN, LANGUAGE_ZH, LANGUAGE_FR, LANGUAGE_RU
        )

        private fun normalizeStoredLanguage(code: String?): String =
            code?.trim()?.lowercase(Locale.ROOT) ?: LANGUAGE_AUTO

        private fun sanitizeCommands(commands: List<String?>, limit: Int): MutableList<String> =
            commands.asSequence()
                .mapNotNull { it?.trim() }
                .filter { it.isNotBlank() }
                .distinct()
                .take(limit)
                .toMutableList()

        fun getInstance(): AdbToolsSettings = service()
    }

    /** Mutable bean with a no-arg constructor so XML serialization tolerates missing fields. */
    class CustomCommandEntry {
        var remark: String = ""
        var command: String = ""
    }

    enum class CustomCommandSaveResult { SAVED, DUPLICATE, LIMIT_REACHED }

    /**
     * Persisted field names retain the legacy broadcast-oriented names so existing
     * adbToolsSettings.xml files load without migration.
     */
    class State {
        var maxBroadcastHistory: Int = DEFAULT_MAX_HISTORY
        var broadcastHistory: MutableList<String> = mutableListOf()
        var maxDeeplinkHistory: Int = DEFAULT_MAX_HISTORY
        var deeplinkHistory: MutableList<String> = mutableListOf()
        var maxMonkeyHistory: Int = DEFAULT_MAX_HISTORY
        var monkeyHistory: MutableList<String> = mutableListOf()
        var monkeyDefaultIgnoreCrashes: Boolean = false
        var monkeyDefaultIgnoreTimeouts: Boolean = false
        var packageHistory: MutableList<String> = mutableListOf()
        var contentHistory: MutableList<String> = mutableListOf()
        var permissionHistory: MutableList<String> = mutableListOf()
        var inputHistory: MutableList<String> = mutableListOf()
        var keyHistory: MutableList<String> = mutableListOf()
        var wmHistory: MutableList<String> = mutableListOf()
        var settingsHistory: MutableList<String> = mutableListOf()
        var maxContentHistory: Int = DEFAULT_MAX_HISTORY
        var maxPermissionHistory: Int = DEFAULT_MAX_HISTORY
        var maxInputHistory: Int = DEFAULT_MAX_HISTORY
        var maxKeyHistory: Int = DEFAULT_MAX_HISTORY
        var maxWmHistory: Int = DEFAULT_MAX_HISTORY
        var maxSettingsHistory: Int = DEFAULT_MAX_HISTORY
        var customCommands: MutableList<CustomCommandEntry> = mutableListOf()
        var language: String = LANGUAGE_AUTO
    }

    private var state = State()

    override fun getState(): State = state

    override fun loadState(loaded: State) {
        val loadedBroadcastHistory = loaded.broadcastHistory.orEmpty()
        val loadedDeeplinkHistory = loaded.deeplinkHistory.orEmpty()
        val loadedMonkeyHistory = loaded.monkeyHistory.orEmpty()
        state = State().apply {
            maxBroadcastHistory = loaded.maxBroadcastHistory.coerceIn(MIN_HISTORY, MAX_HISTORY)
            // Deduplicate identical entries (keep first occurrence) and enforce the cap.
            broadcastHistory = loadedBroadcastHistory
                .filter { it.isNotBlank() }
                .distinct()
                .take(maxBroadcastHistory)
                .toMutableList()
            maxDeeplinkHistory = loaded.maxDeeplinkHistory.coerceIn(MIN_HISTORY, MAX_HISTORY)
            deeplinkHistory = loadedDeeplinkHistory
                .filter { it.isNotBlank() }
                .distinct()
                .take(maxDeeplinkHistory)
                .toMutableList()
            maxMonkeyHistory = loaded.maxMonkeyHistory.coerceIn(MIN_HISTORY, MAX_HISTORY)
            monkeyHistory = loadedMonkeyHistory
                .filter { it.isNotBlank() }
                .distinct()
                .take(maxMonkeyHistory)
                .toMutableList()
            monkeyDefaultIgnoreCrashes = loaded.monkeyDefaultIgnoreCrashes
            monkeyDefaultIgnoreTimeouts = loaded.monkeyDefaultIgnoreTimeouts
            packageHistory = loaded.packageHistory
                .filter { it.isNotBlank() }
                .distinct()
                .take(MAX_PACKAGE_HISTORY)
                .toMutableList()
            maxContentHistory = loaded.maxContentHistory.coerceIn(MIN_HISTORY, MAX_HISTORY)
            contentHistory = sanitizeCommands(loaded.contentHistory.orEmpty(), maxContentHistory)
            maxPermissionHistory = loaded.maxPermissionHistory.coerceIn(MIN_HISTORY, MAX_HISTORY)
            permissionHistory = sanitizeCommands(loaded.permissionHistory.orEmpty(), maxPermissionHistory)
            maxInputHistory = loaded.maxInputHistory.coerceIn(MIN_HISTORY, MAX_HISTORY)
            inputHistory = sanitizeCommands(loaded.inputHistory.orEmpty(), maxInputHistory)
            maxKeyHistory = loaded.maxKeyHistory.coerceIn(MIN_HISTORY, MAX_HISTORY)
            keyHistory = sanitizeCommands(loaded.keyHistory.orEmpty(), maxKeyHistory)
            maxWmHistory = loaded.maxWmHistory.coerceIn(MIN_HISTORY, MAX_HISTORY)
            wmHistory = sanitizeCommands(loaded.wmHistory.orEmpty(), maxWmHistory)
            maxSettingsHistory = loaded.maxSettingsHistory.coerceIn(MIN_HISTORY, MAX_HISTORY)
            settingsHistory = sanitizeCommands(loaded.settingsHistory.orEmpty(), maxSettingsHistory)
            customCommands = sanitizeCustomCommands(loaded.customCommands.orEmpty())
            language = normalizeStoredLanguage(loaded.language)
        }
    }

    private fun sanitizeCustomCommands(entries: List<CustomCommandEntry>): MutableList<CustomCommandEntry> =
        entries.asSequence()
            .map { entry ->
                CustomCommandEntry().apply {
                    remark = entry.remark.orEmpty().trim()
                    command = entry.command.orEmpty().trim()
                }
            }
            .filter { it.command.isNotEmpty() }
            .distinctBy { it.command }
            .take(MAX_CUSTOM_COMMANDS)
            .toMutableList()

    val languageCode: String
        get() = state.language.takeIf {
            it in SUPPORTED_LANGUAGES || it in ExternalLanguageRegistry.listLanguages()
        } ?: LANGUAGE_AUTO

    fun setLanguage(code: String) {
        state.language = normalizeStoredLanguage(code)
    }

    val maxIntentHistory: Int
        get() = state.maxBroadcastHistory.coerceIn(MIN_HISTORY, MAX_HISTORY)

    fun setMaxIntentHistory(max: Int) {
        state.maxBroadcastHistory = max.coerceIn(MIN_HISTORY, MAX_HISTORY)
        trimHistory()
    }

    /** Records a sent intent command; an identical existing record is merged (moved to newest) instead of duplicated. */
    fun addIntentHistory(command: String) {
        if (command.isBlank()) return
        state.broadcastHistory.removeAll { it == command }
        state.broadcastHistory.add(0, command)
        trimHistory()
    }

    fun getIntentHistory(): List<String> = state.broadcastHistory.toList()

    val maxDeeplinkHistory: Int
        get() = state.maxDeeplinkHistory.coerceIn(MIN_HISTORY, MAX_HISTORY)

    fun setMaxDeeplinkHistory(max: Int) {
        state.maxDeeplinkHistory = max.coerceIn(MIN_HISTORY, MAX_HISTORY)
        trimHistory()
    }

    /** Records a launched deeplink command; identical records are merged (moved to newest). */
    fun addDeeplinkHistory(command: String) {
        if (command.isBlank()) return
        state.deeplinkHistory.removeAll { it == command }
        state.deeplinkHistory.add(0, command)
        trimHistory()
    }

    fun getDeeplinkHistory(): List<String> = state.deeplinkHistory.toList()

    val maxMonkeyHistory: Int
        get() = state.maxMonkeyHistory.coerceIn(MIN_HISTORY, MAX_HISTORY)

    fun setMaxMonkeyHistory(max: Int) {
        state.maxMonkeyHistory = max.coerceIn(MIN_HISTORY, MAX_HISTORY)
        trimHistory()
    }

    /** Records a launched monkey command; identical records are merged (moved to newest). */
    fun addMonkeyHistory(command: String) {
        if (command.isBlank()) return
        state.monkeyHistory.removeAll { it == command }
        state.monkeyHistory.add(0, command)
        trimHistory()
    }

    fun getMonkeyHistory(): List<String> = state.monkeyHistory.toList()

    val monkeyDefaultIgnoreCrashes: Boolean
        get() = state.monkeyDefaultIgnoreCrashes

    fun setMonkeyDefaultIgnoreCrashes(enabled: Boolean) {
        state.monkeyDefaultIgnoreCrashes = enabled
    }

    val monkeyDefaultIgnoreTimeouts: Boolean
        get() = state.monkeyDefaultIgnoreTimeouts

    fun setMonkeyDefaultIgnoreTimeouts(enabled: Boolean) {
        state.monkeyDefaultIgnoreTimeouts = enabled
    }

    fun getPackageHistory(): List<String> = state.packageHistory.toList()

    fun addPackageHistory(packageName: String) {
        if (packageName.isBlank()) return
        state.packageHistory.remove(packageName)
        state.packageHistory.add(0, packageName)
        while (state.packageHistory.size > MAX_PACKAGE_HISTORY) {
            state.packageHistory.removeAt(state.packageHistory.lastIndex)
        }
    }

    val maxContentHistory: Int
        get() = state.maxContentHistory.coerceIn(MIN_HISTORY, MAX_HISTORY)

    fun setMaxContentHistory(max: Int) {
        state.maxContentHistory = max.coerceIn(MIN_HISTORY, MAX_HISTORY)
        trimHistory()
    }

    fun getContentHistory(): List<String> = state.contentHistory.toList()

    fun addContentHistory(command: String) = addModuleHistory(state.contentHistory, command, maxContentHistory)

    val maxPermissionHistory: Int
        get() = state.maxPermissionHistory.coerceIn(MIN_HISTORY, MAX_HISTORY)

    fun setMaxPermissionHistory(max: Int) {
        state.maxPermissionHistory = max.coerceIn(MIN_HISTORY, MAX_HISTORY)
        trimHistory()
    }

    fun getPermissionHistory(): List<String> = state.permissionHistory.toList()

    fun addPermissionHistory(command: String) = addModuleHistory(state.permissionHistory, command, maxPermissionHistory)

    val maxInputHistory: Int
        get() = state.maxInputHistory.coerceIn(MIN_HISTORY, MAX_HISTORY)

    fun setMaxInputHistory(max: Int) {
        state.maxInputHistory = max.coerceIn(MIN_HISTORY, MAX_HISTORY)
        trimHistory()
    }

    fun getInputHistory(): List<String> = state.inputHistory.toList()

    fun addInputHistory(command: String) = addModuleHistory(state.inputHistory, command, maxInputHistory)

    val maxKeyHistory: Int
        get() = state.maxKeyHistory.coerceIn(MIN_HISTORY, MAX_HISTORY)

    fun setMaxKeyHistory(max: Int) {
        state.maxKeyHistory = max.coerceIn(MIN_HISTORY, MAX_HISTORY)
        trimHistory()
    }

    fun getKeyHistory(): List<String> = state.keyHistory.toList()

    fun addKeyHistory(command: String) = addModuleHistory(state.keyHistory, command, maxKeyHistory)

    val maxWmHistory: Int
        get() = state.maxWmHistory.coerceIn(MIN_HISTORY, MAX_HISTORY)

    fun setMaxWmHistory(max: Int) {
        state.maxWmHistory = max.coerceIn(MIN_HISTORY, MAX_HISTORY)
        trimHistory()
    }

    fun getWmHistory(): List<String> = state.wmHistory.toList()

    fun addWmHistory(command: String) = addModuleHistory(state.wmHistory, command, maxWmHistory)

    val maxSettingsHistory: Int
        get() = state.maxSettingsHistory.coerceIn(MIN_HISTORY, MAX_HISTORY)

    fun setMaxSettingsHistory(max: Int) {
        state.maxSettingsHistory = max.coerceIn(MIN_HISTORY, MAX_HISTORY)
        trimHistory()
    }

    fun getSettingsHistory(): List<String> = state.settingsHistory.toList()

    fun addSettingsHistory(command: String) = addModuleHistory(state.settingsHistory, command, maxSettingsHistory)

    fun getCustomCommands(): List<CustomCommand> =
        state.customCommands.map { CustomCommand(remark = it.remark, command = it.command) }

    /**
     * Saves a new custom command at the top of the list.
     * An existing record with the same command text blocks the save; reaching [MAX_CUSTOM_COMMANDS]
     * also blocks the save and leaves deletion to the user.
     */
    fun saveCustomCommand(remark: String, command: String): CustomCommandSaveResult {
        val trimmedCommand = command.trim()
        if (state.customCommands.any { it.command == trimmedCommand }) {
            return CustomCommandSaveResult.DUPLICATE
        }
        if (state.customCommands.size >= MAX_CUSTOM_COMMANDS) {
            return CustomCommandSaveResult.LIMIT_REACHED
        }
        state.customCommands.add(
            0,
            CustomCommandEntry().apply {
                this.remark = remark.trim()
                this.command = trimmedCommand
            }
        )
        return CustomCommandSaveResult.SAVED
    }

    fun deleteCustomCommands(commands: Collection<String>) {
        if (commands.isEmpty()) return
        val targets = commands.toSet()
        state.customCommands.removeAll { it.command in targets }
    }

    private fun addModuleHistory(target: MutableList<String>, command: String, max: Int) {
        val trimmed = command.trim()
        if (trimmed.isEmpty()) return
        target.remove(trimmed)
        target.add(0, trimmed)
        trimToSize(target, max)
    }

    private fun trimHistory() {
        trimToSize(state.broadcastHistory, maxIntentHistory)
        trimToSize(state.deeplinkHistory, maxDeeplinkHistory)
        trimToSize(state.monkeyHistory, maxMonkeyHistory)
        trimToSize(state.contentHistory, maxContentHistory)
        trimToSize(state.permissionHistory, maxPermissionHistory)
        trimToSize(state.inputHistory, maxInputHistory)
        trimToSize(state.keyHistory, maxKeyHistory)
        trimToSize(state.wmHistory, maxWmHistory)
        trimToSize(state.settingsHistory, maxSettingsHistory)
    }

    private fun trimToSize(history: MutableList<String>, max: Int) {
        while (history.size > max) {
            history.removeAt(history.lastIndex)
        }
    }
}
