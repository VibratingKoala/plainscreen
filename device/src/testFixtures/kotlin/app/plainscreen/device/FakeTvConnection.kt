package app.plainscreen.device

import app.plainscreen.core.names.Names
import app.plainscreen.core.shell.Cmd
import app.plainscreen.core.shell.Cmds
import java.nio.file.Path

/**
 * Scriptable in-memory [TvConnection]. Not thread-safe: meant for sequential use in tests.
 */
class FakeTvConnection(
    override val endpoint: Endpoint = Endpoint("192.168.0.117", 5555),
) : TvConnection {
    private val exact = HashMap<String, CallResult<ShellOutput>>()
    private val sequences = HashMap<String, Pair<List<CallResult<ShellOutput>>, IntArray>>()
    private val prefixes = ArrayList<Pair<String, CallResult<ShellOutput>>>()
    private val hangs = HashSet<String>()
    private var dropAfter: Int? = null
    private var installResult: CallResult<Unit> = CallResult.Ok(Unit)
    private var uninstallResult: CallResult<Unit> = CallResult.Ok(Unit)
    private var tvLog: String? = null
    private var closed = false
    private var dropped = false
    private var callCount = 0
    private val recorded = ArrayList<String>()

    val calls: List<String> get() = recorded.toList()
    override val isOpen: Boolean get() = !closed && !dropped

    fun on(text: String, result: CallResult<ShellOutput>) {
        sequences.remove(text)
        exact[text] = result
    }

    fun onSequence(text: String, vararg results: CallResult<ShellOutput>) {
        require(results.isNotEmpty())
        exact.remove(text)
        sequences[text] = results.toList() to intArrayOf(0)
    }

    fun onPrefix(prefix: String, result: CallResult<ShellOutput>) { prefixes += prefix to result }
    fun hangOn(text: String) { hangs += text }
    fun dropAfter(n: Int) { dropAfter = n }
    fun onInstall(result: CallResult<Unit>) { installResult = result }
    fun onUninstall(result: CallResult<Unit>) { uninstallResult = result }

    /** Records the call; returns a failure if the fake is closed or dropped. */
    private fun begin(entry: String): CallResult.Failed? {
        recorded += entry
        if (dropped) return CallResult.Failed(FailReason.DISCONNECTED, "")
        if (closed) return CallResult.Failed(FailReason.CLOSED, "")
        callCount++
        return null
    }

    private fun end() {
        val n = dropAfter
        if (n != null && callCount >= n) dropped = true
    }

    private fun <T> finish(result: T): T { end(); return result }

    override fun shell(cmd: Cmd, timeoutS: Int): CallResult<ShellOutput> {
        val text = cmd.text
        begin("shell:$text")?.let { return it }
        if (text in hangs) {
            closed = true
            return CallResult.Failed(FailReason.TIMEOUT, "")
        }
        sequences[text]?.let { (list, idx) ->
            val r = list[minOf(idx[0], list.size - 1)]
            idx[0]++
            return finish(r)
        }
        exact[text]?.let { return finish(it) }
        prefixes.filter { text.startsWith(it.first) }.maxByOrNull { it.first.length }
            ?.let { return finish(it.second) }
        if (text == Cmds.readTvLog().text) {
            val log = tvLog
            return finish(
                CallResult.Ok(
                    if (log == null) ShellOutput(1, "", "No such file or directory")
                    else ShellOutput(0, log, "")
                )
            )
        }
        return finish(CallResult.Failed(FailReason.OTHER, "unscripted: $text"))
    }

    override fun install(apk: Path, timeoutS: Int): CallResult<Unit> {
        begin("install:${apk.fileName}")?.let { return it }
        return finish(installResult)
    }

    override fun uninstall(pkg: String, timeoutS: Int): CallResult<Unit> {
        require(Names.isPackage(pkg)) { "invalid package name" }
        begin("uninstall:$pkg")?.let { return it }
        return finish(uninstallResult)
    }

    override fun writeTvLog(json: String, timeoutS: Int): CallResult<Unit> {
        begin("writeTvLog:$json")?.let { return it }
        tvLog = json
        return finish(CallResult.Ok(Unit))
    }

    override fun reboot(): CallResult<Unit> {
        begin("reboot")?.let { return it }
        closed = true
        return CallResult.Ok(Unit)
    }

    override fun close() { closed = true }
}

class FakeTvConnector(vararg results: CallResult<TvConnection>) : TvConnector {
    private val queue = results.toList()
    private var next = 0
    private val seen = ArrayList<Endpoint>()

    init { require(queue.isNotEmpty()) }

    val attempts: List<Endpoint> get() = seen.toList()

    override fun connect(endpoint: Endpoint): CallResult<TvConnection> {
        seen += endpoint
        val r = queue[minOf(next, queue.size - 1)]
        next++
        return r
    }
}
