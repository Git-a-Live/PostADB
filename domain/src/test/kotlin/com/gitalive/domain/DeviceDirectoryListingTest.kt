package com.gitalive.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceDirectoryListingTest {

    @Test
    fun normalizesDevicePaths() {
        assertEquals("/", DeviceDirectoryListingParser.normalize(null))
        assertEquals("/", DeviceDirectoryListingParser.normalize("  "))
        assertEquals("/", DeviceDirectoryListingParser.normalize("///"))
        assertEquals("/sdcard", DeviceDirectoryListingParser.normalize(" /sdcard/ "))
        assertEquals("/sdcard/Download", DeviceDirectoryListingParser.normalize("sdcard//Download/"))
    }

    @Test
    fun buildsQuotedListCommand() {
        assertEquals("ls -1p '/'", DeviceDirectoryListingParser.listCommand("/"))
        assertEquals(
            "ls -1p '/sdcard/My Files'",
            DeviceDirectoryListingParser.listCommand("/sdcard/My Files/")
        )
        assertEquals(
            "ls -1p '/sdcard/o'\\''brien'",
            DeviceDirectoryListingParser.listCommand("/sdcard/o'brien")
        )
    }

    @Test
    fun joinsChildPaths() {
        assertEquals("/sdcard", DeviceDirectoryListingParser.childPath("/", "sdcard/"))
        assertEquals("/sdcard/Download", DeviceDirectoryListingParser.childPath("/sdcard", "Download"))
        assertEquals("/sdcard/My Files", DeviceDirectoryListingParser.childPath("/sdcard/", "My Files"))
    }

    @Test
    fun parsesOnlyDirectoriesAndSortsCaseInsensitively() {
        val output = "Download/\r\nDCIM/\nnotes.txt\nsdcard/\n.\n..\nDownload/\n"
        val listing = DeviceDirectoryListingParser.parse(output)
        assertNull(listing.error)
        assertEquals(listOf("DCIM", "Download", "sdcard"), listing.directories)
    }

    @Test
    fun emptyOutputIsAnEmptyListing() {
        val listing = DeviceDirectoryListingParser.parse("  \n")
        assertNull(listing.error)
        assertTrue(listing.directories.isEmpty())
    }

    @Test
    fun mapsShellAndAdbErrors() {
        val denied = DeviceDirectoryListingParser.parse("ls: /data: Permission denied\n")
        assertEquals("ls: /data: Permission denied", denied.error)
        assertTrue(denied.directories.isEmpty())

        val missing = DeviceDirectoryListingParser.parse("ERROR: adb not found")
        assertEquals("adb not found", missing.error)

        val timeout = DeviceDirectoryListingParser.parse("ERROR: adb command timed out after 30s")
        assertEquals("adb command timed out after 30s", timeout.error)
    }
}
