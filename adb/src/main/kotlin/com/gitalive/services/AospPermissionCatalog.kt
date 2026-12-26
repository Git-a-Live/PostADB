package com.gitalive.services

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.PathManager
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.project.Project
import org.jetbrains.org.objectweb.asm.ClassReader
import org.jetbrains.org.objectweb.asm.ClassVisitor
import org.jetbrains.org.objectweb.asm.FieldVisitor
import org.jetbrains.org.objectweb.asm.Opcodes
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.util.Locale
import java.util.TimeZone
import java.util.jar.JarFile

/**
 * Loads AOSP standard permissions from the highest installed Android SDK platform,
 * falling back to a cached or freshly fetched list from the official Chinese developer mirror.
 */
object AospPermissionCatalog {
    private val LOG = logger<AospPermissionCatalog>()
    private const val PERMISSION_CLASS_ENTRY = "android/Manifest\$permission.class"
    private const val STRING_DESCRIPTOR = "Ljava/lang/String;"
    private const val AOSP_PERMISSION_PREFIX = "android.permission."
    private const val GLOBAL_URL = "https://developer.android.com/reference/android/Manifest.permission"
    private const val CN_MIRROR_URL = "https://developer.android.google.cn/reference/android/Manifest.permission"
    private const val CACHE_SUBDIR = "adbtools"
    private const val CACHE_FILENAME = "aosp-permissions.txt"
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 15_000
    private const val ASM_API_VERSION = Opcodes.ASM9
    private val PERMISSION_PATTERN = Regex("android\\.permission\\.[A-Z][A-Z0-9_]*")
    private val MAINLAND_TIME_ZONES = setOf("Asia/Shanghai", "Asia/Chongqing", "Asia/Urumqi", "PRC")

    @Volatile
    private var cached: List<String>? = null

    @Synchronized
    fun loadLocal(project: Project): List<String> {
        cached?.let { return it }
        val permissions = readFromSdk(project.basePath) ?: readCache().orEmpty()
        if (permissions.isNotEmpty()) cached = permissions
        return permissions
    }

    fun fetchRemoteAsync(onReady: (List<String>) -> Unit) {
        ApplicationManager.getApplication().executeOnPooledThread {
            val permissions = fetchFromOfficialSite().orEmpty()
            if (permissions.isNotEmpty()) {
                cached = permissions
                ApplicationManager.getApplication().invokeLater { onReady(permissions) }
            }
        }
    }

    internal fun preferredUrls(
        country: String = Locale.getDefault().country,
        timeZone: String = TimeZone.getDefault().id,
    ): List<String> {
        val mainland = country.equals("CN", ignoreCase = true) || timeZone in MAINLAND_TIME_ZONES
        return if (mainland) listOf(CN_MIRROR_URL, GLOBAL_URL) else listOf(GLOBAL_URL, CN_MIRROR_URL)
    }

    private fun readFromSdk(basePath: String?): List<String>? =
        try {
            AndroidSdkLocator.findLatestAndroidJar(basePath)
                ?.let { readPermissions(it) }
                ?.takeIf { it.isNotEmpty() }
        } catch (t: Throwable) {
            LOG.warn("Failed to read AOSP permissions from Android SDK", t)
            null
        }

    private fun cacheFile(): File =
        PathManager.getSystemDir().resolve(CACHE_SUBDIR).resolve(CACHE_FILENAME).toFile()

    private fun readCache(): List<String>? =
        try {
            cacheFile().takeIf { it.isFile }
                ?.readLines(Charsets.UTF_8)
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.takeIf { it.isNotEmpty() }
        } catch (t: Throwable) {
            LOG.warn("Failed to read cached AOSP permissions", t)
            null
        }

    internal fun parsePermissions(html: String): List<String> =
        PERMISSION_PATTERN.findAll(html)
            .map { it.value }
            .toSet()
            .sorted()

    private fun fetchFromOfficialSite(): List<String>? {
        for (url in preferredUrls()) {
            val permissions = try {
                val connection = URI.create(url).toURL().openConnection() as HttpURLConnection
                connection.connectTimeout = CONNECT_TIMEOUT_MS
                connection.readTimeout = READ_TIMEOUT_MS
                connection.instanceFollowRedirects = true
                connection.setRequestProperty("User-Agent", "ADBToolsPlugin")
                connection.inputStream.use { stream ->
                    parsePermissions(stream.readBytes().toString(Charsets.UTF_8))
                }
            } catch (t: Throwable) {
                LOG.warn("Failed to fetch AOSP permissions from $url", t)
                continue
            }
            if (permissions.isNotEmpty()) {
                saveCache(permissions)
                return permissions
            }
        }
        return null
    }

    private fun saveCache(permissions: List<String>) {
        try {
            val file = cacheFile()
            file.parentFile.mkdirs()
            file.writeText(permissions.joinToString("\n"), Charsets.UTF_8)
        } catch (t: Throwable) {
            LOG.warn("Failed to cache AOSP permissions", t)
        }
    }

    internal fun readPermissions(jarFile: File): List<String> {
        JarFile(jarFile).use { jar ->
            val entry = jar.getJarEntry(PERMISSION_CLASS_ENTRY) ?: return emptyList()
            val names = mutableListOf<String>()
            jar.getInputStream(entry).use { stream ->
                ClassReader(stream).accept(object : ClassVisitor(ASM_API_VERSION) {
                    override fun visitField(
                        access: Int, name: String?, descriptor: String?, signature: String?, value: Any?
                    ): FieldVisitor? {
                        if (name != null && descriptor == STRING_DESCRIPTOR &&
                            value is String && value.startsWith(AOSP_PERMISSION_PREFIX)
                        ) {
                            names += value
                        }
                        return super.visitField(access, name, descriptor, signature, value)
                    }
                }, 0)
            }
            return names.sorted()
        }
    }
}
