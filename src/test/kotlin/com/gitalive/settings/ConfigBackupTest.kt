package com.gitalive.settings

import com.gitalive.services.InputHistoryState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ConfigBackupTest {

    @Test
    fun backupArchiveRoundTripsAllConfigurationData() {
        val dir = Files.createTempDirectory("postadb-backup-test-")
        try {
            val settings = AdbToolsSettings.State().apply {
                maxBroadcastHistory = 4
                broadcastHistory = mutableListOf("am broadcast -a X")
                maxDeeplinkHistory = 7
                deeplinkHistory = mutableListOf("am start -a VIEW -d demo://x")
                maxMonkeyHistory = 8
                monkeyHistory = mutableListOf("monkey -p pkg 10")
                maxContentHistory = 3
                contentHistory = mutableListOf("content query --uri content://a")
                maxPermissionHistory = 2
                permissionHistory = mutableListOf("pm grant pkg perm")
                maxInputHistory = 6
                inputHistory = mutableListOf("input tap 1 2")
                maxWmHistory = 5
                wmHistory = mutableListOf("wm size 1080x1920")
                monkeyDefaultIgnoreCrashes = true
                monkeyDefaultIgnoreTimeouts = true
                packageHistory = mutableListOf("com.example.app")
                language = AdbToolsSettings.LANGUAGE_ZH
                customCommands = mutableListOf(
                    AdbToolsSettings.CustomCommandEntry().apply {
                        remark = "list"
                        command = "adb devices"
                    }
                )
            }
            val inputHistory = InputHistoryState.HistoryState().apply {
                entries = mutableListOf(
                    InputHistoryState.HistoryEntry().apply {
                        text = "hello\nworld"
                        timestamp = 1L
                    },
                    InputHistoryState.HistoryEntry().apply {
                        text = "adb"
                        timestamp = 2L
                    },
                )
            }
            val fieldHistory = mapOf(
                "adbTools.history.intent.action" to "android.intent.action.VIEW\nandroid.intent.action.MAIN",
                "adbTools.history.intent.extraKey.2" to "key=value",
                "adbTools.history.content.bindColumn.0" to "name"
            )
            val languages = mapOf("de" to "adb.ok=Fertig\n", "ja" to "adb.ok=OK\n")
            val target = dir.resolve("backup.zip")

            ConfigBackup.write(
                target,
                ConfigBackup.BackupData(settings, inputHistory, fieldHistory, languages)
            )
            val restored = ConfigBackup.read(target)

            assertEquals(4, restored.settings.maxBroadcastHistory)
            assertEquals(listOf("am broadcast -a X"), restored.settings.broadcastHistory)
            assertEquals(7, restored.settings.maxDeeplinkHistory)
            assertEquals(listOf("am start -a VIEW -d demo://x"), restored.settings.deeplinkHistory)
            assertEquals(8, restored.settings.maxMonkeyHistory)
            assertEquals(listOf("monkey -p pkg 10"), restored.settings.monkeyHistory)
            assertEquals(3, restored.settings.maxContentHistory)
            assertEquals(listOf("content query --uri content://a"), restored.settings.contentHistory)
            assertEquals(2, restored.settings.maxPermissionHistory)
            assertEquals(listOf("pm grant pkg perm"), restored.settings.permissionHistory)
            assertEquals(6, restored.settings.maxInputHistory)
            assertEquals(listOf("input tap 1 2"), restored.settings.inputHistory)
            assertEquals(5, restored.settings.maxWmHistory)
            assertEquals(listOf("wm size 1080x1920"), restored.settings.wmHistory)
            assertTrue(restored.settings.monkeyDefaultIgnoreCrashes)
            assertTrue(restored.settings.monkeyDefaultIgnoreTimeouts)
            assertEquals(listOf("com.example.app"), restored.settings.packageHistory)
            assertEquals(AdbToolsSettings.LANGUAGE_ZH, restored.settings.language)
            assertEquals(1, restored.settings.customCommands.size)
            assertEquals("list", restored.settings.customCommands.single().remark)
            assertEquals("adb devices", restored.settings.customCommands.single().command)

            assertEquals(listOf("hello\nworld", "adb"), restored.inputHistory.entries.map { it.text })
            assertEquals(listOf(1L, 2L), restored.inputHistory.entries.map { it.timestamp })
            assertEquals(fieldHistory, restored.fieldHistory)
            assertEquals(languages, restored.languages)
        } finally {
            deleteRecursively(dir)
        }
    }

    @Test
    fun backupArchiveRejectsUnsupportedOrIncompleteArchives() {
        val dir = Files.createTempDirectory("postadb-backup-test-")
        try {
            val unsupported = dir.resolve("unsupported.zip")
            ZipOutputStream(Files.newOutputStream(unsupported)).use { zip ->
                zip.putNextEntry(ZipEntry("manifest.properties"))
                zip.write("format=other\nversion=1\n".toByteArray())
                zip.closeEntry()
            }
            assertThrows(IllegalArgumentException::class.java) { ConfigBackup.read(unsupported) }

            val incomplete = dir.resolve("incomplete.zip")
            ZipOutputStream(Files.newOutputStream(incomplete)).use { zip ->
                zip.putNextEntry(ZipEntry("manifest.properties"))
                zip.write("format=postadb-config\nversion=1\n".toByteArray())
                zip.closeEntry()
            }
            assertThrows(IOException::class.java) { ConfigBackup.read(incomplete) }
        } finally {
            deleteRecursively(dir)
        }
    }

    private fun deleteRecursively(dir: Path) {
        Files.walk(dir).use { stream ->
            stream.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
        }
    }
}
