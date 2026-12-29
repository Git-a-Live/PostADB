package com.gitalive.services

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.application.PathManager
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.project.Project
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.org.objectweb.asm.ClassReader
import org.jetbrains.org.objectweb.asm.ClassVisitor
import org.jetbrains.org.objectweb.asm.FieldVisitor
import org.jetbrains.org.objectweb.asm.Opcodes
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicReferenceArray
import java.util.jar.JarFile

/**
 * Loads AOSP standard permissions from the highest installed Android SDK platform,
 * falling back to a cached or freshly fetched list from the official Android developer
 * documentation. Outside mainland China only the global site is requested; in a confirmed
 * mainland China environment the global site and the China mirror are requested in parallel
 * and the first successful response wins, cancelling the other request. A mirror response
 * that wins within the tie window still yields to a successful global response.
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
    private const val MAINLAND_OFFICIAL_CONNECT_TIMEOUT_MS = 2_000
    private const val MAINLAND_OFFICIAL_READ_TIMEOUT_MS = 4_000
    private const val MAINLAND_OFFICIAL_TIE_WINDOW_MS = 100L
    private const val ASM_API_VERSION = Opcodes.ASM9
    private val PERMISSION_PATTERN = Regex("android\\.permission\\.[A-Z][A-Z0-9_]*")
    private val MAINLAND_TIME_ZONES = setOf("Asia/Shanghai", "Asia/Chongqing", "Asia/Urumqi", "PRC")
    private val fetchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var cached: List<String>? = null

    @Synchronized
    fun loadLocal(project: Project): List<String> {
        cached?.let { return it }
        val permissions = readFromSdk(project.basePath) ?: readCache().orEmpty()
        if (permissions.isNotEmpty()) cached = permissions
        return permissions
    }

    fun fetchRemoteAsync(modalityState: ModalityState, onReady: (List<String>) -> Unit) {
        fetchScope.launch {
            val permissions = fetchFromOfficialSite().orEmpty()
            if (permissions.isNotEmpty()) {
                cached = permissions
                ApplicationManager.getApplication().invokeLater({ onReady(permissions) }, modalityState)
            }
        }
    }

    internal fun fetchUrls(
        country: String = Locale.getDefault().country,
        timeZone: String = TimeZone.getDefault().id,
    ): List<String> {
        val mainland = country.equals("CN", ignoreCase = true) || timeZone in MAINLAND_TIME_ZONES
        return if (mainland) listOf(GLOBAL_URL, CN_MIRROR_URL) else listOf(GLOBAL_URL)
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

    private suspend fun fetchFromOfficialSite(): List<String>? {
        val urls = fetchUrls()
        val permissions = if (urls.size == 1) {
            fetchPermissions(urls.single(), CONNECT_TIMEOUT_MS, READ_TIMEOUT_MS)
        } else {
            raceMainlandPermissions()
        }
        if (permissions.isNullOrEmpty()) return null
        saveCache(permissions)
        return permissions
    }

    private suspend fun raceMainlandPermissions(): List<String>? {
        val connections = AtomicReferenceArray<HttpURLConnection?>(2)
        val results = Channel<Pair<Int, List<String>?>>(Channel.UNLIMITED)
        val jobs = listOf(
            fetchScope.launch {
                results.trySend(
                    0 to fetchPermissions(
                        GLOBAL_URL,
                        MAINLAND_OFFICIAL_CONNECT_TIMEOUT_MS,
                        MAINLAND_OFFICIAL_READ_TIMEOUT_MS,
                    ) { connections.set(0, it) }
                )
            },
            fetchScope.launch {
                results.trySend(
                    1 to fetchPermissions(CN_MIRROR_URL, CONNECT_TIMEOUT_MS, READ_TIMEOUT_MS) {
                        connections.set(1, it)
                    }
                )
            },
        )
        fun cancelExcept(winnerIndex: Int) {
            for (index in jobs.indices) {
                if (index == winnerIndex) continue
                jobs[index].cancel()
                connections.get(index)?.disconnect()
            }
        }
        try {
            var remaining = jobs.size
            var mirrorFallback: List<String>? = null
            while (remaining > 0) {
                val next = if (mirrorFallback == null) {
                    results.receive()
                } else {
                    withTimeoutOrNull(MAINLAND_OFFICIAL_TIE_WINDOW_MS) { results.receive() }
                }
                if (next == null) {
                    cancelExcept(winnerIndex = 1)
                    return mirrorFallback
                }
                val (index, permissions) = next
                remaining--
                if (permissions.isNullOrEmpty()) {
                    if (mirrorFallback != null) return mirrorFallback
                    continue
                }
                if (index == 0) {
                    cancelExcept(winnerIndex = 0)
                    return permissions
                }
                mirrorFallback = permissions
            }
            return mirrorFallback
        } finally {
            jobs.forEach { it.cancel() }
            results.close()
        }
    }

    private suspend fun fetchPermissions(
        url: String,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        onConnection: (HttpURLConnection) -> Unit = {},
    ): List<String>? = withContext(Dispatchers.IO) {
        val connection = URI.create(url).toURL().openConnection() as HttpURLConnection
        connection.connectTimeout = connectTimeoutMs
        connection.readTimeout = readTimeoutMs
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", "ADBToolsPlugin")
        onConnection(connection)
        if (!isActive) {
            connection.disconnect()
            return@withContext null
        }
        try {
            connection.inputStream.use { stream ->
                parsePermissions(stream.readBytes().toString(Charsets.UTF_8))
            }
        } catch (t: Throwable) {
            if (isActive) LOG.warn("Failed to fetch AOSP permissions from $url", t)
            null
        }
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
