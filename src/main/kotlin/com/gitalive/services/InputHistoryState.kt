package com.gitalive.services

import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage

/**
 * Persists text input history across IDE sessions.
 * Stored in adb-tools-history.xml in the IDE configuration directory.
 */
@Service
@State(
    name = "AdbToolsInputHistory",
    storages = [Storage("adb-tools-history.xml")]
)
class InputHistoryState : PersistentStateComponent<InputHistoryState.HistoryState> {

    /** Mutable bean with a no-arg constructor so XML deserialization tolerates missing/legacy fields. */
    class HistoryEntry {
        var text: String = ""
        var timestamp: Long = 0L
    }

    class HistoryState {
        var entries: MutableList<HistoryEntry> = mutableListOf()
    }

    private var state = HistoryState()

    override fun getState(): HistoryState = state

    override fun loadState(loadedState: HistoryState) {
        state = HistoryState().apply {
            entries = loadedState.entries
                .filter { it.text.isNotBlank() }
                .take(MAX_RECORDS)
                .toMutableList()
        }
    }

    fun addRecord(text: String) {
        if (text.isBlank()) return
        // Remove duplicate if exists
        state.entries.removeAll { it.text == text }
        state.entries.add(0, HistoryEntry().apply { this.text = text })
        // Keep max 50 records
        if (state.entries.size > MAX_RECORDS) {
            state.entries = state.entries.subList(0, MAX_RECORDS).toMutableList()
        }
    }

    fun getRecords(): List<String> = state.entries.map { it.text }

    fun clear() {
        state.entries.clear()
    }

    companion object {
        private const val MAX_RECORDS = 50
    }
}
