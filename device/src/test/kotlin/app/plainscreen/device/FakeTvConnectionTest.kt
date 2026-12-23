package app.plainscreen.device

import app.plainscreen.core.shell.Cmds
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class FakeTvConnectionTest {
    private val probe = Cmds.probe()
    private val probeText = probe.text
    private fun ok(s: String) = CallResult.Ok(ShellOutput(0, s, ""))

    @Test
    fun scriptedShellReturnsOutput() {
        val f = FakeTvConnection()
        f.on(probeText, ok("hi"))
        assertEquals(ok("hi"), f.shell(probe))
    }

    @Test
    fun sequenceThenRepeatLast() {
        val f = FakeTvConnection()
        val r1 = ok("1"); val r2 = ok("2")
        f.onSequence(probeText, r1, r2)
        assertEquals(listOf(r1, r2, r2), List(3) { f.shell(probe) })
    }

    @Test
    fun exactBeatsPrefix() {
        val f = FakeTvConnection()
        f.on(probeText, ok("exact"))
        f.onPrefix(probeText.take(3), ok("prefix"))
        assertEquals(ok("exact"), f.shell(probe))
    }

    @Test
    fun sequenceBeatsPrefix() {
        val f = FakeTvConnection()
        f.onSequence(probeText, ok("seq"))
        f.onPrefix(probeText.take(3), ok("prefix"))
        assertEquals(ok("seq"), f.shell(probe))
    }

    @Test
    fun lastOfOnAndOnSequenceWins() {
        val f = FakeTvConnection()
        f.on(probeText, ok("exact"))
        f.onSequence(probeText, ok("seq"))
        assertEquals(ok("seq"), f.shell(probe))
        f.on(probeText, ok("exact2"))
        assertEquals(ok("exact2"), f.shell(probe))
    }

    @Test
    fun longestPrefixWins() {
        val f = FakeTvConnection()
        f.onPrefix(probeText.take(5), ok("long"))
        f.onPrefix(probeText.take(2), ok("short"))
        assertEquals(ok("long"), f.shell(probe))
    }

    @Test
    fun unscriptedCommandFailsLoudly() {
        val r = FakeTvConnection().shell(probe)
        assertIs<CallResult.Failed>(r)
        assertEquals(FailReason.OTHER, r.reason)
        assertTrue(r.detail.startsWith("unscripted:"))
    }

    @Test
    fun hangReturnsTimeoutAndCloses() {
        val f = FakeTvConnection()
        f.hangOn(probeText)
        assertEquals(CallResult.Failed(FailReason.TIMEOUT, ""), f.shell(probe))
        assertFalse(f.isOpen)
        assertEquals(CallResult.Failed(FailReason.CLOSED, ""), f.shell(probe))
    }

    @Test
    fun dropAfterDisconnects() {
        val f = FakeTvConnection()
        f.on(probeText, ok("x"))
        f.dropAfter(2)
        assertEquals(ok("x"), f.shell(probe))
        assertEquals(ok("x"), f.shell(probe))
        assertFalse(f.isOpen)
        assertEquals(CallResult.Failed(FailReason.DISCONNECTED, ""), f.shell(probe))
        assertEquals(CallResult.Failed(FailReason.DISCONNECTED, ""), f.reboot())
    }

    @Test
    fun closedCallsFailClosed() {
        val f = FakeTvConnection()
        f.close()
        val closed = CallResult.Failed(FailReason.CLOSED, "")
        assertFalse(f.isOpen)
        assertEquals(closed, f.shell(probe))
        assertEquals(closed, f.install(Path.of("a.apk")))
        assertEquals(closed, f.uninstall("com.example.app"))
        assertEquals(closed, f.writeTvLog("{}"))
        assertEquals(closed, f.reboot())
    }

    @Test
    fun rebootClosesFake() {
        val f = FakeTvConnection()
        assertEquals(CallResult.Ok(Unit), f.reboot())
        assertFalse(f.isOpen)
    }

    @Test
    fun callsRecordedInOrder() {
        val f = FakeTvConnection()
        f.on(probeText, ok("x"))
        f.shell(probe)
        f.install(Path.of("/tmp/some.apk"))
        f.uninstall("com.example.app")
        f.writeTvLog("{\"a\":1}")
        f.reboot()
        assertEquals(
            listOf(
                "shell:$probeText", "install:some.apk", "uninstall:com.example.app",
                "writeTvLog:{\"a\":1}", "reboot",
            ),
            f.calls,
        )
    }

    @Test
    fun uninstallRejectsBadPackage() {
        val f = FakeTvConnection()
        assertFailsWith<IllegalArgumentException> { f.uninstall("rm -rf /") }
        assertTrue(f.calls.isEmpty())
    }

    @Test
    fun readTvLogBeforeWriteIsMissing() {
        val f = FakeTvConnection()
        assertEquals(CallResult.Ok(ShellOutput(1, "", "No such file or directory")), f.shell(Cmds.readTvLog()))
    }

    @Test
    fun writeTvLogThenReadBack() {
        val f = FakeTvConnection()
        f.writeTvLog("{\"v\":1}")
        assertEquals(CallResult.Ok(ShellOutput(0, "{\"v\":1}", "")), f.shell(Cmds.readTvLog()))
    }

    @Test
    fun connectorReturnsInOrderAndRecords() {
        val a = FakeTvConnection()
        val fail = CallResult.Failed(FailReason.REFUSED, "")
        val c = FakeTvConnector(fail, CallResult.Ok(a))
        val e1 = Endpoint("10.0.0.1", 5555)
        val e2 = Endpoint("10.0.0.2", 5555)
        assertEquals(fail, c.connect(e1))
        assertEquals(CallResult.Ok<TvConnection>(a), c.connect(e2))
        assertEquals(CallResult.Ok<TvConnection>(a), c.connect(e1))
        assertEquals(listOf(e1, e2, e1), c.attempts)
    }
}
