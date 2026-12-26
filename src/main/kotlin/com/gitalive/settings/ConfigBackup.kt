package com.gitalive.settings

import com.gitalive.ExternalLanguageRegistry
import com.gitalive.PLUGIN_NAME
import com.gitalive.services.InputHistoryState
import com.gitalive.ui.HistoryFields
import com.intellij.openapi.components.service
import com.intellij.openapi.util.JDOMUtil
import com.intellij.util.xmlb.XmlSerializer
import java.io.IOException
import java.io.StringWriter
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Properties
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Packages and restores all plugin settings, instruction and field histories, and imported language packs
 * as a zip archive.
 */
internal object ConfigBackup {

    private const val MANIFEST_ENTRY = "manifest.properties"
    private const val SETTINGS_ENTRY = "settings.xml"
    private const val INPUT_HISTORY_ENTRY = "input-history.xml"
    private const val FIELD_HISTORY_ENTRY = "field-history.properties"
    private const val LANGUAGES_PREFIX = "languages/"
    private const val FORMAT_NAME = "postadb-config"
    private const val FORMAT_VERSION = 1
    private const val FILE_PREFIX = PLUGIN_NAME
    private const val FILE_TIMESTAMP_PATTERN = "yyyyMMdd-HHmmss"

    class BackupData(
        val settings: AdbToolsSettings.State,
        val inputHistory: InputHistoryState.HistoryState,
        val fieldHistory: Map<String, String>,
        val languages: Map<String, String>,
    )

    /** Creates a zip with the current plugin configuration in [directory] and returns its path. */
    fun createBackup(directory: Path): Path {
        val data = BackupData(
            settings = AdbToolsSettings.getInstance().getState(),
            inputHistory = service<InputHistoryState>().getState(),
            fieldHistory = HistoryFields.collectStoredHistory(),
            languages = ExternalLanguageRegistry.collectImportedFiles(),
        )
        val target = uniqueTarget(directory)
        write(target, data)
        return target
    }

    /** Applies the contents of [source] over the current plugin configuration. */
    fun restoreBackup(source: Path) {
        applyBackup(read(source))
    }

    /** Applies validated backup contents without reading the archive from disk. */
    fun applyBackup(data: BackupData) {
        ExternalLanguageRegistry.restoreImportedFiles(data.languages)
        AdbToolsSettings.getInstance().loadState(data.settings)
        service<InputHistoryState>().loadState(data.inputHistory)
        HistoryFields.restoreStoredHistory(data.fieldHistory)
    }

    fun write(target: Path, data: BackupData) {
        val parent = target.toAbsolutePath().parent
        val temp = Files.createTempFile(parent, "postadb-backup-", ".tmp")
        try {
            ZipOutputStream(Files.newOutputStream(temp)).use { zip ->
                putEntry(zip, MANIFEST_ENTRY, manifestText().toByteArray(StandardCharsets.UTF_8))
                putEntry(
                    zip,
                    SETTINGS_ENTRY,
                    JDOMUtil.write(XmlSerializer.serialize(data.settings)).toByteArray(StandardCharsets.UTF_8)
                )
                putEntry(
                    zip,
                    INPUT_HISTORY_ENTRY,
                    JDOMUtil.write(XmlSerializer.serialize(data.inputHistory)).toByteArray(StandardCharsets.UTF_8)
                )
                putEntry(zip, FIELD_HISTORY_ENTRY, propertiesText(data.fieldHistory).toByteArray(StandardCharsets.UTF_8))
                data.languages.toSortedMap().forEach { (id, content) ->
                    putEntry(zip, "$LANGUAGES_PREFIX$id.properties", content.toByteArray(StandardCharsets.UTF_8))
                }
            }
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temp)
        }
    }

    fun read(source: Path): BackupData {
        ZipFile(source.toFile()).use { zip ->
            val manifest = Properties().apply {
                readerOf(zip, MANIFEST_ENTRY).use { load(it) }
            }
            val supported = manifest.getProperty("format") == FORMAT_NAME &&
                manifest.getProperty("version")?.toIntOrNull() == FORMAT_VERSION
            if (!supported) {
                throw IllegalArgumentException("Unsupported configuration backup")
            }
            val settings = parseXml(loadEntry(zip, SETTINGS_ENTRY), AdbToolsSettings.State::class.java)
            val inputHistory = parseXml(loadEntry(zip, INPUT_HISTORY_ENTRY), InputHistoryState.HistoryState::class.java)
            val fieldHistory = Properties().apply {
                readerOf(zip, FIELD_HISTORY_ENTRY).use { load(it) }
            }.let { properties ->
                properties.stringPropertyNames().associateWith { properties.getProperty(it) }
            }
            if (fieldHistory.keys.any { it !in HistoryFields.allHistoryKeys().toSet() }) {
                throw IllegalArgumentException("Unsupported configuration backup")
            }
            val languages = mutableMapOf<String, String>()
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (entry.isDirectory || !entry.name.startsWith(LANGUAGES_PREFIX)) continue
                val fileName = entry.name.removePrefix(LANGUAGES_PREFIX)
                if (fileName.contains('/') || fileName.contains('\\')) continue
                val id = ExternalLanguageRegistry.languageIdFromFileName(fileName) ?: continue
                languages[id] = zip.getInputStream(entry).reader(StandardCharsets.UTF_8).use { it.readText() }
            }
            return BackupData(settings, inputHistory, fieldHistory, languages)
        }
    }

    private fun <T> parseXml(bytes: ByteArray, type: Class<T>): T =
        try {
            XmlSerializer.deserialize(JDOMUtil.load(bytes), type)
        } catch (e: Exception) {
            throw IllegalArgumentException("Invalid configuration backup", e)
        }

    private fun loadEntry(zip: ZipFile, name: String): ByteArray {
        val entry = zip.getEntry(name) ?: throw IOException("Missing $name in configuration backup")
        return zip.getInputStream(entry).use { it.readBytes() }
    }

    private fun readerOf(zip: ZipFile, name: String) =
        loadEntry(zip, name).inputStream().reader(StandardCharsets.UTF_8)

    private fun uniqueTarget(directory: Path): Path {
        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern(FILE_TIMESTAMP_PATTERN))
        var candidate = directory.resolve("$FILE_PREFIX-config-$stamp.zip")
        var suffix = 2
        while (Files.exists(candidate)) {
            candidate = directory.resolve("$FILE_PREFIX-config-$stamp-$suffix.zip")
            suffix++
        }
        return candidate
    }

    private fun manifestText(): String = propertiesText(
        mapOf(
            "format" to FORMAT_NAME,
            "version" to FORMAT_VERSION.toString(),
            "createdAt" to OffsetDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
        )
    )

    private fun propertiesText(values: Map<String, String>): String {
        val properties = Properties().apply {
            values.forEach { (key, value) -> setProperty(key, value) }
        }
        return StringWriter().use { writer ->
            properties.store(writer, null)
            writer.toString()
        }
    }

    private fun putEntry(zip: ZipOutputStream, name: String, content: ByteArray) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content)
        zip.closeEntry()
    }
}
