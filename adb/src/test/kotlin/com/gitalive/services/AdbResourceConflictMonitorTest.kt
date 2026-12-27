package com.gitalive.services

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AdbResourceConflictMonitorTest {

    private class FakeProbe(
        var portListeners: List<AdbConflictDetector.Listener> = emptyList(),
        var clients: List<String> = emptyList(),
    ) : AdbResourceConflictMonitor.Probe {
        var portCalls = 0
        var clientCalls = 0
        override suspend fun portListeners(): List<AdbConflictDetector.Listener> {
            portCalls++
            return portListeners
        }
        override suspend fun externalAdbClients(): List<String> {
            clientCalls++
            return clients
        }
    }

    @Test
    fun foreignListenerOnPortIsReportedEvenWithoutFailingOutput() = runBlocking {
        val probe = FakeProbe(portListeners = listOf(AdbConflictDetector.Listener(5456, "360MobileLink.exe")))
        val monitor = AdbResourceConflictMonitor(probe, Dispatchers.Unconfined)
        val reported = mutableListOf<AdbConflictDetector.Evidence?>()
        monitor.addListener { reported += it }

        val evidence = monitor.refresh()

        assertEquals(AdbConflictDetector.Kind.PORT_HIJACKED, evidence?.kind)
        assertEquals(5456, evidence?.pid)
        assertEquals(listOf(evidence), reported)
        assertEquals(evidence, monitor.current)
    }

    @Test
    fun adbListenerAloneIsNotAConflict() = runBlocking {
        val probe = FakeProbe(portListeners = listOf(AdbConflictDetector.Listener(28244, "adb.exe")))
        val monitor = AdbResourceConflictMonitor(probe, Dispatchers.Unconfined)

        assertNull(monitor.refresh())
        assertNull(monitor.current)
    }

    @Test
    fun failingOutputWithForeignListenerBecomesPortHijacked() = runBlocking {
        val probe = FakeProbe(portListeners = listOf(AdbConflictDetector.Listener(5456, "emulator.exe")))
        val monitor = AdbResourceConflictMonitor(probe, Dispatchers.Unconfined)

        val evidence = monitor.refresh("error: cannot bind 'tcp:5037'\n* failed to start daemon")

        assertEquals(AdbConflictDetector.Kind.PORT_HIJACKED, evidence?.kind)
        assertEquals("emulator.exe", evidence?.processName)
    }

    @Test
    fun daemonFailureWithoutListenerIsReported() = runBlocking {
        val probe = FakeProbe()
        val monitor = AdbResourceConflictMonitor(probe, Dispatchers.Unconfined)

        val evidence = monitor.refresh("cannot connect to daemon at tcp:5037")

        assertEquals(AdbConflictDetector.Kind.DAEMON_START_FAILED, evidence?.kind)
    }

    @Test
    fun longRunningExternalClientIsReportedWhenPortIsClean() = runBlocking {
        val probe = FakeProbe(clients = listOf("adb -s emulator-5554 logcat"))
        val monitor = AdbResourceConflictMonitor(probe, Dispatchers.Unconfined)

        val evidence = monitor.refresh()

        assertEquals(AdbConflictDetector.Kind.EXTERNAL_ADB_CLIENT, evidence?.kind)
        assertEquals("adb -s emulator-5554 logcat", evidence?.detail)
    }

    @Test
    fun cleanHostReportsNull() = runBlocking {
        val probe = FakeProbe()
        val monitor = AdbResourceConflictMonitor(probe, Dispatchers.Unconfined)

        assertNull(monitor.refresh())
        assertNull(monitor.current)
    }

    @Test
    fun evidenceClearsAfterHostRecovers() = runBlocking {
        val probe = FakeProbe(portListeners = listOf(AdbConflictDetector.Listener(5456, "emulator.exe")))
        val monitor = AdbResourceConflictMonitor(probe, Dispatchers.Unconfined)
        val reported = mutableListOf<AdbConflictDetector.Evidence?>()
        monitor.addListener { reported += it }

        monitor.refresh()
        assertEquals(AdbConflictDetector.Kind.PORT_HIJACKED, monitor.current?.kind)

        probe.portListeners = listOf(AdbConflictDetector.Listener(28244, "adb.exe"))
        monitor.refresh()

        assertNull(monitor.current)
        assertEquals(listOf(AdbConflictDetector.Kind.PORT_HIJACKED, null), reported.map { it?.kind })
    }
}
