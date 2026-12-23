package app.plainscreen.device.run

import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

internal sealed interface RunOutcome<out T> {
    data class Done<T>(val value: T) : RunOutcome<T>
    data class Threw(val e: Throwable) : RunOutcome<Nothing>
    data object TimedOut : RunOutcome<Nothing>
}

internal interface CallRunner {
    fun <T> run(timeoutMs: Long, block: () -> T): RunOutcome<T>
}

/** Runs each call on a fresh daemon thread; on timeout the thread is abandoned, never awaited. */
internal object ThreadCallRunner : CallRunner {
    override fun <T> run(timeoutMs: Long, block: () -> T): RunOutcome<T> {
        val future = CompletableFuture<T>()
        val thread = Thread({
            try {
                future.complete(block())
            } catch (t: Throwable) {
                future.completeExceptionally(t)
            }
        }, "plainscreen-call")
        thread.isDaemon = true
        thread.start()
        return try {
            RunOutcome.Done(future.get(timeoutMs, TimeUnit.MILLISECONDS))
        } catch (_: TimeoutException) {
            RunOutcome.TimedOut
        } catch (e: ExecutionException) {
            RunOutcome.Threw(e.cause ?: e)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            RunOutcome.Threw(e)
        }
    }
}
