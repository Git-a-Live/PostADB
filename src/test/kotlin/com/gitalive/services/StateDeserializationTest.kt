package com.gitalive.services

import com.gitalive.model.CustomCommand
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

    @Test
    fun customCommandsLoadTrimmedDeduplicatedAndCapped() {
        val original = AdbToolsSettings.State().apply {
            customCommands = mutableListOf(
                customEntry(" note ", " adb devices "),
                customEntry("dup", "adb devices"),
                customEntry("blank", "   "),
                customEntry("", "pm list packages"),
            )
        }
        val loaded = XmlSerializer.deserialize(XmlSerializer.serialize(original), AdbToolsSettings.State::class.java)
        val settings = AdbToolsSettings().apply { loadState(loaded) }

        assertEquals(
            listOf(
                CustomCommand("note", "adb devices"),
                CustomCommand("", "pm list packages"),
            ),
            settings.getCustomCommands()
        )

        val overflow = AdbToolsSettings.State().apply {
            customCommands = (0..105).map { customEntry("n$it", "cmd-$it") }.toMutableList()
        }
        val capped = AdbToolsSettings().apply {
            loadState(
                XmlSerializer.deserialize(
                    XmlSerializer.serialize(overflow),
                    AdbToolsSettings.State::class.java
                )
            )
        }
        assertEquals(AdbToolsSettings.MAX_CUSTOM_COMMANDS, capped.getCustomCommands().size)
    }

    @Test
    fun customCommandsSaveDuplicateLimitAndDelete() {
        val settings = AdbToolsSettings()
        assertEquals(
            AdbToolsSettings.CustomCommandSaveResult.SAVED,
            settings.saveCustomCommand(" first ", " adb devices ")
        )
        assertEquals(listOf(CustomCommand("first", "adb devices")), settings.getCustomCommands())
        assertEquals(
            AdbToolsSettings.CustomCommandSaveResult.DUPLICATE,
            settings.saveCustomCommand("other", "adb devices ")
        )
        assertEquals(1, settings.getCustomCommands().size)

        (1 until AdbToolsSettings.MAX_CUSTOM_COMMANDS).forEach { index ->
            assertEquals(
                AdbToolsSettings.CustomCommandSaveResult.SAVED,
                settings.saveCustomCommand("", "cmd-$index")
            )
        }
        assertEquals(
            AdbToolsSettings.CustomCommandSaveResult.LIMIT_REACHED,
            settings.saveCustomCommand("", "one-more")
        )
        assertEquals(AdbToolsSettings.MAX_CUSTOM_COMMANDS, settings.getCustomCommands().size)

        settings.deleteCustomCommands(listOf("adb devices", "cmd-1"))
        assertEquals(
            AdbToolsSettings.MAX_CUSTOM_COMMANDS - 2,
            settings.getCustomCommands().size
        )
    }

    private fun customEntry(remark: String, command: String): AdbToolsSettings.CustomCommandEntry =
        AdbToolsSettings.CustomCommandEntry().apply {
            this.remark = remark
            this.command = command
        }
}
