package com.gitalive.services

import com.gitalive.settings.AdbToolsSettings
import com.intellij.util.xmlb.XmlSerializer
import org.jdom.Element
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StateDeserializationTest {

    @Test
    fun inputHistoryStateLoadsLegacyEmptyEntries() {
        val root = Element("component").apply { name = "AdbToolsInputHistory" }
        val entries = Element("option").apply { setAttribute("name", "entries") }
        entries.addContent(Element("list").apply {
            addContent(Element("HistoryEntry"))
            addContent(Element("HistoryEntry"))
        })
        root.addContent(entries)

        val loaded = XmlSerializer.deserialize(root, InputHistoryState.HistoryState::class.java)
        val history = InputHistoryState().apply { loadState(loaded) }

        assertTrue(history.getRecords().isEmpty())
    }

    @Test
    fun settingsStateLoadsMissingFieldsWithDefaults() {
        val root = Element("component").apply { name = "AdbToolsSettings" }

        val loaded = XmlSerializer.deserialize(root, AdbToolsSettings.State::class.java)
        val settings = AdbToolsSettings().apply { loadState(loaded) }

        assertEquals(AdbToolsSettings.DEFAULT_MAX_HISTORY, settings.maxIntentHistory)
        assertEquals(AdbToolsSettings.DEFAULT_MAX_HISTORY, settings.maxDeeplinkHistory)
        assertTrue(settings.getIntentHistory().isEmpty())
        assertTrue(settings.getDeeplinkHistory().isEmpty())
    }
}
