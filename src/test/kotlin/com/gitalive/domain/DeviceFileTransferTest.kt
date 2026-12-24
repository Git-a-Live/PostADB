package com.gitalive.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceFileTransferTest {

    @Test
    fun remoteTargetJoinsDirectoryAndFileName() {
        assertEquals("/sdcard/Download/a.txt", DeviceFileTransfer.remoteTarget("/sdcard/Download", "a.txt"))
        assertEquals("/sdcard/Download/a.txt", DeviceFileTransfer.remoteTarget("/sdcard/Download/", "a.txt"))
        assertEquals("/sdcard/a b.txt", DeviceFileTransfer.remoteTarget("  /sdcard/  ", "a b.txt"))
    }

    @Test
    fun remoteTargetDefaultsToSdcardForBlankDirectory() {
        assertEquals("/sdcard/a.txt", DeviceFileTransfer.remoteTarget("", "a.txt"))
        assertEquals("/sdcard/a.txt", DeviceFileTransfer.remoteTarget("   ", "a.txt"))
        assertEquals("/sdcard/a.txt", DeviceFileTransfer.remoteTarget(null, "a.txt"))
    }
}
