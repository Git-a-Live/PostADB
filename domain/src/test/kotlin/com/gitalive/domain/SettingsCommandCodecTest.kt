package com.gitalive.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsCommandCodecTest {

    @Test
    fun buildsCommandsForAllActions() {
        assertEquals(
            "settings get global animator_duration_scale",
            SettingsCommandCodec.build(
                SettingsFields(action = SettingsAction.GET, namespace = SettingsNamespace.GLOBAL, key = "animator_duration_scale")
            )
        )
        assertEquals(
            "settings put system screen_brightness 150",
            SettingsCommandCodec.build(
                SettingsFields(
                    action = SettingsAction.PUT,
                    namespace = SettingsNamespace.SYSTEM,
                    key = "screen_brightness",
                    value = "150"
                )
            )
        )
        assertEquals(
            "settings delete secure mock_location",
            SettingsCommandCodec.build(
                SettingsFields(action = SettingsAction.DELETE, namespace = SettingsNamespace.SECURE, key = "mock_location")
            )
        )
        assertEquals(
            "settings list secure",
            SettingsCommandCodec.build(SettingsFields(action = SettingsAction.LIST, namespace = SettingsNamespace.SECURE))
        )
    }

    @Test
    fun emitsUserOptionBeforeActionAndQuotesSpecialValues() {
        assertEquals(
            "settings --user 0 get global adb_enabled",
            SettingsCommandCodec.build(
                SettingsFields(
                    action = SettingsAction.GET,
                    namespace = SettingsNamespace.GLOBAL,
                    key = "adb_enabled",
                    user = "0"
                )
            )
        )
        assertEquals(
            "settings put global my_key \"hello world\"",
            SettingsCommandCodec.build(
                SettingsFields(
                    action = SettingsAction.PUT,
                    namespace = SettingsNamespace.GLOBAL,
                    key = "my_key",
                    value = "hello world"
                )
            )
        )
        assertEquals(
            "settings put global my_key \"a\\\"b\"",
            SettingsCommandCodec.build(
                SettingsFields(
                    action = SettingsAction.PUT,
                    namespace = SettingsNamespace.GLOBAL,
                    key = "my_key",
                    value = "a\"b"
                )
            )
        )
    }

    @Test
    fun quotesShellMetacharactersAndEmptyValues() {
        fun put(value: String) = SettingsCommandCodec.build(
            SettingsFields(
                action = SettingsAction.PUT,
                namespace = SettingsNamespace.GLOBAL,
                key = "my_key",
                value = value
            )
        )

        assertEquals("settings put global my_key \"a\\`b\\`c\"", put("a`b`c"))
        assertEquals("settings put global my_key \"a>b\"", put("a>b"))
        assertEquals("settings put global my_key \"(x)\"", put("(x)"))
        assertEquals("settings put global my_key \"~root\"", put("~root"))
        assertEquals("settings put global my_key \"\"", put(""))
        assertEquals("settings put global my_key \"a\\\\b\"", put("a\\b"))
        assertEquals("settings put global my_key \"a\\\$b\"", put("a\$b"))

        val emptyValue = SettingsFields(
            action = SettingsAction.PUT,
            namespace = SettingsNamespace.GLOBAL,
            key = "my_key",
            value = ""
        )
        assertEquals(emptyValue, SettingsCommandCodec.parse(SettingsCommandCodec.build(emptyValue)))

        val special = emptyValue.copy(value = "a`b \$c")
        assertEquals(special, SettingsCommandCodec.parse(SettingsCommandCodec.build(special)))
    }

    @Test
    fun validatesUserField() {
        assertTrue(SettingsCommandCodec.isValidUser(""))
        assertTrue(SettingsCommandCodec.isValidUser(" 0 "))
        assertTrue(SettingsCommandCodec.isValidUser("10"))
        assertTrue(SettingsCommandCodec.isValidUser("current"))
        assertTrue(SettingsCommandCodec.isValidUser("cur"))
        assertFalse(SettingsCommandCodec.isValidUser("user"))
        assertFalse(SettingsCommandCodec.isValidUser("-1"))
        assertFalse(SettingsCommandCodec.isValidUser("0 1"))
        assertFalse(SettingsCommandCodec.isValidUser("CURRENT"))
    }

    @Test
    fun validatesRequiredFields() {
        assertTrue(SettingsCommandCodec.isEmpty(SettingsFields(action = SettingsAction.GET, key = "")))
        assertTrue(SettingsCommandCodec.isEmpty(SettingsFields(action = SettingsAction.DELETE, key = " ")))
        assertTrue(
            SettingsCommandCodec.isEmpty(
                SettingsFields(action = SettingsAction.PUT, key = "", value = "0")
            )
        )
        assertFalse(SettingsCommandCodec.isEmpty(SettingsFields(action = SettingsAction.GET, key = "k")))
        assertFalse(
            SettingsCommandCodec.isEmpty(SettingsFields(action = SettingsAction.PUT, key = "k", value = "0"))
        )
        assertFalse(
            SettingsCommandCodec.isEmpty(SettingsFields(action = SettingsAction.PUT, key = "k", value = " "))
        )
        assertFalse(SettingsCommandCodec.isEmpty(SettingsFields(action = SettingsAction.LIST)))
    }

    @Test
    fun parsesGeneratedCommandsBackToFields() {
        val put = SettingsFields(
            action = SettingsAction.PUT,
            namespace = SettingsNamespace.GLOBAL,
            key = "my_key",
            value = "hello world",
            user = "10"
        )
        assertEquals(put, SettingsCommandCodec.parse(SettingsCommandCodec.build(put)))

        val get = SettingsFields(
            action = SettingsAction.GET,
            namespace = SettingsNamespace.SYSTEM,
            key = "screen_off_timeout"
        )
        assertEquals(get, SettingsCommandCodec.parse(SettingsCommandCodec.build(get)))

        val list = SettingsFields(action = SettingsAction.LIST, namespace = SettingsNamespace.SECURE)
        assertEquals(list, SettingsCommandCodec.parse(SettingsCommandCodec.build(list)))
    }

    @Test
    fun parsesSettingsListOutputIntoKeyValueEntries() {
        val output = "zeta=last\r\nalpha=1\njson={\"a\":\"b=c\"}\nempty=\nblank= \n\n=ignored\nflag\n"
        assertEquals(
            listOf(
                SettingsEntry("alpha", "1"),
                SettingsEntry("blank", " "),
                SettingsEntry("empty", ""),
                SettingsEntry("flag", ""),
                SettingsEntry("json", "{\"a\":\"b=c\"}"),
                SettingsEntry("zeta", "last")
            ),
            SettingsCommandCodec.parseList(output)
        )
        assertTrue(SettingsCommandCodec.parseList("").isEmpty())
    }
}
