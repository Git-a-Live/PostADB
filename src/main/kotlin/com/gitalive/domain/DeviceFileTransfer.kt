package com.gitalive.domain

/** Remote path rules for pushing local files to the connected device. */
object DeviceFileTransfer {

    const val DEFAULT_REMOTE_DIR = "/sdcard/"

    /** Joins a device directory (defaulting to /sdcard/) with the local file name. */
    fun remoteTarget(remoteDir: String?, localFileName: String): String {
        val dir = remoteDir?.trim().orEmpty().ifEmpty { DEFAULT_REMOTE_DIR }
        val separator = if (dir.endsWith("/")) "" else "/"
        return dir + separator + localFileName
    }
}
