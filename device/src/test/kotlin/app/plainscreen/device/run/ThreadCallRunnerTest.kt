package app.plainscreen.device.run

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ThreadCallRunnerTest {
    @Test
    fun runnerReturnsDone() {
        assertEquals(RunOutcome.Done(42), ThreadCallRunner.run(1000) { 42 })
    }

    @Test
    fun runnerCapturesThrow() {
        val o = ThreadCallRunner.run(1000) { error("boom") }
        assertIs<RunOutcome.Threw>(o)
        assertIs<IllegalStateException>(o.e)
    }

    @Test
    fun runnerTimesOutAndReturnsPromptly() {
        val start = System.nanoTime()
        val o = ThreadCallRunner.run(300) { Thread.sleep(10_000) }
        val ms = (System.nanoTime() - start) / 1_000_000
        assertEquals(RunOutcome.TimedOut, o)
        assertTrue(ms < 1000, "took $ms ms")
    }

    @Test
    fun runnerThreadIsDaemon() {
        val o = ThreadCallRunner.run(1000) { Thread.currentThread().let { it.isDaemon to it.name } }
        assertEquals(RunOutcome.Done(true to "plainscreen-call"), o)
    }

    @Test
    fun runnerCapturesError() {
        val o = ThreadCallRunner.run(1000) { throw AssertionError() }
        assertIs<RunOutcome.Threw>(o)
        assertIs<AssertionError>(o.e)
    }
}
