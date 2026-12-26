package com.gitalive

import com.intellij.openapi.application.PathManager
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.Collections
import java.util.Enumeration
import java.nio.file.Files
import java.nio.file.Path
import java.text.MessageFormat
import java.util.Locale
import java.util.Properties
import java.util.ResourceBundle

internal const val BUNDLE = "messages.MyMessageBundle"
internal val NO_FALLBACK_CONTROL: ResourceBundle.Control = ResourceBundle.Control.getNoFallbackControl(
    ResourceBundle.Control.FORMAT_PROPERTIES
)

/**
 * Stores and resolves user-imported language resources without modifying the plugin distribution.
 */
object ExternalLanguageRegistry {

    private const val DIRECTORY = "postADB/languages"
    private const val EXTENSION = ".properties"
    private val LANGUAGE_ID = Regex("[a-z0-9_-]+")

    private class PropertiesBundle(private val values: Properties) : ResourceBundle() {
        override fun handleGetObject(key: String): Any? = values[key]
        override fun getKeys(): Enumeration<String> = Collections.enumeration(values.stringPropertyNames())
    }

    /** Normalizes an imported file name to a safe lower-case language id. */
    fun languageIdFromFileName(fileName: String): String? {
        val name = fileName.substringBeforeLast('.', missingDelimiterValue = "")
        val id = name.lowercase(Locale.ROOT)
        return id.takeIf { name.isNotEmpty() && fileName.endsWith(EXTENSION, ignoreCase = true) && LANGUAGE_ID.matches(it) }
    }

    fun directory(): Path = Path.of(PathManager.getConfigPath(), DIRECTORY)

    fun listLanguages(): List<String> = runCatching {
        val dir = directory()
        if (!Files.isDirectory(dir)) return@runCatching emptyList()
        Files.newDirectoryStream(dir, "*.properties").use { stream ->
            stream.mapNotNull { languageIdFromFileName(it.fileName.toString()) }
                .distinct()
                .sorted()
        }
    }.getOrDefault(emptyList())

    fun loadBundle(languageId: String): ResourceBundle? {
        val safeId = languageIdFromFileName("$languageId$EXTENSION") ?: return null
        val file = directory().resolve("$safeId$EXTENSION")
        return runCatching {
            if (!Files.isRegularFile(file)) return@runCatching null
            Files.newBufferedReader(file, StandardCharsets.UTF_8).use { reader ->
                PropertiesBundle(Properties().apply { load(reader) })
            }
        }.getOrNull()
    }

    /** Parses a UTF-8 properties file and validates known message keys and MessageFormat templates. */
    fun importFile(source: Path): Result<String> {
        val id = languageIdFromFileName(source.fileName.toString())
            ?: return Result.failure(IllegalArgumentException("Unsupported file name: ${source.fileName}"))
        val values = runCatching {
            InputStreamReader(Files.newInputStream(source), StandardCharsets.UTF_8).use { reader ->
                Properties().apply { load(reader) }
            }
        }.getOrElse { return Result.failure(it) }
        val knownKeys = ResourceBundle.getBundle(BUNDLE, Locale.ROOT, NO_FALLBACK_CONTROL).keySet()
        if (values.stringPropertyNames().none { it in knownKeys }) {
            return Result.failure(IllegalArgumentException("No recognized message keys in ${source.fileName}"))
        }
        for (key in values.stringPropertyNames()) {
            val template = values.getProperty(key)
            try {
                MessageFormat.format(template)
            } catch (e: IllegalArgumentException) {
                return Result.failure(
                    IllegalArgumentException("Invalid message format for $key: ${e.message}", e)
                )
            }
        }
        return runCatching {
            val target = directory().resolve("$id$EXTENSION")
            Files.createDirectories(target.parent)
            InputStreamReader(Files.newInputStream(source), StandardCharsets.UTF_8).use { reader ->
                Files.newBufferedWriter(target, StandardCharsets.UTF_8).use { writer ->
                    reader.copyTo(writer)
                }
            }
            id
        }
    }

    /** Returns all imported language files keyed by language id. */
    fun collectImportedFiles(): Map<String, String> {
        val dir = directory()
        if (!Files.isDirectory(dir)) return emptyMap()
        return Files.newDirectoryStream(dir, "*$EXTENSION").use { stream ->
            stream.mapNotNull { file ->
                if (!Files.isRegularFile(file)) return@mapNotNull null
                val id = languageIdFromFileName(file.fileName.toString()) ?: return@mapNotNull null
                id to Files.readString(file, StandardCharsets.UTF_8)
            }.toList().toMap()
        }
    }

    /** Replaces the imported language files with [files]; existing imported files not present are removed. */
    fun restoreImportedFiles(files: Map<String, String>) {
        val dir = directory()
        Files.createDirectories(dir)
        Files.newDirectoryStream(dir, "*$EXTENSION").use { stream ->
            stream.forEach { Files.deleteIfExists(it) }
        }
        files.forEach { (id, content) ->
            val safeId = languageIdFromFileName("$id$EXTENSION") ?: return@forEach
            Files.writeString(dir.resolve("$safeId$EXTENSION"), content, StandardCharsets.UTF_8)
        }
    }

    /** Returns an editable UTF-8 template based on a built-in resource bundle. */
    fun builtInTemplate(languageCode: String): String? {
        val resource = when (languageCode) {
            "en" -> "messages/MyMessageBundle.properties"
            "zh", "fr", "ru" -> "messages/MyMessageBundle_${languageCode}.properties"
            else -> return null
        }
        val stream = ExternalLanguageRegistry::class.java.classLoader.getResourceAsStream(resource) ?: return null
        val body = stream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
        return buildString {
            append("# $PLUGIN_NAME language resource template (base: $languageCode)\n")
            append("# Rename to <id>.properties, translate the values, then import it in Settings | Other Settings | $PLUGIN_NAME.\n")
            append("# Untranslated keys fall back to English.\n\n")
            append(body)
        }
    }

    /** Combines an optional imported overlay with a built-in bundle, preferring overlay values. */
    fun overlayBundle(base: ResourceBundle, overlay: ResourceBundle?): ResourceBundle =
        if (overlay == null) base else object : ResourceBundle() {
            override fun handleGetObject(key: String): Any? =
                if (overlay.containsKey(key)) overlay.getObject(key) else base.getObject(key)

            override fun getKeys(): Enumeration<String> =
                Collections.enumeration(base.keySet() + overlay.keySet())
        }
}
