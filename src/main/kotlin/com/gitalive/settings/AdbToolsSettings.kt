package com.gitalive.settings

import com.gitalive.ExternalLanguageRegistry
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.service
import java.util.Locale

/**
 * Application-level persisted settings and command history for ADBToolsWithGUI.
 */
@State(name = "AdbToolsSettings", storages = [Storage("adbToolsSettings.xml")])
@Service(Service.Level.APP)
class AdbToolsSettings : PersistentStateComponent<AdbToolsSettings.State> {

    companion object {
        const val DEFAULT_MAX_HISTORY = 10
        const val MIN_HISTORY = 1
        const val MAX_HISTORY = 30
        const val MAX_PACKAGE_HISTORY = 20
        const val MAX_CUSTOM_COMMANDS = 20
        const val MAX_CUSTOM_COMMAND_HISTORY = 20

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
        var customCommands: MutableList<String> = mutableListOf()
        var customCommandHistory: MutableList<String> = mutableListOf()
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
            customCommands = sanitizeCommands(loaded.customCommands.orEmpty(), MAX_CUSTOM_COMMANDS)
            customCommandHistory = sanitizeCommands(
                loaded.customCommandHistory.orEmpty(),
                MAX_CUSTOM_COMMAND_HISTORY
            )
            language = normalizeStoredLanguage(loaded.language)
        }
    }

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

    fun getCustomCommands(): List<String> = state.customCommands.toList()

    fun addCustomCommand(command: String) {
        val trimmed = command.trim()
        if (trimmed.isEmpty()) return
        state.customCommands.remove(trimmed)
        state.customCommands.add(0, trimmed)
        while (state.customCommands.size > MAX_CUSTOM_COMMANDS) {
            state.customCommands.removeAt(state.customCommands.lastIndex)
        }
    }

    fun removeCustomCommand(command: String) {
        state.customCommands.remove(command)
    }

    fun getCustomCommandHistory(): List<String> = state.customCommandHistory.toList()

    fun addCustomCommandHistory(command: String) {
        val trimmed = command.trim()
        if (trimmed.isEmpty()) return
        state.customCommandHistory.remove(trimmed)
        state.customCommandHistory.add(0, trimmed)
        while (state.customCommandHistory.size > MAX_CUSTOM_COMMAND_HISTORY) {
            state.customCommandHistory.removeAt(state.customCommandHistory.lastIndex)
        }
    }

    private fun trimHistory() {
        val maxIntent = maxIntentHistory
        while (state.broadcastHistory.size > maxIntent) {
            state.broadcastHistory.removeAt(state.broadcastHistory.lastIndex)
        }
        val maxDeeplink = maxDeeplinkHistory
        while (state.deeplinkHistory.size > maxDeeplink) {
            state.deeplinkHistory.removeAt(state.deeplinkHistory.lastIndex)
        }
        val maxMonkey = maxMonkeyHistory
        while (state.monkeyHistory.size > maxMonkey) {
            state.monkeyHistory.removeAt(state.monkeyHistory.lastIndex)
        }
    }
}
