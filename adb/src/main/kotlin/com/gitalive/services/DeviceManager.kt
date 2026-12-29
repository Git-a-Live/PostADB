package com.gitalive.services

import com.gitalive.domain.AdbConnectResult
import com.gitalive.model.DeviceInfo
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.Service
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.project.Project
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Manages device discovery via the adb CLI (`adb devices -l`) instead of ddmlib.
 * Device enumeration runs exclusively in a coroutine poller; listeners are
 * notified on the EDT only when the device list actually changes.
 */
@Service(Service.Level.PROJECT)
class DeviceManager(private val project: Project) : Disposable, DeviceRegistry {

    companion object {
        private val LOG = logger<DeviceManager>()
        private val WHITESPACE = Regex("\\s+")
        private const val DEVICES_HEADER = "List of devices"
        private const val DAEMON_PREFIX = "*"
        private const val DEVICE_STATE_ONLINE = "device"
        private const val MODEL_PREFIX = "model:"
    }

    private val listeners = CopyOnWriteArrayList<(List<DeviceInfo>) -> Unit>()
    private val selectionListeners = CopyOnWriteArrayList<(DeviceInfo?) -> Unit>()
    /** Application-level critical section shared with all other adb callers (AdbService, presenters). */
    private val adbSection: AdbCriticalSection = AdbCriticalSection.getInstance(project)
    private val conflictMonitor: AdbResourceConflictMonitor = AdbResourceConflictMonitor.getInstance(project)
    @Volatile
    private var currentDevice: DeviceInfo? = null
    @Volatile
    private var lastDevices: List<DeviceInfo> = emptyList()
    @Volatile
    private var disposed = false

    private val pollerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pollMutex = Mutex()
    @Volatile
    private var pollerJob: Job? = null

    override fun getDevices(): List<DeviceInfo> = lastDevices

    override fun getCurrentDevice(): DeviceInfo? = currentDevice

    override fun selectDevice(device: DeviceInfo?) {
        if (currentDevice == device) return
        currentDevice = device
        notifySelectionListeners(device)
    }

    override fun addDeviceChangeListener(listener: (List<DeviceInfo>) -> Unit) {
        val wasEmpty = listeners.isEmpty()
        listeners.add(listener)
        if (wasEmpty) startPoller()
    }

    override fun removeDeviceChangeListener(listener: (List<DeviceInfo>) -> Unit) {
        listeners.remove(listener)
        if (listeners.isEmpty()) stopPoller()
    }

    override fun addDeviceSelectionListener(listener: (DeviceInfo?) -> Unit) {
        selectionListeners.add(listener)
    }

    override fun removeDeviceSelectionListener(listener: (DeviceInfo?) -> Unit) {
        selectionListeners.remove(listener)
    }

    private suspend fun pollDevicesSafely() {
        try {
            pollDevices()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            LOG.warn("Device polling failed", t)
        }
    }

    override suspend fun connectTcp(ip: String): String {
        val output = runAdb("connect", ip)
        // Refresh immediately after a successful connect so the new device is visible before the
        // dialog switches to it, instead of waiting for the next periodic poll.
        if (AdbConnectResult.parse(output) is AdbConnectResult.Connected) {
            pollDevicesSafely()
        }
        return output
    }

    override suspend fun disconnectTcp(serial: String): String {
        val output = runAdb("disconnect", serial)
        // Always refresh: a failed disconnect can also mean the device already left the list.
        pollDevicesSafely()
        return output
    }

    private fun startPoller() {
        if (disposed || pollerJob?.isActive == true) return
        pollerJob = pollerScope.launch {
            while (isActive && !disposed) {
                pollDevicesSafely()
                delay(AdbProcessRunner.Timeouts.DEVICE_POLL_INTERVAL_MS)
            }
        }
    }

    private fun stopPoller() {
        pollerJob?.cancel()
        pollerJob = null
    }

    private fun notifySelectionListeners(device: DeviceInfo?) {
        val application = ApplicationManager.getApplication()
        if (application == null || application.isDispatchThread) {
            invokeSelectionListeners(device)
        } else {
            application.invokeLater { invokeSelectionListeners(device) }
        }
    }

    private fun invokeSelectionListeners(device: DeviceInfo?) {
        selectionListeners.forEach { listener ->
            try {
                listener(device)
            } catch (t: Throwable) {
                LOG.warn("ADB device selection listener failed", t)
            }
        }
    }

    private suspend fun pollDevices() = pollMutex.withLock {
        if (disposed) return@withLock
        val devices = try {
            queryDevices()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            LOG.warn("Device polling failed", e)
            return@withLock
        }
        if (disposed) return@withLock
        if (devices != lastDevices) {
            lastDevices = devices
            ApplicationManager.getApplication().invokeLater { notifyListeners(devices) }
        }
    }

    private fun notifyListeners(devices: List<DeviceInfo>) {
        listeners.forEach { listener ->
            try {
                listener(devices)
            } catch (t: Throwable) {
                LOG.warn("ADB device change listener failed", t)
            }
        }
    }

    /**
     * Parses `adb devices -l` output. Lines look like:
     * `serial device product:xxx model:xxx device:xxx transport_id:1`
     */
    private suspend fun queryDevices(): List<DeviceInfo> {
        val adbPath = AndroidSdkLocator.cachedAdbPath(project.basePath) ?: return emptyList()
        val timeoutSeconds = AdbProcessRunner.Timeouts.DEVICE_POLL_SECONDS
        val result = adbSection.withAdb {
            AdbProcessRunner.run(listOf(adbPath, "devices", "-l"), timeoutSeconds)
        }
        if (result.timedOut) {
            conflictMonitor.requestProbe(result.output)
            throw IOException("adb devices -l timed out after ${timeoutSeconds}s")
        }
        if (result.exitCode != null && result.exitCode != 0) {
            conflictMonitor.requestProbe(result.output)
        } else if (conflictMonitor.current != null) {
            conflictMonitor.requestProbe("")
        }
        return result.output.lineSequence()
            .filter { it.isNotBlank() && !it.startsWith(DEVICES_HEADER) && !it.startsWith(DAEMON_PREFIX) }
            .mapNotNull { line ->
                val parts = line.trim().split(WHITESPACE)
                if (parts.size < 2 || parts[1] != DEVICE_STATE_ONLINE) return@mapNotNull null
                val serial = parts[0]
                val model = parts.firstOrNull { it.startsWith(MODEL_PREFIX) }?.substringAfter(MODEL_PREFIX) ?: ""
                DeviceInfo(serial, model)
            }
            .toList()
    }

    private suspend fun runAdb(vararg args: String): String {
        return try {
            val adbPath = AndroidSdkLocator.cachedAdbPath(project.basePath) ?: return "ERROR: adb not found"
            val timeoutSeconds = AdbProcessRunner.Timeouts.HOST_COMMAND_SECONDS
            val result = adbSection.withAdb {
                AdbProcessRunner.run(listOf(adbPath) + args.toList(), timeoutSeconds)
            }
            val output = result.toAdbOutput(timeoutSeconds)
            if (output.startsWith("ERROR:")) {
                conflictMonitor.requestProbe(result.output)
            } else if (conflictMonitor.current != null) {
                conflictMonitor.requestProbe("")
            }
            output
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            LOG.warn("ADB command failed: ${args.joinToString(" ")}", t)
            "ERROR: ${t.message}"
        }
    }

    override fun dispose() {
        disposed = true
        stopPoller()
        pollerScope.cancel()
        listeners.clear()
        selectionListeners.clear()
    }
}
