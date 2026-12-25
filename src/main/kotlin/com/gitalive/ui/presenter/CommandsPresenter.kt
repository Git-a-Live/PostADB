package com.gitalive.ui.presenter

import com.gitalive.MyMessageBundle
import com.gitalive.domain.ContentCommandCodec
import com.gitalive.domain.ContentFields
import com.gitalive.domain.DeeplinkCommandCodec
import com.gitalive.domain.DeeplinkFields
import com.gitalive.domain.IntentCommandCodec
import com.gitalive.domain.InputCommandCodec
import com.gitalive.domain.InputFields
import com.gitalive.domain.IntentFields
import com.gitalive.domain.MonkeyCommandCodec
import com.gitalive.domain.MonkeyFields
import com.gitalive.domain.PermissionCommandCodec
import com.gitalive.domain.PermissionFields
import com.gitalive.domain.WmCommandCodec
import com.gitalive.domain.WmFields
import com.gitalive.services.AdbCommands
import com.gitalive.services.AdbProcessRunner
import com.gitalive.services.DeviceRegistry
import com.gitalive.services.TerminalLauncher
import com.gitalive.settings.AdbToolsSettings
import com.gitalive.ui.view.CommandsView
import com.intellij.openapi.diagnostic.logger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext

/**
 * Structured commands presenter: Intent, Permission, Monkey, Deeplink and Content
 * builders with unified result dialogs.
 */
