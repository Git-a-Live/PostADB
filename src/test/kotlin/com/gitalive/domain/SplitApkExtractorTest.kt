package com.gitalive.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SplitApkExtractorTest {

    @Test
    fun extractsSplitApksAndIgnoresMetadata() {
        val tmp = Files.createTempDirectory("adbtools-extractor-test-")
        try {
            val archive = tmp.resolve("sample.apkm")
            ZipOutputStream(Files.newOutputStream(archive)).use { zip ->
                zip.putNextEntry(ZipEntry("base.apk")); zip.write("base".toByteArray()); zip.closeEntry()
                zip.putNextEntry(ZipEntry("splits/split_config.arm64_v8a.apk"))
                zip.write("split".toByteArray()); zip.closeEntry()
                zip.putNextEntry(ZipEntry("apkm-manifest.json")); zip.write("{}".toByteArray()); zip.closeEntry()
                zip.putNextEntry(ZipEntry("__MACOSX/._base.apk")); zip.write("junk".toByteArray()); zip.closeEntry()
            }
            val out = tmp.resolve("out")
            Files.createDirectories(out)
            val apks = SplitApkExtractor.extractApks(archive, out)
            assertEquals(2, apks.size)
            assertEquals("0_base.apk", apks[0].fileName.toString())
            assertEquals("1_split_config.arm64_v8a.apk", apks[1].fileName.toString())
            assertEquals("base", Files.readString(apks[0]))
            assertEquals("split", Files.readString(apks[1]))
        } finally {
            SplitApkExtractor.deleteDirectory(tmp)
        }
    }

    @Test
    fun rejectsBundleToolApkSetAndEmptyArchives() {
        val tmp = Files.createTempDirectory("adbtools-extractor-test-")
        try {
            val bundleTool = tmp.resolve("bundle.apks")
            ZipOutputStream(Files.newOutputStream(bundleTool)).use { zip ->
                zip.putNextEntry(ZipEntry("toc.pb")); zip.write("toc".toByteArray()); zip.closeEntry()
                zip.putNextEntry(ZipEntry("apks/base/master.apk")); zip.write("apk".toByteArray()); zip.closeEntry()
            }
            val out = tmp.resolve("out")
            Files.createDirectories(out)
            try {
                SplitApkExtractor.extractApks(bundleTool, out)
                fail("Expected BundleToolArchiveException")
            } catch (_: SplitApkExtractor.BundleToolArchiveException) {
            }

            val empty = tmp.resolve("empty.apkm")
            ZipOutputStream(Files.newOutputStream(empty)).use { zip ->
                zip.putNextEntry(ZipEntry("manifest.json")); zip.write("{}".toByteArray()); zip.closeEntry()
            }
            assertTrue(SplitApkExtractor.extractApks(empty, out).isEmpty())
        } finally {
            SplitApkExtractor.deleteDirectory(tmp)
        }
    }
}
