package com.gitalive.model

/** A user-saved quick command with an optional remark. */
data class CustomCommand(
    val remark: String,
    val command: String,
)
