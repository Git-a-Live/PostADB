package com.gitalive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.text.MessageFormat
import java.util.Locale
import java.util.ResourceBundle

class MyMessageBundleTest {

    @Test
    fun systemLanguageMapsSupportedLanguagesAndFallsBackToEnglish() {
        assertEquals(Locale.SIMPLIFIED_CHINESE, localeForSystemLanguage("zh"))
        assertEquals(Locale.SIMPLIFIED_CHINESE, localeForSystemLanguage("zh-CN"))
        assertEquals(Locale.SIMPLIFIED_CHINESE, localeForSystemLanguage("ZH-TW"))
        assertEquals(Locale.FRENCH, localeForSystemLanguage("fr"))
        assertEquals(Locale.FRENCH, localeForSystemLanguage("fr-CA"))
        assertEquals(Locale.forLanguageTag("ru"), localeForSystemLanguage("ru"))
        assertEquals(Locale.forLanguageTag("ru"), localeForSystemLanguage("RU-ru"))
        assertEquals(Locale.ENGLISH, localeForSystemLanguage("en"))
        assertEquals(Locale.ENGLISH, localeForSystemLanguage("ja"))
        assertEquals(Locale.ENGLISH, localeForSystemLanguage("ko"))
        assertEquals(Locale.ENGLISH, localeForSystemLanguage(null))
    }

    @Test
    fun builtInLanguageCodesMapToBundledLocales() {
        assertEquals(Locale.ENGLISH, localeForLanguageCode("en"))
        assertEquals(Locale.SIMPLIFIED_CHINESE, localeForLanguageCode("zh"))
        assertEquals(Locale.FRENCH, localeForLanguageCode("fr"))
        assertEquals(Locale.forLanguageTag("ru"), localeForLanguageCode("ru"))
        assertEquals(Locale.ENGLISH, localeForLanguageCode("ja"))
    }

    @Test
    fun localizedBundlesHaveMatchingKeysAndPlaceholders() {
        val control = ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES)
        val locales = listOf(Locale.ENGLISH, Locale.SIMPLIFIED_CHINESE, Locale.FRENCH, Locale.forLanguageTag("ru"))
        val bundles = locales.map { ResourceBundle.getBundle("messages.MyMessageBundle", it, control) }
        val en = bundles.first()
        val placeholderPattern = Regex("\\{\\d+\\}")

        bundles.forEach { bundle ->
            assertEquals(en.keySet(), bundle.keySet())
            en.keySet().forEach { key ->
                assertEquals(
                    "Mismatched placeholders for $key in $bundle",
                    placeholderPattern.findAll(en.getString(key)).map { it.value }.toSet(),
                    placeholderPattern.findAll(bundle.getString(key)).map { it.value }.toSet()
                )
                val template = bundle.getString(key)
                if (placeholderPattern.containsMatchIn(template)) {
                    val args = Array(placeholderPattern.findAll(template).map { it.value }.toSet().size) { "X" }
                    val formatted = MessageFormat.format(template, *args)
                    assertFalse("Unescaped quote breaks formatting for $key in $bundle: $formatted",
                        placeholderPattern.containsMatchIn(formatted))
                    assertTrue(formatted.isNotBlank())
                }
            }
        }
    }

    @Test
    fun sourceCodeMessageKeysExistInAllBundles() {
        val control = ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES)
        val locales = listOf(Locale.ENGLISH, Locale.SIMPLIFIED_CHINESE, Locale.FRENCH, Locale.forLanguageTag("ru"))
        val bundles = locales.map { ResourceBundle.getBundle("messages.MyMessageBundle", it, control) }
        val keyPattern = Regex("\"(adb\\.[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)+)\"")
        // The test runs in the :core module directory; walk up to the Gradle project root, then collect every module's source roots.
        val projectRoot = generateSequence(File("").absoluteFile) { it.parentFile }
            .first { File(it, "settings.gradle.kts").isFile }
        val moduleDirs = projectRoot.listFiles().orEmpty()
            .filter { it.isDirectory && File(it, "src/main/kotlin").isDirectory } + projectRoot
        val sourceRoots = moduleDirs.map { File(it, "src/main/kotlin") }
        val referencedKeys = sourceRoots.asSequence()
            .flatMap { it.walkTopDown() }
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { keyPattern.findAll(it.readText(Charsets.UTF_8)) }
            .map { it.groupValues[1] }
            .toSet()

        assertTrue("No message keys found in $sourceRoots", referencedKeys.isNotEmpty())
        bundles.forEach { bundle ->
            val missing = (referencedKeys - bundle.keySet()).sorted()
            assertTrue("Missing keys in $bundle: $missing", missing.isEmpty())
        }
    }
}
