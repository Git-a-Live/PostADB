package com.gitalive.services

import org.jetbrains.org.objectweb.asm.ClassWriter
import org.jetbrains.org.objectweb.asm.Opcodes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream

class AospPermissionCatalogTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun fetchUrlsIncludeChinaMirrorOnlyForMainlandSignals() {
        val cnLocale = AospPermissionCatalog.fetchUrls("CN", "America/Los_Angeles")
        assertTrue(cnLocale.first().contains("developer.android.com"))
        assertEquals(2, cnLocale.size)
        assertTrue(cnLocale.last().contains("developer.android.google.cn"))

        val cnZone = AospPermissionCatalog.fetchUrls("US", "Asia/Shanghai")
        assertTrue(cnZone.first().contains("developer.android.com"))
        assertEquals(2, cnZone.size)
        assertTrue(cnZone.last().contains("developer.android.google.cn"))
    }

    @Test
    fun fetchUrlsOutsideMainlandNeverUseChinaMirror() {
        val urls = AospPermissionCatalog.fetchUrls("US", "America/Los_Angeles")
        assertEquals(1, urls.size)
        assertTrue(urls.single().contains("developer.android.com"))
    }

    @Test
    fun parsePermissionsExtractsSortedUniqueAospNames() {
        val html = """
            <html><body>
            <a href="#">android.permission.CAMERA</a>
            <a href="#">android.permission.POST_NOTIFICATIONS</a>
            <a href="#">android.permission.CAMERA</a>
            <span>com.example.CUSTOM_PERMISSION</span>
            <span>android.permission.lowercase_name</span>
            </body></html>
        """.trimIndent()
        assertEquals(
            listOf("android.permission.CAMERA", "android.permission.POST_NOTIFICATIONS"),
            AospPermissionCatalog.parsePermissions(html)
        )
    }

    @Test
    fun readPermissionsReadsStringConstantsFromAndroidJar() {
        val jar = File(tempFolder.root, "android.jar")
        val writer = ClassWriter(0)
        val access = Opcodes.ACC_PUBLIC or Opcodes.ACC_STATIC or Opcodes.ACC_FINAL
        writer.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, "android/Manifest\$permission", null, "java/lang/Object", null)
        writer.visitField(access, "CAMERA", "Ljava/lang/String;", null, "android.permission.CAMERA").visitEnd()
        writer.visitField(access, "RECORD_AUDIO", "Ljava/lang/String;", null, "android.permission.RECORD_AUDIO").visitEnd()
        writer.visitField(access, "CUSTOM", "Ljava/lang/String;", null, "com.example.CUSTOM").visitEnd()
        writer.visitField(access, "INT_VALUE", "I", null, 1).visitEnd()
        writer.visitEnd()

        JarOutputStream(jar.outputStream()).use { out ->
            out.putNextEntry(JarEntry("android/Manifest\$permission.class"))
            out.write(writer.toByteArray())
            out.closeEntry()
        }

        assertEquals(
            listOf("android.permission.CAMERA", "android.permission.RECORD_AUDIO"),
            AospPermissionCatalog.readPermissions(jar)
        )
    }
}
