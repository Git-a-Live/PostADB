package com.gitalive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.StringReader
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.Collections
import java.util.Enumeration
import java.util.ListResourceBundle
import java.util.Properties
import java.util.ResourceBundle

class ExternalLanguageRegistryTest {

    @Test
    fun languageIdFromFileNameValidatesSafeIds() {
        assertEquals("ja", ExternalLanguageRegistry.languageIdFromFileName("ja.properties"))
        assertEquals("zh-tw", ExternalLanguageRegistry.languageIdFromFileName("zh-TW.properties"))
        assertEquals("en", ExternalLanguageRegistry.languageIdFromFileName("en.PROPERTIES"))
        assertNull(ExternalLanguageRegistry.languageIdFromFileName("../evil.properties"))
        assertNull(ExternalLanguageRegistry.languageIdFromFileName("my.lang.properties"))
        assertNull(ExternalLanguageRegistry.languageIdFromFileName("noextension"))
        assertNull(ExternalLanguageRegistry.languageIdFromFileName(""))
    }

    @Test
    fun overlayBundleOverridesBaseAndFallsBackForMissingKeys() {
        val base = object : ListResourceBundle() {
            override fun getContents(): Array<Array<Any>> = arrayOf(
                arrayOf("a.tab.remote", "Remote"),
                arrayOf("a.status.noDevice", "No device")
            )
        }
        val overlay = Properties().apply { setProperty("a.tab.remote", "远程控制") }
        val overlayBundle = object : ResourceBundle() {
            override fun handleGetObject(key: String): Any? = overlay[key]
            override fun getKeys(): Enumeration<String> =
                Collections.enumeration(overlay.stringPropertyNames())
        }

        val combined = ExternalLanguageRegistry.overlayBundle(base, overlayBundle)
        assertEquals("远程控制", combined.getString("a.tab.remote"))
        assertEquals("No device", combined.getString("a.status.noDevice"))
        assertTrue(combined.keySet().containsAll(listOf("a.tab.remote", "a.status.noDevice")))
    }

    @Test
    fun builtInTemplatesAreCompleteAndParseable() {
        val expectedKeys = ResourceBundle.getBundle(
            "messages.MyMessageBundle",
            java.util.Locale.ENGLISH,
            ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES)
        ).keySet()

        listOf("en", "zh", "fr", "ru").forEach { code ->
            val template = ExternalLanguageRegistry.builtInTemplate(code)
            assertTrue("Missing template for $code", template != null)
            assertTrue("Missing header for $code", template!!.startsWith("# ADBToolsWithGUI language resource template"))
            val parsed = Properties().apply { load(StringReader(template)) }
            assertEquals("Template keys mismatch for $code", expectedKeys, parsed.stringPropertyNames())
        }
        assertNull(ExternalLanguageRegistry.builtInTemplate("ja"))
    }

    @Test
    fun importFileRejectsInvalidMessageFormatTemplates() {
        val dir = Files.createTempDirectory("adb-language-import")
        val file = dir.resolve("broken_sample.properties")
        try {
            Files.writeString(file, "adb.status.failed=Broken {0\n", StandardCharsets.UTF_8)
            val result = ExternalLanguageRegistry.importFile(file)
            assertTrue("Expected invalid template to be rejected", result.isFailure)
            assertTrue(
                result.exceptionOrNull()?.message?.contains("Invalid message format for adb.status.failed") == true
            )
        } finally {
            Files.deleteIfExists(file)
            Files.deleteIfExists(dir)
        }
    }
}
