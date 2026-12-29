package com.gitalive.ui.view

import com.gitalive.model.CustomCommand

interface CustomCommandsView {
    var onExecuteInput: ((remark: String, command: String) -> Unit)?
    var onSaveInput: ((remark: String, command: String) -> Unit)?
    var onOpenAdbHelp: (() -> Unit)?
    var onExecuteItem: ((CustomCommand) -> Unit)?
    var onDeleteItem: ((CustomCommand) -> Unit)?
    var onDeleteItems: ((List<CustomCommand>) -> Unit)?

    fun showCommands(commands: List<CustomCommand>)
    fun clearInputs()
    fun setStatus(message: String)
    fun confirm(title: String, message: String): Boolean
    fun showNotice(message: String)
}
