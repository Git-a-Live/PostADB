package com.gitalive.services

import com.intellij.openapi.diagnostic.logger
import java.io.File
import java.util.Properties
import java.util.concurrent.ConcurrentHashMap

/**
 * Resolves Android SDK and ADB executable locations consistently across services:
 * project local.properties -> ANDROID_HOME -> ANDROID_SDK_ROOT.
 */
object AndroidSdkLocator {

    private val LOG = logger<AndroidSdkLocator>()

    private const val LOCAL_PROPERTIES = "local.properties"
    private const val SDK_DIR = "sdk.dir"
    private const val ANDROID_HOME = "ANDROID_HOME"
    private const val ANDROID_SDK_ROOT = "ANDROID_SDK_ROOT"
    private const val PLATFORM_TOOLS_DIR = "platform-tools"
    private const val ADB = "adb"
    private const val ADB_EXE = "adb.exe"
    private const val ANDROID_PLATFORMS_DIR = "platforms"
    private const val ANDROID_API_PREFIX = "android-"
    private const val ANDROID_JAR = "android.jar"
    private const val OS_NAME_PROPERTY = "os.name"
    private const val WINDOWS_OS_MARKER = "win"
    private val API_VERSION_PATTERN = Regex("^\\d+(?:\\.\\d+)?")

    /** Resolved adb paths keyed by project base path; entries are re-resolved once removed from disk. */
    private val adbPathCache = ConcurrentHashMap<String, String>()

    fun sdkHome(basePath: String?, env: Map<String, String> = System.getenv()): File? {
        if (!basePath.isNullOrBlank()) {
            val localProperties = File(basePath, LOCAL_PROPERTIES)
            if (localProperties.isFile) {
                try {
                    val props = Properties()
                    localProperties.inputStream().use { props.load(it) }
                    props.getProperty(SDK_DIR)
                        ?.takeIf { it.isNotBlank() }
                        ?.let { return File(it) }
                } catch (t: Throwable) {
                    LOG.warn("Failed to read $LOCAL_PROPERTIES for SDK path", t)
                }
            }
        }
        return listOf(ANDROID_HOME, ANDROID_SDK_ROOT)
            .firstNotNullOfOrNull { env[it]?.takeIf { value -> value.isNotBlank() } }
            ?.let(::File)
    }

    suspend fun adbPath(basePath: String?, env: Map<String, String> = System.getenv()): String? {
        sdkHome(basePath, env)?.let { sdkRoot ->
            listOf(
                File(sdkRoot, "$PLATFORM_TOOLS_DIR/$ADB_EXE"),
                File(sdkRoot, "$PLATFORM_TOOLS_DIR/$ADB")
            ).firstOrNull { it.isFile }?.let { return it.absolutePath }
        }
        return findAdbOnPath()
    }

    /** Cached [adbPath] for repeated invocations from the same project base path. */
    suspend fun cachedAdbPath(basePath: String?): String? {
        val key = basePath.orEmpty()
        adbPathCache[key]?.let { cached -> if (File(cached).isFile) return cached }
        val resolved = adbPath(basePath) ?: return null
        adbPathCache[key] = resolved
        return resolved
    }

    fun findLatestAndroidJar(basePath: String?, env: Map<String, String> = System.getenv()): File? {
        val sdkHome = sdkHome(basePath, env) ?: return null
        val platforms = File(sdkHome, ANDROID_PLATFORMS_DIR).listFiles() ?: return null
        return platforms.asSequence()
            .filter { it.isDirectory && it.name.startsWith(ANDROID_API_PREFIX) }
            .mapNotNull { dir ->
                val version = API_VERSION_PATTERN.find(dir.name.removePrefix(ANDROID_API_PREFIX))?.value
                    ?: return@mapNotNull null
                val api = version.toDoubleOrNull() ?: return@mapNotNull null
                val jar = File(dir, ANDROID_JAR)
                if (jar.isFile) api to jar else null
            }
            .maxByOrNull { it.first }
            ?.second
    }

    private suspend fun findAdbOnPath(): String? {
        return try {
            val osName = System.getProperty(OS_NAME_PROPERTY).lowercase()
            val lookupCommand = if (osName.contains(WINDOWS_OS_MARKER)) "where" else "which"
            val result = AdbProcessRunner.run(
                listOf(lookupCommand, ADB),
                AdbProcessRunner.Timeouts.WHERE_LOOKUP_SECONDS
            )
            if (result.timedOut) {
                null
            } else {
                result.output.lineSequence()
                    .map { it.trim() }
                    .firstOrNull { it.isNotEmpty() && File(it).exists() }
            }
        } catch (_: Exception) {
            null
        }
    }
}
