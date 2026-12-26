package com.gitalive.model

/** A user-saved custom command with an optional remark. */
data class CustomCommand(
    val remark: String,
    val command: String,
)
