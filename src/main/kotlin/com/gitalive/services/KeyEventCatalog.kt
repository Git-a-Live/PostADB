package com.gitalive.services

import com.gitalive.model.KeyEventItem
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.project.Project
import org.jetbrains.org.objectweb.asm.ClassReader
import org.jetbrains.org.objectweb.asm.ClassVisitor
import org.jetbrains.org.objectweb.asm.FieldVisitor
import org.jetbrains.org.objectweb.asm.Opcodes
import java.io.File
import java.util.jar.JarFile

/**
 * Loads KEYCODE_* constants from the highest installed Android SDK platform at runtime.
 */
object KeyEventCatalog {
    private val LOG = logger<KeyEventCatalog>()
    private const val KEYCODE_PREFIX = "KEYCODE_"
    private const val KEYEVENT_CLASS_ENTRY = "android/view/KeyEvent.class"
    private const val KEYEVENT_FIELD_DESCRIPTOR = "I"
    private const val ASM_API_VERSION = Opcodes.ASM9

    @Volatile
    private var cached: List<KeyEventItem>? = null

    @Synchronized
    fun load(project: Project): List<KeyEventItem> {
        cached?.let { return it }
        val items = try {
            AndroidSdkLocator.findLatestAndroidJar(project.basePath)?.let { readKeycodes(it) }.orEmpty()
        } catch (t: Throwable) {
            LOG.warn("Failed to read KEYCODE constants from Android SDK", t)
            return emptyList()
        }
        // Only cache a successful non-empty catalog; an empty result usually means no Android
        // platform is installed yet, so later calls should retry once the SDK becomes available.
        if (items.isNotEmpty()) cached = items
        return items
    }

    private fun readKeycodes(jarFile: File): List<KeyEventItem> {
        JarFile(jarFile).use { jar ->
            val entry = jar.getJarEntry(KEYEVENT_CLASS_ENTRY) ?: return emptyList()
            val items = mutableListOf<KeyEventItem>()
            jar.getInputStream(entry).use { stream ->
                ClassReader(stream).accept(object : ClassVisitor(ASM_API_VERSION) {
                    override fun visitField(
                        access: Int, name: String?, descriptor: String?, signature: String?, value: Any?
                    ): FieldVisitor? {
                        if (name != null && name.startsWith(KEYCODE_PREFIX) &&
                            descriptor == KEYEVENT_FIELD_DESCRIPTOR && value is Int
                        ) {
                            items += KeyEventItem(name, value)
                        }
                        return super.visitField(access, name, descriptor, signature, value)
                    }
                }, 0)
            }
            return items.sortedBy { it.name }
        }
    }
}
