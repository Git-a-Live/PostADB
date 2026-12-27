package com.gitalive.services

import com.gitalive.MyMessageBundle
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * Application-scoped coordination for adb, which is a critical resource shared by every open
 * project: the adb binary, the adb server and the attached devices cannot be driven concurrently.
 * Project windows and IDE instances on the same machine share one adb server, so the mutex and
 * the user-action slot are held for the whole application.
 *
 * Two concerns are separated:
 * - [tryAcquireForUserAction] tracks the single user-triggered action. A click arriving while
 *   another user action is still running is rejected with [Acquisition.Busy] instead of being
 *   queued. Background work (polling, switch refresh, directory listing) does not occupy this
 *   slot, so a user action is never rejected because of background adb work.
 * - [withAdb] serializes every actual adb invocation through one non-reentrant mutex. A user
 *   action waits for the running background invocation inside [withAdb] instead of being rejected.
 *
 * The coroutine that owns the mutex carries a [LockToken], so nested adb calls made by that
 * coroutine re-enter instead of deadlocking on the non-reentrant mutex.
 */
@Service(Service.Level.APP)
class AdbCriticalSection {

    /** Identifies the coroutine that currently owns the serialization mutex. */
    private class LockToken(val owner: Any) :
        AbstractCoroutineContextElement(LockToken) {
        companion object Key : CoroutineContext.Key<LockToken>
    }

    sealed interface Acquisition {
        /** The caller owns the user-action slot; [release] must be called when the action finishes. */
        class Acquired internal constructor(
            private val section: AdbCriticalSection,
            private val owner: Any,
        ) : Acquisition {
            fun release() = section.releaseUserAction(owner)
        }

        /** Another user action owns the slot; nothing was started and nothing was queued. */
        data object Busy : Acquisition
    }

    private val userActionOwner = AtomicReference<Any?>(null)
    private val mutex = Mutex()

    @Volatile
    private var lockOwner: Any? = null

    /** True while a user-triggered action owns the slot. */
    val isBusy: Boolean
        get() = userActionOwner.get() != null

    /**
     * Tries to take the user-action slot. Returns [Acquisition.Busy] when another user action is
     * in flight; the action is rejected and must not queue.
     */
    fun tryAcquireForUserAction(): Acquisition {
        val token = Any()
        return if (userActionOwner.compareAndSet(null, token)) {
            Acquisition.Acquired(this, token)
        } else {
            Acquisition.Busy
        }
    }

    /**
     * Runs an adb invocation under the serialization mutex. When the calling coroutine already
     * owns the mutex (nested call from a [withAdb] block), the work runs directly; otherwise it
     * waits for the current holder to finish.
     */
    suspend fun <T> withAdb(block: suspend () -> T): T {
        val currentOwner = lockOwner
        val token = currentCoroutineContext()[LockToken]
        if (currentOwner != null && token?.owner === currentOwner) {
            return block()
        }
        mutex.lock()
        val tokenValue = Any()
        lockOwner = tokenValue
        try {
            return withContext(LockToken(tokenValue)) { block() }
        } finally {
            lockOwner = null
            mutex.unlock()
        }
    }

    /** Busy message shown to users when a user-triggered action is rejected. */
    fun busyMessage(): String = MyMessageBundle.message("adb.status.busy")

    private fun releaseUserAction(owner: Any) {
        userActionOwner.compareAndSet(owner, null)
    }

    companion object {
        /** Returns the application-level instance; [project] is kept for call-site compatibility. */
        @Suppress("UNUSED_PARAMETER")
        fun getInstance(project: Project): AdbCriticalSection = service()
    }
}
