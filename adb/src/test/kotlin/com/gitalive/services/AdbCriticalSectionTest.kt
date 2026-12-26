package com.gitalive.services

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class AdbCriticalSectionTest {

    @Test
    fun userActionSlotRejectsSecondActionUntilReleased() {
        val section = AdbCriticalSection()
        val first = section.tryAcquireForUserAction() as AdbCriticalSection.Acquisition.Acquired
        assertTrue(section.isBusy)
        assertEquals(AdbCriticalSection.Acquisition.Busy, section.tryAcquireForUserAction())

        first.release()
        assertFalse(section.isBusy)
        val second = section.tryAcquireForUserAction() as AdbCriticalSection.Acquisition.Acquired
        assertTrue(section.isBusy)
        second.release()
        assertFalse(section.isBusy)
    }

    @Test
    fun releasingStaleAcquisitionDoesNotClearNewHolder() {
        val section = AdbCriticalSection()
        val first = section.tryAcquireForUserAction() as AdbCriticalSection.Acquisition.Acquired
        first.release()
        val second = section.tryAcquireForUserAction() as AdbCriticalSection.Acquisition.Acquired

        // A cancelled previous action releasing late must not free the slot owned by the new action.
        first.release()
        assertTrue(section.isBusy)
        assertEquals(AdbCriticalSection.Acquisition.Busy, section.tryAcquireForUserAction())

        second.release()
        assertFalse(section.isBusy)
    }

    @Test
    fun backgroundWithAdbDoesNotOccupyUserActionSlot() = runBlocking {
        val section = AdbCriticalSection()
        var release = false
        val background = async(Dispatchers.Default) {
            section.withAdb {
                while (!release) delay(10)
            }
        }
        delay(100)
        // A running background adb call must not reject a user action; the action waits inside withAdb.
        val acquisition = section.tryAcquireForUserAction() as AdbCriticalSection.Acquisition.Acquired
        assertTrue(section.isBusy)
        acquisition.release()
        release = true
        withTimeout(2_000) { background.await() }
    }

    @Test
    fun nestedWithAdbReentersInsteadOfDeadlocking() = runBlocking {
        val section = AdbCriticalSection()
        val result = withTimeout(2_000) {
            section.withAdb {
                // Models listDirectories: outer withAdb wraps a call that reaches AdbService.withAdb.
                section.withAdb { "inner" }
            }
        }
        assertEquals("inner", result)
    }

    @Test
    fun nestedWithAdbReentersAcrossDispatcherSwitch() = runBlocking {
        val section = AdbCriticalSection()
        val result = withTimeout(2_000) {
            section.withAdb {
                withContext(Dispatchers.IO) {
                    section.withAdb { "io" }
                }
            }
        }
        assertEquals("io", result)
    }

    @Test
    fun concurrentWithAdbCallsNeverOverlap() = runBlocking {
        val section = AdbCriticalSection()
        val inFlight = AtomicInteger(0)
        val maxInFlight = AtomicInteger(0)
        val workers = (1..8).map {
            async(Dispatchers.Default) {
                section.withAdb {
                    val current = inFlight.incrementAndGet()
                    maxInFlight.accumulateAndGet(current) { a, b -> maxOf(a, b) }
                    delay(20)
                    inFlight.decrementAndGet()
                }
            }
        }
        withTimeout(5_000) { workers.forEach { it.await() } }
        assertEquals(1, maxInFlight.get())
    }
}
