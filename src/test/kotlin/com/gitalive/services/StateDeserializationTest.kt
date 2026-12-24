package com.gitalive.services

import com.gitalive.settings.AdbToolsSettings
import com.intellij.util.xmlb.XmlSerializer
import org.jdom.Element
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        assertEquals(AdbToolsSettings.DEFAULT_MAX_HISTORY, settings.maxMonkeyHistory)
        assertTrue(settings.getIntentHistory().isEmpty())
        assertTrue(settings.getDeeplinkHistory().isEmpty())
        assertTrue(settings.getMonkeyHistory().isEmpty())
        assertFalse(settings.monkeyDefaultIgnoreCrashes)
        assertFalse(settings.monkeyDefaultIgnoreTimeouts)
        assertEquals(AdbToolsSettings.LANGUAGE_AUTO, settings.languageCode)
    }

    @Test
    fun settingsStateLoadsAndNormalizesLanguage() {
        val root = Element("component").apply { name = "AdbToolsSettings" }
        root.addContent(Element("option").apply {
            setAttribute("name", "language")
            setAttribute("value", "ZH")
        })

        val loaded = XmlSerializer.deserialize(root, AdbToolsSettings.State::class.java)
        val settings = AdbToolsSettings().apply { loadState(loaded) }

        assertEquals(AdbToolsSettings.LANGUAGE_ZH, settings.languageCode)

        settings.setLanguage("xx")
        assertEquals(AdbToolsSettings.LANGUAGE_AUTO, settings.languageCode)

        settings.setLanguage("FR")
        assertEquals(AdbToolsSettings.LANGUAGE_FR, settings.languageCode)

        settings.setLanguage("ru")
        assertEquals(AdbToolsSettings.LANGUAGE_RU, settings.languageCode)
    }

    @Test
    fun customCommandsLoadTrimmedDeduplicatedAndCapped() {
        val root = Element("component").apply { name = "AdbToolsSettings" }
        val entries = (1..(AdbToolsSettings.MAX_CUSTOM_COMMANDS + 5)).map { "  dumpsys service$it  " } +
            listOf("dumpsys service1", " ", "")
        root.addContent(Element("option").apply {
            setAttribute("name", "customCommands")
            addContent(Element("list").apply {
                entries.forEach { addContent(Element("option").apply { setAttribute("value", it) }) }
            })
        })
        root.addContent(Element("option").apply {
            setAttribute("name", "customCommandHistory")
            addContent(Element("list").apply {
                addContent(Element("option").apply { setAttribute("value", "  dumpsys battery  ") })
            })
        })

        val loaded = XmlSerializer.deserialize(root, AdbToolsSettings.State::class.java)
        val settings = AdbToolsSettings().apply { loadState(loaded) }
        assertEquals(AdbToolsSettings.MAX_CUSTOM_COMMANDS, settings.getCustomCommands().size)
        assertEquals("dumpsys service1", settings.getCustomCommands().first())
        assertEquals(listOf("dumpsys battery"), settings.getCustomCommandHistory())

        settings.addCustomCommand(" am start -a X ")
        assertEquals("am start -a X", settings.getCustomCommands().first())
        settings.removeCustomCommand("am start -a X")
        assertTrue(settings.getCustomCommands().none { it == "am start -a X" })
    }

    @Test
    fun monkeyHistoryLoadsTrimmedDeduplicatedAndCapped() {
        val root = Element("component").apply { name = "AdbToolsSettings" }
        root.addContent(Element("option").apply {
            setAttribute("name", "maxMonkeyHistory")
            setAttribute("value", "2")
        })
        root.addContent(Element("option").apply {
            setAttribute("name", "monkeyHistory")
            addContent(Element("list").apply {
                listOf("monkey -v 100", "monkey -v 200", "monkey -v 100", " ").forEach {
                    addContent(Element("option").apply { setAttribute("value", it) })
                }
            })
        })

        val loaded = XmlSerializer.deserialize(root, AdbToolsSettings.State::class.java)
        val settings = AdbToolsSettings().apply { loadState(loaded) }
        assertEquals(2, settings.maxMonkeyHistory)
        assertEquals(listOf("monkey -v 100", "monkey -v 200"), settings.getMonkeyHistory())

        settings.addMonkeyHistory("monkey -v 300")
        assertEquals(listOf("monkey -v 300", "monkey -v 100"), settings.getMonkeyHistory())
    }

    @Test
    fun monkeyDefaultFlagsLoadAndPersist() {
        val root = Element("component").apply { name = "AdbToolsSettings" }
        root.addContent(Element("option").apply {
            setAttribute("name", "monkeyDefaultIgnoreCrashes")
            setAttribute("value", "true")
        })
        root.addContent(Element("option").apply {
            setAttribute("name", "monkeyDefaultIgnoreTimeouts")
            setAttribute("value", "false")
        })

        val loaded = XmlSerializer.deserialize(root, AdbToolsSettings.State::class.java)
        val settings = AdbToolsSettings().apply { loadState(loaded) }
        assertTrue(settings.monkeyDefaultIgnoreCrashes)
        assertFalse(settings.monkeyDefaultIgnoreTimeouts)

        settings.setMonkeyDefaultIgnoreCrashes(false)
        settings.setMonkeyDefaultIgnoreTimeouts(true)
        assertFalse(settings.monkeyDefaultIgnoreCrashes)
        assertTrue(settings.monkeyDefaultIgnoreTimeouts)
    }
}
