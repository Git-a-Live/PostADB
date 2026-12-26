package com.gitalive.services

/** Opens a command in an IDE terminal tab without collecting its output in the plugin. */
interface TerminalLauncher {
    suspend fun resolveAdbPath(): String?
    fun executeInNewTab(title: String, command: String)
}
