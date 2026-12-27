package com.gitalive.domain

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.zip.ZipFile

/** Extracts split APKs from an APKM/APKS ZIP container for adb install-multiple. */
object SplitApkExtractor {

    class BundleToolArchiveException :
        IllegalArgumentException("bundletool APK set requires bundletool install-apks --apks=<app>.apks")

    fun extractApks(archive: Path, targetDir: Path): List<Path> {
        ZipFile(archive.toFile()).use { zip ->
            val entries = zip.entries().toList()
            if (entries.any { it.name.equals("toc.pb", ignoreCase = true) }) {
                throw BundleToolArchiveException()
            }
            val apkEntries = entries.filter {
                !it.isDirectory &&
                    it.name.endsWith(".apk", ignoreCase = true) &&
                    !it.name.startsWith("__MACOSX/", ignoreCase = true)
            }
            val root = targetDir.toAbsolutePath().normalize()
            return apkEntries.mapIndexed { index, entry ->
                val fileName = entry.name.substringAfterLast('/')
                    .takeIf { it.isNotBlank() && it != "." && it != ".." }
                    ?: "split_$index.apk"
                val output = root.resolve("${index}_$fileName").normalize()
                require(output.startsWith(root)) { "Unsafe APK entry: ${entry.name}" }
                zip.getInputStream(entry).use { input ->
                    Files.copy(input, output, StandardCopyOption.REPLACE_EXISTING)
                }
                output
            }
        }
    }

    fun deleteDirectory(dir: Path) {
        if (!Files.exists(dir)) return
        Files.walk(dir).use { stream ->
            stream.sorted(Comparator.reverseOrder()).forEach { path ->
                runCatching { Files.deleteIfExists(path) }
            }
        }
    }
}
