package com.gitalive.ui.presenter

import com.gitalive.PLUGIN_NAME
import com.intellij.openapi.diagnostic.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Base class for presenters: owns a child job bound to the presenter lifecycle,
 * preserves action submission order and provides uniform failure logging.
 */
abstract class BasePresenter(
    scope: CoroutineScope,
    protected val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    protected abstract val log: Logger

    private val presenterJob = SupervisorJob(scope.coroutineContext[Job])
    private val presenterScope = CoroutineScope(scope.coroutineContext + presenterJob)

    abstract fun detach()

    protected fun cancelPending() {
        presenterJob.cancel()
    }

    protected fun launchSafely(
        action: String,
        onError: ((Throwable) -> Unit)? = null,
        block: suspend () -> Unit,
    ): Job = presenterScope.launch(start = CoroutineStart.UNDISPATCHED) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            log.warn("$PLUGIN_NAME: $action failed", t)
            try {
                onError?.invoke(t)
            } catch (handlerError: Throwable) {
                log.warn("$PLUGIN_NAME: error handler for '$action' failed", handlerError)
            }
        }
    }
}
