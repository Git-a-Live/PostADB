package com.gitalive.ui

import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages

/** Shared yes/no confirmation dialog used before destructive operations. */
internal fun confirmAction(project: Project?, title: String, message: String): Boolean =
    Messages.showYesNoDialog(project, message, title, Messages.getQuestionIcon()) == Messages.YES