class CommandsPresenter(
    private val view: CommandsView,
    private val devices: DeviceRegistry,
    private val adb: AdbCommands,
    private val settings: AdbToolsSettings,
    scope: CoroutineScope,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val terminal: TerminalLauncher,
) : BasePresenter(scope, ioDispatcher) {

    companion object {
        private const val ADB_ERROR_PREFIX = "ERROR:"

        private fun isAdbFailure(output: String): Boolean =
            output.startsWith(ADB_ERROR_PREFIX, ignoreCase = true)
    }

    override val log = logger<CommandsPresenter>()
    private var attached = false
    private var intentJob: Job? = null
    private var deeplinkJob: Job? = null
    private var monkeyJob: Job? = null
    private var contentJob: Job? = null
    private var permissionJob: Job? = null
    private var inputJob: Job? = null
    private var wmJob: Job? = null
    private var wmCommandJob: Job? = null

    fun attach() {
        if (attached) return
        attached = true
        view.onIntentSend = { fields -> sendIntent(fields) }
        view.onIntentCopy = { fields -> copyIntent(fields) }
        view.onIntentHistory = { showIntentHistory() }
        view.onDeeplinkGo = { fields -> launchDeeplink(fields) }
        view.onDeeplinkCopy = { fields -> copyDeeplink(fields) }
        view.onDeeplinkHistory = { showDeeplinkHistory() }
        view.onMonkeyRun = { fields -> runMonkey(fields) }
        view.onMonkeyStop = { stopMonkey() }
        view.onMonkeyCopy = { fields -> copyMonkey(fields) }
        view.onMonkeyHistory = { showMonkeyHistory() }
        view.onContentRun = { fields -> runContent(fields) }
        view.onContentCopy = { fields -> copyContent(fields) }
        view.onContentHistory = { showContentHistory() }
        view.onPermissionRun = { fields -> runPermission(fields) }
        view.onPermissionCopy = { fields -> copyPermission(fields) }
        view.onPermissionHistory = { showPermissionHistory() }
        view.onInputRun = { fields -> runInput(fields) }
        view.onInputCopy = { fields -> copyInput(fields) }
        view.onInputHistory = { showInputHistory() }
        view.onWmRun = { fields -> runWm(fields) }
        view.onWmCopy = { fields -> copyWm(fields) }
        view.onWmHistory = { showWmHistory() }
        view.setMonkeyDefaultFlags(settings.monkeyDefaultIgnoreCrashes, settings.monkeyDefaultIgnoreTimeouts)
    }

    override fun detach() {
        cancelPending()
        if (!attached) return
        attached = false
        view.onIntentSend = null
        view.onIntentCopy = null
        view.onIntentHistory = null
        view.onDeeplinkGo = null
        view.onDeeplinkCopy = null
        view.onDeeplinkHistory = null
        view.onMonkeyRun = null
        view.onMonkeyStop = null
        view.onMonkeyCopy = null
        view.onMonkeyHistory = null
        view.onContentRun = null
        view.onContentCopy = null
        view.onContentHistory = null
        view.onPermissionRun = null
        view.onPermissionCopy = null
        view.onPermissionHistory = null
        view.onInputRun = null
        view.onInputCopy = null
        view.onInputHistory = null
        view.onWmRun = null
        view.onWmCopy = null
        view.onWmHistory = null
    }

    private fun showResult(title: String, summary: String, output: String = "") {
        view.showResultDialog(title, summary, output)
    }

    private fun lastNonEmptyLine(output: String): String =
        output.lineSequence().map { it.trim() }.lastOrNull { it.isNotEmpty() }
            ?: MyMessageBundle.message("adb.status.noOutput")

    private fun sendIntent(fields: IntentFields) {
        val title = MyMessageBundle.message("adb.intent.title")
        if (IntentCommandCodec.isEmpty(fields)) {
            showResult(title, MyMessageBundle.message("adb.intent.nothingToSend"))
            return
        }
        val command = IntentCommandCodec.build(fields)
        val device = devices.getCurrentDevice() ?: run {
            showResult(title, MyMessageBundle.message("adb.status.noDevice"))
            return
        }
        settings.addIntentHistory(command)
        intentJob?.cancel()
        intentJob = launchSafely(
            "send intent",
            onError = { showResult(title, MyMessageBundle.message("adb.status.failed", it.message.orEmpty())) },
        ) {
            val output = withContext(ioDispatcher) { adb.executeShell(device, command) }
            val prompt = "$ $command\n"
            if (isAdbFailure(output)) {
                showResult(
                    title,
                    MyMessageBundle.message("adb.status.failed", output.removePrefix(ADB_ERROR_PREFIX).trim()),
                    prompt + output
                )
                return@launchSafely
            }
            val summary = lastNonEmptyLine(output)
            val failed = isFailedIntentOutput(output)
            showResult(
                title,
                if (failed) MyMessageBundle.message("adb.status.failed", summary) else summary,
                prompt + output
            )
        }
    }

    private fun isFailedIntentOutput(output: String): Boolean =
        output.isBlank() || hasErrorOutput(output)

    private fun hasErrorOutput(output: String): Boolean =
        output.lineSequence().map { it.trim() }.any(::isErrorLine)

    private fun isErrorLine(line: String): Boolean =
        line.startsWith("Error:", ignoreCase = true) ||
            line.startsWith("Failure", ignoreCase = true) ||
            line.startsWith("Exception", ignoreCase = true) ||
            line.contains("Exception occurred while executing", ignoreCase = true)

    private fun copyIntent(fields: IntentFields) {
        val title = MyMessageBundle.message("adb.intent.title")
        if (IntentCommandCodec.isEmpty(fields)) {
            showResult(title, MyMessageBundle.message("adb.status.nothingToCopy"))
            return
        }
        val command = IntentCommandCodec.build(fields)
        view.copyToClipboard(command)
        showResult(title, MyMessageBundle.message("adb.status.copied"), command)
    }

    private fun showIntentHistory() {
        view.showIntentHistory(settings.getIntentHistory()) { command ->
            view.setIntentFields(IntentCommandCodec.parse(command))
        }
    }

    private fun launchDeeplink(fields: DeeplinkFields) {
        val title = MyMessageBundle.message("adb.tab.deeplink")
        val uri = DeeplinkCommandCodec.buildUri(fields)
        if (uri.isEmpty()) return
        val device = devices.getCurrentDevice() ?: run {
            showResult(title, MyMessageBundle.message("adb.status.noDevice"))
            return
        }
        val action = fields.action.trim()
        val command = DeeplinkCommandCodec.buildCommand(fields)
        val prompt = "$ $command\n"
        deeplinkJob?.cancel()
        settings.addDeeplinkHistory(command)
        deeplinkJob = launchSafely(
            "launch deeplink",
            onError = { showResult(title, MyMessageBundle.message("adb.status.failed", it.message.orEmpty())) },
        ) {
            val output = withContext(ioDispatcher) { adb.startIntent(device, uri, action) }
            val summary = output.lineSequence().map { it.trim() }.lastOrNull { it.isNotEmpty() }
                ?: MyMessageBundle.message("adb.status.started")
            val success = !output.contains("Error", ignoreCase = true) &&
                !output.contains("unable to resolve", ignoreCase = true)
            showResult(
                title,
                if (success) summary else MyMessageBundle.message("adb.status.failed", summary),
                prompt + output
            )
        }
    }

    private fun copyDeeplink(fields: DeeplinkFields) {
        val title = MyMessageBundle.message("adb.tab.deeplink")
        val command = DeeplinkCommandCodec.buildCommand(fields)
        if (command.isEmpty()) {
            showResult(title, MyMessageBundle.message("adb.status.nothingToCopy"))
            return
        }
        view.copyToClipboard(command)
        showResult(title, MyMessageBundle.message("adb.status.copied"), command)
    }

    private fun showDeeplinkHistory() {
        view.showHistoryDialog(settings.getDeeplinkHistory()) { command ->
            view.setDeeplinkFields(DeeplinkCommandCodec.parse(command))
        }
    }

    private fun runMonkey(fields: MonkeyFields) {
        val title = MyMessageBundle.message("adb.monkey.title")
        if (MonkeyCommandCodec.isEmpty(fields)) {
            showResult(title, MyMessageBundle.message("adb.monkey.nothingToRun"))
            return
        }
        val command = MonkeyCommandCodec.build(fields)
        val device = devices.getCurrentDevice() ?: run {
            showResult(title, MyMessageBundle.message("adb.status.noDevice"))
            return
        }
        val prompt = "$ $command\n"
        settings.addMonkeyHistory(command)
        monkeyJob?.cancel()
        monkeyJob = launchSafely(
            "run monkey",
            onError = { showResult(title, MyMessageBundle.message("adb.status.failed", it.message.orEmpty())) },
        ) {
            val output = withContext(ioDispatcher) {
                adb.executeShell(device, command, AdbProcessRunner.Timeouts.MONKEY_SECONDS)
            }
            val summary = lastNonEmptyLine(output)
            val failed = MonkeyCommandCodec.isFailedOutput(output)
            showResult(
                title,
                if (failed) MyMessageBundle.message("adb.status.failed", summary)
                else MyMessageBundle.message("adb.monkey.finished"),
                prompt + output
            )
        }
    }

    private fun stopMonkey() {
        val title = MyMessageBundle.message("adb.monkey.title")
        val device = devices.getCurrentDevice() ?: run {
            showResult(title, MyMessageBundle.message("adb.status.noDevice"))
            return
        }
        monkeyJob?.cancel()
        launchSafely(
            "stop monkey",
            onError = { showResult(title, MyMessageBundle.message("adb.status.failed", it.message.orEmpty())) },
        ) {
            val command = MonkeyCommandCodec.STOP_COMMAND
            val output = withContext(ioDispatcher) { adb.executeShell(device, command) }
            showResult(title, MyMessageBundle.message("adb.monkey.stopped"), "$ $command\n$output")
        }
    }

    private fun copyMonkey(fields: MonkeyFields) {
        val title = MyMessageBundle.message("adb.monkey.title")
        if (MonkeyCommandCodec.isEmpty(fields)) {
            showResult(title, MyMessageBundle.message("adb.status.nothingToCopy"))
            return
        }
        val command = MonkeyCommandCodec.build(fields)
        view.copyToClipboard(command)
        showResult(title, MyMessageBundle.message("adb.status.copied"), command)
    }

    private fun showMonkeyHistory() {
        view.showMonkeyHistory(settings.getMonkeyHistory()) { command ->
            view.setMonkeyFields(MonkeyCommandCodec.parse(command))
        }
    }

    private fun runContent(fields: ContentFields) {
        val title = MyMessageBundle.message("adb.content.title")
        if (fields.uri.isBlank()) {
            showResult(title, MyMessageBundle.message("adb.content.nothingToRun"))
            return
        }
        val command = ContentCommandCodec.build(fields)
        val device = devices.getCurrentDevice() ?: run {
            showResult(title, MyMessageBundle.message("adb.status.noDevice"))
            return
        }
        val prompt = "$ $command\n"
        settings.addContentHistory(command)
        contentJob?.cancel()
        contentJob = launchSafely(
            "run content command",
            onError = { showResult(title, MyMessageBundle.message("adb.status.failed", it.message.orEmpty()), prompt) },
        ) {
            val output = withContext(ioDispatcher) { adb.executeShell(device, command) }
            if (isAdbFailure(output)) {
                showResult(
                    title,
                    MyMessageBundle.message("adb.status.failed", output.removePrefix(ADB_ERROR_PREFIX).trim()),
                    prompt + output
                )
                return@launchSafely
            }
            val summary = if (output.isBlank()) MyMessageBundle.message("adb.status.noOutput") else lastNonEmptyLine(output)
            val failed = hasErrorOutput(output)
            showResult(title, if (failed) MyMessageBundle.message("adb.status.failed", summary) else summary, prompt + output)
        }
    }

    private fun copyContent(fields: ContentFields) {
        val title = MyMessageBundle.message("adb.content.title")
        if (fields.uri.isBlank()) {
            showResult(title, MyMessageBundle.message("adb.content.nothingToRun"))
            return
        }
        val command = ContentCommandCodec.build(fields)
        view.copyToClipboard(command)
        showResult(title, MyMessageBundle.message("adb.status.copied"), command)
    }

    private fun showContentHistory() {
        view.showContentHistory(settings.getContentHistory()) { command ->
            view.setContentFields(ContentCommandCodec.parse(command))
        }
    }

    private fun runPermission(fields: PermissionFields) {
        val title = MyMessageBundle.message("adb.permission.title")
        if (fields.packageName.isBlank() || fields.permission.isBlank()) {
            showResult(title, MyMessageBundle.message("adb.permission.nothingToRun"))
            return
        }
        val command = PermissionCommandCodec.build(fields)
        val device = devices.getCurrentDevice() ?: run {
            showResult(title, MyMessageBundle.message("adb.status.noDevice"))
            return
        }
        val prompt = "$ $command\n"
        settings.addPermissionHistory(command)
        permissionJob?.cancel()
        permissionJob = launchSafely(
            "run permission command",
            onError = { showResult(title, MyMessageBundle.message("adb.status.failed", it.message.orEmpty()), prompt) },
        ) {
            val output = withContext(ioDispatcher) { adb.executeShell(device, command) }
            if (isAdbFailure(output)) {
                showResult(
                    title,
                    MyMessageBundle.message("adb.status.failed", output.removePrefix(ADB_ERROR_PREFIX).trim()),
                    prompt + output
                )
                return@launchSafely
            }
            val summary = if (output.isBlank()) {
                MyMessageBundle.message("adb.result.shellDone")
            } else {
                lastNonEmptyLine(output)
            }
            val failed = hasErrorOutput(output)
            showResult(title, if (failed) MyMessageBundle.message("adb.status.failed", summary) else summary, prompt + output)
        }
    }

    private fun copyPermission(fields: PermissionFields) {
        val title = MyMessageBundle.message("adb.permission.title")
        if (fields.packageName.isBlank() || fields.permission.isBlank()) {
            showResult(title, MyMessageBundle.message("adb.permission.nothingToRun"))
            return
        }
        val command = PermissionCommandCodec.build(fields)
        view.copyToClipboard(command)
        showResult(title, MyMessageBundle.message("adb.status.copied"), command)
    }

    private fun showPermissionHistory() {
        view.showPermissionHistory(settings.getPermissionHistory()) { command ->
            view.setPermissionFields(PermissionCommandCodec.parse(command))
        }
    }
    private fun runInput(fields: InputFields) {
        val title = MyMessageBundle.message("adb.input.title")
        if (InputCommandCodec.isEmpty(fields)) {
            showResult(title, MyMessageBundle.message("adb.input.nothingToRun"))
            return
        }
        val command = InputCommandCodec.build(fields)
        val device = devices.getCurrentDevice() ?: run {
            showResult(title, MyMessageBundle.message("adb.status.noDevice"))
            return
        }
        val prompt = "$ $command\n"
        settings.addInputHistory(command)
        inputJob?.cancel()
        inputJob = launchSafely(
            "run input command",
            onError = { showResult(title, MyMessageBundle.message("adb.status.failed", it.message.orEmpty()), prompt) },
        ) {
            val output = withContext(ioDispatcher) { adb.executeShell(device, command) }
            if (isAdbFailure(output)) {
                showResult(
                    title,
                    MyMessageBundle.message("adb.status.failed", output.removePrefix(ADB_ERROR_PREFIX).trim()),
                    prompt + output
                )
                return@launchSafely
            }
            val summary = if (output.isBlank()) MyMessageBundle.message("adb.result.shellDone") else lastNonEmptyLine(output)
            showResult(title, summary, prompt + output)
        }
    }

    private fun copyInput(fields: InputFields) {
        val title = MyMessageBundle.message("adb.input.title")
        if (InputCommandCodec.isEmpty(fields)) {
            showResult(title, MyMessageBundle.message("adb.status.nothingToCopy"))
            return
        }
        val command = InputCommandCodec.build(fields)
        view.copyToClipboard(command)
        showResult(title, MyMessageBundle.message("adb.status.copied"), command)
    }

    private fun showInputHistory() {
        view.showInputHistory(settings.getInputHistory()) { command ->
            view.setInputFields(InputCommandCodec.parse(command))
        }
    }

    private fun runWm(fields: WmFields) {
        val title = MyMessageBundle.message("adb.wm.title")
        if (WmCommandCodec.isEmpty(fields)) {
            showResult(title, MyMessageBundle.message("adb.wm.nothingToRun"))
            return
        }
        val command = WmCommandCodec.build(fields)
        val device = devices.getCurrentDevice() ?: run {
            showResult(title, MyMessageBundle.message("adb.status.noDevice"))
            return
        }
        val prompt = "$ $command\n"
        settings.addWmHistory(command)
        wmJob?.cancel()
        wmJob = launchSafely(
            "run wm command",
            onError = { showResult(title, MyMessageBundle.message("adb.status.failed", it.message.orEmpty()), prompt) },
        ) {
            val output = withContext(ioDispatcher) { adb.executeShell(device, command) }
            if (isAdbFailure(output)) {
                showResult(
                    title,
                    MyMessageBundle.message("adb.status.failed", output.removePrefix(ADB_ERROR_PREFIX).trim()),
                    prompt + output
                )
                return@launchSafely
            }
            val summary = if (output.isBlank()) MyMessageBundle.message("adb.result.shellDone") else lastNonEmptyLine(output)
            showResult(title, summary, prompt + output)
        }
    }

    private fun copyWm(fields: WmFields) {
        val title = MyMessageBundle.message("adb.wm.title")
        if (WmCommandCodec.isEmpty(fields)) {
            showResult(title, MyMessageBundle.message("adb.status.nothingToCopy"))
            return
        }
        val command = WmCommandCodec.build(fields)
        view.copyToClipboard(command)
        showResult(title, MyMessageBundle.message("adb.status.copied"), command)
    }

    private fun showWmHistory() {
        view.showWmHistory(settings.getWmHistory()) { command ->
            view.setWmFields(WmCommandCodec.parse(command))
        }
    }

}
