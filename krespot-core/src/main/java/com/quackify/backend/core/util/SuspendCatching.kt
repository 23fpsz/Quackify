package com.quackify.backend.core.util

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * [runCatching] for suspending code.
 *
 * A plain runCatching also catches the CancellationException that a
 * cancelled coroutine throws, so the code after it carries on as if the
 * call had merely failed: it writes "failed" or empty state for a screen
 * that is already gone (or over the screen that replaced it), and moves on
 * to the next request of a job nobody wants any more.
 *
 * This one rethrows when the calling coroutine itself was cancelled. Every
 * other failure, including a CancellationException that does not come from
 * this coroutine (a cancelled future, a child that gave up), comes back as
 * a failed Result exactly like runCatching.
 */
suspend inline fun <R> runSuspendCatching(block: () -> R): Result<R> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        currentCoroutineContext().ensureActive()
        Result.failure(e)
    } catch (e: Throwable) {
        Result.failure(e)
    }
