package com.gitalive.services

import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Application-scoped monitor for ADB resources held by processes outside this IDE. Probes run on
 * [Probe] and are debounced so a burst of adb failures triggers one check. Listeners are invoked
 * on the calling probe thread; UI listeners hop to the EDT themselves.
 *
 * The monitor only reports; it never kills processes or restarts the adb server.
 */
@Service(Service.Level.APP)
class AdbResourceConflictMonitor {

    /** Host probing, replaceable in tests. */
    interface Probe {
        suspend fun portListeners(): List<AdbConflictDetector.Listener>
        suspend fun externalAdbClients(): List<String>
    }

    private object HostProbe : Probe {
        override suspend fun portListeners(): List<AdbConflictDetector.Listener> =
            AdbConflictDetector.listenersOnPort()

        override suspend fun externalAdbClients(): List<String> =
            AdbConflictDetector.externalAdbClients()
    }

    constructor() : this(HostProbe, Dispatchers.IO)

    constructor(probe: Probe, dispatcher: CoroutineDispatcher) {
        this.probe = probe
        scope = CoroutineScope(SupervisorJob() + dispatcher)
    }

    private val probe: Probe
    private val scope: CoroutineScope
    private val listeners = CopyOnWriteArrayList<(AdbConflictDetector.Evidence?) -> Unit>()

    @Volatile
    var current: AdbConflictDetector.Evidence? = null
        private set

    private var probeJob: Job? = null

    /**
     * Runs a probe after [DEBOUNCE_MS]. [adbOutput] is the failing output that triggered the
     * check; when it names a specific conflict it is taken as-is, otherwise the host state is
     * probed.
     */
    fun requestProbe(adbOutput: String = "") {
        synchronized(this) {
            probeJob?.cancel()
            probeJob = scope.launch {
                delay(DEBOUNCE_MS)
                refresh(adbOutput)
            }
        }
    }

    /** Runs a probe immediately and publishes the result. */
    suspend fun refresh(adbOutput: String = ""): AdbConflictDetector.Evidence? {
        val evidence = findEvidence(adbOutput)
        current = evidence
        listeners.forEach { listener -> runCatching { listener(evidence) } }
        return evidence
    }

    private suspend fun findEvidence(adbOutput: String): AdbConflictDetector.Evidence? {
        val portListeners = probe.portListeners()
        AdbConflictDetector.detect(adbOutput, portListeners)?.let { return it }
        portListeners.firstOrNull { !AdbConflictDetector.isAdb(it.processName) }?.let { foreign ->
            return AdbConflictDetector.Evidence(
                kind = AdbConflictDetector.Kind.PORT_HIJACKED,
                processName = foreign.processName,
                pid = foreign.pid,
            )
        }
        return probe.externalAdbClients().firstOrNull()?.let { commandLine ->
            AdbConflictDetector.Evidence(
                kind = AdbConflictDetector.Kind.EXTERNAL_ADB_CLIENT,
                detail = commandLine,
            )
        }
    }

    fun addListener(listener: (AdbConflictDetector.Evidence?) -> Unit) {
        listeners += listener
    }

    fun removeListener(listener: (AdbConflictDetector.Evidence?) -> Unit) {
        listeners -= listener
    }

    companion object {
        private const val DEBOUNCE_MS = 300L

        fun getInstance(project: Project): AdbResourceConflictMonitor = service()
    }
}
