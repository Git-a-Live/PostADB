package com.gitalive.ui.presenter

import com.gitalive.MyMessageBundle
import com.gitalive.model.CustomCommand
import com.gitalive.services.TerminalLauncher
import com.gitalive.settings.AdbToolsSettings
import com.gitalive.ui.view.CustomCommandsView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomCommandsPresenterTest {

    private class FakeCustomCommandsView : CustomCommandsView {
        override var onExecuteInput: ((String, String) -> Unit)? = null
        override var onSaveInput: ((String, String) -> Unit)? = null
        override var onOpenAdbHelp: (() -> Unit)? = null
        override var onExecuteItem: ((CustomCommand) -> Unit)? = null
        override var onDeleteItem: ((CustomCommand) -> Unit)? = null
        override var onDeleteItems: ((List<CustomCommand>) -> Unit)? = null

        val shownCommands = mutableListOf<List<CustomCommand>>()
        val statuses = mutableListOf<String>()
        val confirmations = mutableListOf<Pair<String, String>>()
        val notices = mutableListOf<String>()
        var clearedInputs = 0
        var confirmResult = true

        override fun showCommands(commands: List<CustomCommand>) {
            shownCommands += commands
        }

        override fun clearInputs() {
            clearedInputs++
        }

        override fun setStatus(message: String) {
            statuses += message
        }

        override fun confirm(title: String, message: String): Boolean {
            confirmations += title to message
            return confirmResult
        }

        override fun showNotice(message: String) {
            notices += message
        }
    }

    private class FakeTerminal : TerminalLauncher {
        val executions = mutableListOf<Pair<String, String>>()
        override suspend fun resolveAdbPath(): String? = null
        override fun executeInNewTab(title: String, command: String) {
            executions += title to command
        }
    }

    private fun testScope() = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    private fun attach(
        settings: AdbToolsSettings = AdbToolsSettings(),
        view: FakeCustomCommandsView = FakeCustomCommandsView(),
        terminal: FakeTerminal = FakeTerminal(),
    ): Triple<CustomCommandsPresenter, FakeCustomCommandsView, FakeTerminal> {
        val presenter = CustomCommandsPresenter(view, settings, terminal, testScope(), Dispatchers.Unconfined)
        presenter.attach()
        return Triple(presenter, view, terminal)
    }

    @Test
    fun attachShowsSavedCommandsAndExecutesInputInTerminal() {
        val settings = AdbToolsSettings().apply { saveCustomCommand("packages", "pm list packages") }
        val (presenter, view, terminal) = attach(settings)

        assertEquals(settings.getCustomCommands(), view.shownCommands.last())

        view.onExecuteInput?.invoke("list packages", "  pm list packages  ")
        assertEquals(listOf("list packages" to "adb shell pm list packages"), terminal.executions)

        view.onExecuteInput?.invoke("", "adb devices -l")
        assertEquals("adb devices -l" to "adb devices -l", terminal.executions.last())

        view.onExecuteInput?.invoke("", "   ")
        assertEquals(listOf(MyMessageBundle.message("adb.custom.emptyCommand")), view.notices)
        assertEquals(2, terminal.executions.size)
        presenter.detach()
    }

    @Test
    fun itemExecutionUsesSavedCommandAndRemark() {
        val (presenter, view, terminal) = attach()
        view.onExecuteItem?.invoke(CustomCommand("reboot", "adb reboot"))
        assertEquals(listOf("reboot" to "adb reboot"), terminal.executions)

        view.onExecuteItem?.invoke(CustomCommand("", "pm list packages"))
        assertEquals("pm list packages" to "adb shell pm list packages", terminal.executions.last())
        presenter.detach()
    }

    @Test
    fun adbHelpLinkOpensAdbHelpInTerminal() {
        val (presenter, view, terminal) = attach()
        view.onOpenAdbHelp?.invoke()
        assertEquals(listOf("adb help" to "adb help"), terminal.executions)
        presenter.detach()
    }

    @Test
    fun savePersistsClearsInputsAndRejectsDuplicatesAndLimitOverflow() {
        val settings = AdbToolsSettings()
        val (presenter, view, _) = attach(settings)

        view.onSaveInput?.invoke("  note ", " pm list packages ")
        assertEquals(listOf(CustomCommand("note", "pm list packages")), settings.getCustomCommands())
        assertEquals(settings.getCustomCommands(), view.shownCommands.last())
        assertEquals(1, view.clearedInputs)
        assertEquals(listOf(MyMessageBundle.message("adb.custom.statusSaved")), view.statuses)

        view.onSaveInput?.invoke("other", "pm list packages")
        assertEquals(1, settings.getCustomCommands().size)
        assertEquals(1, view.clearedInputs)
        assertEquals(listOf(MyMessageBundle.message("adb.custom.duplicate")), view.notices)

        (1 until AdbToolsSettings.MAX_CUSTOM_COMMANDS).forEach { index ->
            settings.saveCustomCommand("", "shell-cmd-$index")
        }
        assertEquals(AdbToolsSettings.MAX_CUSTOM_COMMANDS, settings.getCustomCommands().size)

        view.onSaveInput?.invoke("", "overflow")
        assertEquals(AdbToolsSettings.MAX_CUSTOM_COMMANDS, settings.getCustomCommands().size)
        assertEquals(
            MyMessageBundle.message("adb.custom.limitReached", AdbToolsSettings.MAX_CUSTOM_COMMANDS),
            view.notices.last()
        )
        presenter.detach()
    }

    @Test
    fun deleteActionsRequireConfirmationBeforeRemovingRecords() {
        val settings = AdbToolsSettings().apply {
            saveCustomCommand("a", "cmd-a")
            saveCustomCommand("b", "cmd-b")
        }
        val (presenter, view, _) = attach(settings)

        view.confirmResult = false
        view.onDeleteItem?.invoke(CustomCommand("a", "cmd-a"))
        assertEquals(1, view.confirmations.size)
        assertEquals("cmd-a", view.confirmations.last().second.substringAfter("\n"))
        assertEquals(2, settings.getCustomCommands().size)

        view.confirmResult = true
        view.onDeleteItem?.invoke(CustomCommand("a", "cmd-a"))
        assertEquals(listOf(CustomCommand("b", "cmd-b")), settings.getCustomCommands())
        assertEquals(settings.getCustomCommands(), view.shownCommands.last())

        view.onDeleteItems?.invoke(listOf(CustomCommand("b", "cmd-b")))
        assertTrue(settings.getCustomCommands().isEmpty())
        assertEquals(
            MyMessageBundle.message("adb.custom.batchDeleteConfirm", 1),
            view.confirmations.last().second
        )

        view.onDeleteItems?.invoke(emptyList())
        assertEquals(3, view.confirmations.size)
        presenter.detach()
    }

    @Test
    fun detachClearsViewCallbacks() {
        val (presenter, view, _) = attach()
        presenter.detach()
        assertFalse(view.shownCommands.isEmpty())
        assertNull(view.onExecuteInput)
        assertNull(view.onSaveInput)
        assertNull(view.onOpenAdbHelp)
        assertNull(view.onExecuteItem)
        assertNull(view.onDeleteItem)
        assertNull(view.onDeleteItems)
    }
}
